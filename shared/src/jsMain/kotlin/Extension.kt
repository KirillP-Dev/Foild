@file:OptIn(ExperimentalJsExport::class)

// What the browser extension calls, under the name foild. Pictures are the RGBA bytes of a canvas.

import dev.foilcards.*
import dev.foilcards.parseCard as parse
import org.khronos.webgl.Int32Array
import org.khronos.webgl.Uint8ClampedArray
import org.khronos.webgl.get

private class JsJson(private val value: dynamic) : Json {
    private fun at(name: String): dynamic = value[name]
    override fun has(name: String) = at(name) != null
    override fun text(name: String): String = if (has(name)) at(name).toString() as String else ""
    override fun flag(name: String) = at(name) == true
    override fun child(name: String): Json? = if (has(name)) JsJson(at(name)) else null
    override fun children(name: String) = (at(name) as? Array<dynamic>).orEmpty().map { JsJson(it) }
    override fun words(name: String) = (at(name) as? Array<dynamic>).orEmpty().map { it.toString() as String }
}

/** Reads the bytes as the ARGB numbers that the shared code works with. */
private fun numbers(bytes: Uint8ClampedArray): IntArray {
    val pixels = Int32Array(bytes.buffer, bytes.byteOffset, bytes.length / 4)
    return IntArray(pixels.length) { swapped(pixels[it]) }
}

private fun bytes(numbers: IntArray): Uint8ClampedArray {
    val pixels = Int32Array(numbers.size)
    val fast = pixels.asDynamic()
    for (i in numbers.indices) fast[i] = swapped(numbers[i])
    return Uint8ClampedArray(pixels.buffer)
}

private fun swapped(p: Int) = (p and 0xFF00FF00.toInt()) or (p shr 16 and 0xFF) or (p and 0xFF shl 16)

/** One way a printing is sold. [foil] is the number the shader knows it by. */
@JsExport
class Way internal constructor(val label: String, val foil: Int)

private fun ways(treatments: List<Treatment>) = treatments.map { Way(it.label, it.foil.shaderId) }.toTypedArray()

private fun foilOf(id: Int) = Foil.entries.first { it.shaderId == id }

/** A logo of Wizards or its events to load for a card, and where it lies. See Logos.kt. */
@JsExport
class CardLogo internal constructor(logo: Logo) {
    val url = logo.url
    val left = logo.left
    val top = logo.top
    val scaleX = logo.scaleX
    val scaleY = logo.scaleY
}

@JsExport
class FoilCard internal constructor(private val card: Card) {
    val name = card.name
    val imageUrl = card.imageUrl
    val mask = card.mask
    val treatments = ways(card.treatments)
    /** The set with a clean printing of a card whose own picture shows the foil. */
    val twinSet = card.plainTwin?.set
    val watermarkFile = card.watermark?.let { "watermarks/$it.png" }

    /** Undefined for most cards. Those that have one have no [watermarkFile] in the assets. */
    val logo = logoOf(card)?.let { CardLogo(it) }

    fun plainPicture(found: Array<dynamic>): String? = card.plainTwin?.let { plainPicture(found.map { json -> JsJson(json) }, it) }

    fun maskFile(foil: Int) = maskFile(card, foilOf(foil))
    fun patternFile(foil: Int) = patternFile(card, foilOf(foil))

    fun fitted(image: Uint8ClampedArray, width: Int, height: Int) = FoilCard(card.fitted(numbers(image), width, height))

    /** The clean printing has a black border where this one can have a silver one. */
    fun withOwnBorder(image: Uint8ClampedArray, width: Int, height: Int): Uint8ClampedArray =
        if (card.plainTwin?.silverBorder != true) image else bytes(numbers(image).also { paintBorderSilver(it, width, height) })

    fun foilMap(
        image: Uint8ClampedArray, width: Int, height: Int, foil: Int,
        mask: Uint8ClampedArray, pattern: Uint8ClampedArray?, watermark: Uint8ClampedArray?,
    ): Uint8ClampedArray {
        val pixels = numbers(image)
        val regions = regionsOf(card, foilOf(foil), numbers(mask), width, height)
        return bytes(
            foilMap(pixels, regions, width, height, card, foilOf(foil), pattern = pattern?.let(::numbers), watermark = watermark?.let(::numbers)),
        )
    }
}

/** One side of a printing from Scryfall's card object, or null when it has no picture. [frames] is masks/frames.json. */
@JsExport
fun parseCard(json: dynamic, frames: dynamic, back: Boolean): FoilCard? =
    parse(JsJson(json), SpecialFrames(JsJson(frames)), back)?.let { FoilCard(it) }

/** The ways a printing is sold, from the part of the card object that a page shows. */
@JsExport
fun treatmentsOf(json: dynamic): Array<Way> = ways(treatments(JsJson(json), ""))

@JsExport
fun isFoilPattern(name: String) = name in FOIL_PATTERNS

@JsExport
val manaScale = MANA_SCALE

@JsExport
val cardWidth = CARD_WIDTH_MM

@JsExport
val watermarkLeft = WATERMARK_LEFT

@JsExport
val watermarkTop = WATERMARK_TOP

@JsExport
val manaPattern = MANA_PATTERN
