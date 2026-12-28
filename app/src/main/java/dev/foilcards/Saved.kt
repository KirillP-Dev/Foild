package dev.foilcards

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/** What the app keeps so that it doesn't wait twice for the same thing. The HTTP cache keeps everything else. */
class Saved(private val context: Context) {
    private val list = File(context.filesDir, "examples-${EXAMPLES.hashCode()}.json")
    private val words = File(context.filesDir, "words.json")
    private val maps = File(context.cacheDir, "maps")
    private val pictures = File(context.cacheDir, "pictures")
    private val logos = File(context.cacheDir, "logos")
    /** Where the clean picture of a card is, by the card's id. Empty when it has none. */
    private val twins = context.getSharedPreferences("twins", Context.MODE_PRIVATE)
    /** Changes with every update of the app, so that no map from an older version is used. */
    private val installed = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    fun examples(frames: SpecialFrames): List<Card> {
        val text = if (list.exists()) list.readText() else context.assets.readText("examples.json")
        return Scryfall.cards(text, EXAMPLES, frames)
    }

    /** Reads the answer before it is saved, so that a broken one never replaces a good copy. */
    fun refreshExamples(frames: SpecialFrames) =
        refresh(list) { Scryfall.collection(EXAMPLES).also { Scryfall.cards(it, EXAMPLES, frames) } }

    fun words(): Words {
        val lists = if (words.exists()) words.readText() else context.assets.readText("words.json")
        return Words.parse(JSONObject(lists), JSONObject(context.assets.readText("tags.json")))
    }

    fun refreshWords() = refresh(words, Scryfall::words)

    private fun refresh(file: File, fetch: () -> String) {
        if (!old(file.lastModified())) return
        attempt("${file.name} stays as it is") {
            val text = fetch()
            replace(file) { it.write(text.toByteArray()) }
        }
    }

    private fun old(time: Long) = System.currentTimeMillis() - time > TimeUnit.DAYS.toMillis(7)

    /** Like [Scryfall.plainPicture], but asks only once a week for each card. The old answer stays when that fails. */
    fun plainPicture(card: Card): String? {
        if (card.plainTwin == null) return null
        val known = twins.getString(card.id, null)?.split(' ', limit = 2)
        val url = known?.last()?.ifEmpty { null }
        if (known != null && !old(known.first().toLong())) return url
        val found = attempt("Clean picture not looked up") { Scryfall.plainPicture(card) }
            .getOrElse { if (known != null) return url else throw it }
        twins.edit().putString(card.id, "${System.currentTimeMillis()} ${found.orEmpty()}").apply()
        return found
    }

    fun picture(url: String): Bitmap {
        // Most addresses end in the time the picture last changed. Others name the set before the number.
        val file = File(pictures, "${url.substringAfter("//").substringAfter('/').replace(NOT_IN_FILE_NAMES, "-")}.jpg")
        read(file)?.let { return it }
        val bytes = Scryfall.imageBytes(url)
        val picture = Scryfall.decode(bytes)
        keep(file, MOST_PICTURE_BYTES) { it.write(bytes) }
        return picture
    }

    /** The logo as SVG, or null when it isn't there. Looks again once a week, so one that was taken down goes away. Offline the old one stays. */
    fun logo(url: String): String? {
        val file = File(logos, url.substringAfterLast('/'))
        if (!old(file.lastModified())) return file.readText().ifEmpty { null }
        val found = attempt("Logo not looked up") { Scryfall.file(url)?.let { String(it) } }
            .getOrElse { if (file.exists() && it !is Refusal) return file.readText().ifEmpty { null } else throw it }
        logos.mkdirs()
        replace(file) { it.write(found.orEmpty().toByteArray()) }
        return found
    }

    fun map(card: Card, picture: String, foil: Foil): Bitmap? = read(file(card, picture, foil))

    fun saveMap(card: Card, picture: String, foil: Foil, map: Bitmap) {
        val file = file(card, picture, foil)
        if (!file.exists()) keep(file, MOST_MAP_BYTES) { map.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Marks the picture as used, because the ones not used for the longest time are deleted first. */
    private fun read(file: File): Bitmap? = BitmapFactory.decodeFile(file.path)?.also { file.setLastModified(System.currentTimeMillis()) }

    /** Saves a file that can be made again, and deletes the oldest ones next to it. */
    private fun keep(file: File, mostBytes: Long, write: (OutputStream) -> Unit) {
        val folder = file.parentFile!!
        attempt("Not saved: ${file.name}") {
            folder.mkdirs()
            replace(file, write)
            var size = 0L
            folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach {
                size += it.length()
                if (size > mostBytes) it.delete()
            }
        }
    }

    private fun file(card: Card, picture: String, foil: Foil) = File(maps, "${card.id}-${picture.hashCode()}-${foil.name}-$installed.png")

    /** Writes to the side first, so that a file is never half written. */
    private fun replace(file: File, write: (OutputStream) -> Unit) {
        val fresh = File.createTempFile("new", null, file.parentFile)
        fresh.outputStream().use(write)
        if (!fresh.renameTo(file)) fresh.delete()
    }

    private companion object {
        val NOT_IN_FILE_NAMES = Regex("[^A-Za-z0-9.]")
        const val MOST_PICTURE_BYTES = 60L shl 20
        const val MOST_MAP_BYTES = 100L shl 20
    }
}
