package dev.foilcards

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Page(
    val cards: List<Card>,
    /** How many there are on all pages. */
    val total: Int,
    val next: String?,
    /** What Scryfall didn't understand. */
    val problems: List<String> = emptyList(),
    val oneCard: Boolean = false,
)

/** The site was reached, but didn't give what was asked for. */
class Refusal(code: Int) : IOException("HTTP $code")

/** Blocking calls to Scryfall. Call from a background thread. */
object Scryfall {
    private const val API = "https://api.scryfall.com"

    fun findName(text: String): String? =
        json("$API/cards/named?fuzzy=${encode(text)}")?.getString("name")

    /** The first cards of a search, each in one printing. A search that finds a single card gives all its foil printings. */
    fun search(text: String, frames: SpecialFrames): Page {
        val query = foilQuery(text)
        val page = page(searchFor(query), frames)
        if (page.total != 1 || "unique:" in query) return page
        return page(searchFor("$query unique:prints"), frames).copy(oneCard = true)
    }

    fun printings(card: Card, frames: SpecialFrames): Page {
        // Tokens share their names, so the id is better.
        val which = card.oracleId?.let { "oracleid:$it" } ?: exactly(card.name)
        return page(searchFor(foilQuery("$which unique:prints order:released")), frames)
    }

    /** One page of a search. A search without results is an empty page. */
    fun page(url: String, frames: SpecialFrames): Page {
        val answer = JSONObject(String(request(url, null, explain = true)!!))
        val warnings = answer.optJSONArray("warnings")?.strings().orEmpty()
        // Scryfall explains what is wrong with a query it can't read.
        val data = answer.optJSONArray("data")
            ?: return Page(emptyList(), 0, null, if (answer.optInt("status") == 404) warnings else warnings + answer.optString("details"))
        val cards = data.objects().mapNotNull { parseCard(it, frames) }
        return Page(cards, answer.optInt("total_cards"), answer.optString("next_page").ifEmpty { null }, warnings)
    }

    /** Scryfall's current lists of types, artists, sets and so on, as [Words] reads them. */
    fun words(): String {
        fun data(path: String) = (json("$API/$path") ?: throw IOException("No $path")).getJSONArray("data")
        fun catalog(name: String) = data("catalog/$name").strings()
        val types = listOf("card", "super", "creature", "planeswalker", "land", "artifact", "enchantment", "spell")
            .flatMap { catalog(if (it == "super") "supertypes" else "$it-types") }.distinct()
        val sets = data("sets").objects()
        return Words.json(
            types, catalog("artist-names"), catalog("keyword-abilities"), catalog("watermarks"), sets, catalog("card-names"),
        ).toString()
    }

    fun card(scan: ScanName, frames: SpecialFrames): Card? =
        json("$API/cards/${scan.id}")?.let { parseCard(it, frames, scan.back) }

    /** Scryfall's answer for cards by set code and collector number. [cards] reads it. */
    fun collection(wanted: List<Pair<String, String>>): String {
        val ids = JSONArray(wanted.map { (set, number) -> JSONObject().put("set", set).put("collector_number", number) })
        val body = request("$API/cards/collection", JSONObject().put("identifiers", ids).toString())
            ?: throw IOException("No card collection")
        return String(body)
    }

    /** The cards in an answer from [collection], in the order asked for. Unknown ones are left out. */
    fun cards(collection: String, wanted: List<Pair<String, String>>, frames: SpecialFrames): List<Card> {
        val found = JSONObject(collection).getJSONArray("data").objects()
            .associateBy { it.getString("set") to it.getString("collector_number") }
        return wanted.mapNotNull { found[it] }.mapNotNull { parseCard(it, frames) }
    }

    /** The picture of a printing that looks the same without the foil pattern, for cards that need it. Null if there is none. */
    fun plainPicture(card: Card): String? {
        val twin = card.plainTwin ?: return null
        val found = json(searchFor("${exactly(card.name)} set:${twin.set}") + "&unique=prints") ?: return null
        return plainPicture(AndroidJson(found).children("data"), twin)
    }

    /** A file from anywhere, or null when it isn't there. */
    fun file(url: String): ByteArray? = request(url, null)

    fun imageBytes(url: String): ByteArray = file(url) ?: throw IOException("Image is missing")

    /** With [width], the picture is made smaller while it is read. */
    fun decode(bytes: ByteArray, width: Int = 0): Bitmap {
        val options = BitmapFactory.Options()
        if (width > 0) {
            options.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            options.inJustDecodeBounds = false
            if (options.outWidth > width) {
                // The two densities only matter as a proportion.
                options.inDensity = options.outWidth
                options.inTargetDensity = width
            }
        }
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw IOException("Image is damaged")
        picture.density = Bitmap.DENSITY_NONE
        return picture
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun searchFor(query: String) = "$API/cards/search?q=${encode(query)}"

    private fun json(url: String) = file(url)?.let { JSONObject(String(it)) }

    private val SLOWER = Regex("/cards/(search|named|collection)")
    private var nextRequest = 0L

    /** Scryfall locks out apps that ask too quickly. It allows two searches a second, and ten of the simpler questions. */
    private fun waitForTurn(url: String) {
        if (!url.startsWith(API)) return
        val pause = if (SLOWER.containsMatchIn(url)) 500 else 100
        val turn = synchronized(this) {
            maxOf(System.currentTimeMillis(), nextRequest).also { nextRequest = it + pause }
        }
        Thread.sleep(maxOf(0, turn - System.currentTimeMillis()))
    }

    /** Response body, or null for 404. Sends [json] as a POST when given. With [explain], the body of a refusal is returned too. */
    private fun request(url: String, json: String?, explain: Boolean = false): ByteArray? {
        try { waitForTurn(url) } catch (e: InterruptedException) { throw IOException(e) }
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            // Scryfall rejects API requests that lack these two headers.
            connection.setRequestProperty("User-Agent", "Foild")
            connection.setRequestProperty("Accept", "application/json;q=0.9,*/*;q=0.8")
            if (json != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(json.toByteArray()) }
            }
            val code = connection.responseCode
            if (explain && (code == 400 || code == 404)) {
                return connection.errorStream?.use { it.readBytes() } ?: throw Refusal(code)
            }
            return when (code) {
                200 -> connection.inputStream.use { it.readBytes() }
                404 -> null
                else -> throw Refusal(code)
            }
        } finally {
            connection.disconnect()
        }
    }
}
