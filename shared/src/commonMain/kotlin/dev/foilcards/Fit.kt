package dev.foilcards

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

// Finds out from the picture where the boxes of a card are, for frames that Scryfall doesn't tell apart.

/**
 * Heights of the top and bottom edge of the type line in a mask, and where to look from left to right. Full-art
 * lands have a mana symbol in the middle of the line.
 */
private class TypeLine(val top: Int, val bottom: Int, val from: Int = 60, val to: Int = 612)

private val TYPE_LINES: Map<String, TypeLine> = buildMap {
    fun all(line: TypeLine, vararg masks: String) = masks.forEach { put(it, line) }
    all(TypeLine(527, 581), "m15_extended", "borderless", "token_tall", "token_tall_arched", "token_tall_borderless")
    all(TypeLine(569, 620), "m15_extended_short")
    all(TypeLine(654, 708), "borderless_short")
    all(TypeLine(631, 685), "token_short", "token_short_arched", "token_short_borderless")
    all(TypeLine(763, 817), "token_textless", "token_textless_arched", "token_textless_borderless")
    all(TypeLine(524, 579), "planeswalker", "planeswalker_borderless")
    all(TypeLine(463, 517), "planeswalker_tall", "planeswalker_borderless_tall")
    all(TypeLine(789, 843), "saga", "saga_borderless")
    all(TypeLine(714, 768), "saga_creature", "saga_creature_borderless")
    all(TypeLine(770, 820, 60, 250), "land_center", "land_center_borderless")
    all(TypeLine(791, 852, 110, 590), "land_left", "land_left_borderless")
}

/**
 * Masks to pick from. When none of them fits at least as well as [least], the card gets [otherwise]. Families without that
 * always get the best one.
 */
class Family(val masks: List<String>, val otherwise: String? = null, val least: Float = 0.7f)

/** Under the names that stand in for a mask in [Card.mask] until the picture is known. */
val FAMILIES: Map<String, Family> = mapOf(
    "extended" to Family(listOf("m15_extended", "m15_extended_short")),
    // Some of these look like posters or book covers.
    "borderless_text" to Family(listOf("borderless", "borderless_short", "token_short_borderless"), Mask.FULL_BLEED, 0.3f),
    "token" to Family(listOf("token_short", "token_textless", "token_tall"), Mask.FULL_ART),
    "token_arched" to Family(listOf("token_short_arched", "token_textless_arched", "token_tall_arched"), Mask.FULL_ART),
    "token_borderless" to Family(
        listOf("token_short_borderless", "token_textless_borderless", "token_tall_borderless"), Mask.FULL_BLEED,
    ),
    "planeswalkers" to Family(listOf("planeswalker", "planeswalker_tall")),
    "planeswalkers_borderless" to Family(listOf("planeswalker_borderless", "planeswalker_borderless_tall")),
    "sagas" to Family(listOf("saga", "saga_creature")),
    "sagas_borderless" to Family(listOf("saga_borderless", "saga_creature_borderless"), Mask.FULL_BLEED),
    // Cards with artwork all over, some of which have boxes on it.
    "full_art_text" to Family(listOf("token_tall", "token_short", "token_textless"), Mask.FULL_ART),
    "full_art_land" to Family(
        listOf("land_center", "land_left", "token_tall", "token_short", "token_textless"), Mask.FULL_ART, 0.4f,
    ),
    "full_bleed_text" to Family(
        listOf("borderless", "borderless_short", "token_short_borderless", "token_textless_borderless", "planeswalker_borderless_tall"),
        Mask.FULL_BLEED,
    ),
    "full_bleed_land" to Family(
        listOf(
            "land_left_borderless", "land_center_borderless", "borderless", "borderless_short", "token_short_borderless",
            "token_textless_borderless",
        ),
        Mask.FULL_BLEED, 0.4f,
    ),
)

/**
 * How much of a level line near this height is an edge, from 0 to 1. The edge of a box is as sharp, and lighter or darker on
 * the same side, all along. Edges in artwork hardly ever are.
 */
private fun edgeAt(image: IntArray, width: Int, height: Int, line: Int, from: Int, to: Int): Float {
    val scale = width / PICTURE_WIDTH
    val start = (from * scale).toInt()
    val end = (to * scale).toInt()
    var best = 0f
    for (y in ((line - 4) * scale).roundToInt()..minOf(((line + 4) * scale).roundToInt(), height - 2)) {
        var sum = 0f
        for (x in start until end) {
            val step = 255 * (light(image[(y + 1) * width + x]) - light(image[(y - 1) * width + x]))
            if (abs(step) > 10) sum += sign(step)
        }
        best = maxOf(best, abs(sum) / (end - start))
    }
    return best
}

/** The mask of this family that fits the picture. Names that aren't of a family stay as they are. */
fun fitMask(name: String, image: IntArray, width: Int, height: Int): String {
    val family = FAMILIES[name] ?: return name
    val fits = family.masks.map { mask ->
        val line = TYPE_LINES.getValue(mask)
        (edgeAt(image, width, height, line.top, line.from, line.to) + edgeAt(image, width, height, line.bottom, line.from, line.to)) / 2
    }
    val best = fits.indices.maxBy { fits[it] }
    return if (family.otherwise != null && fits[best] < family.least) family.otherwise else family.masks[best]
}
