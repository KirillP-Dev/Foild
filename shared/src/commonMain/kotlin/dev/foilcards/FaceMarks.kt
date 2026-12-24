package dev.foilcards

import kotlin.math.abs
import kotlin.math.hypot

/**
 * What double-faced cards have in common: a round icon beside the name, a strip at the bottom left that names the other
 * side, and an arrow at the right of the text box that points to it. Planeswalkers have the name a little higher.
 */
data class FaceMarks(
    val iconOnRight: Boolean = false,
    val strip: Boolean = false,
    val arrow: Boolean = false,
    val planeswalker: Boolean = false,
)

fun faceMarks(mask: String, print: Print): FaceMarks? {
    // Older frames have a smaller mark, and full-art cards count as artwork all over anyway.
    if (print.frame != "2015" || mask == Mask.FULL_ART || mask == Mask.FULL_BLEED || mask == "battle") return null
    val planeswalker = mask.startsWith("planeswalker")
    return when (print.layout) {
        "modal_dfc" -> FaceMarks(strip = true, planeswalker = planeswalker)
        "transform" -> FaceMarks(print.iconOnRight, arrow = !print.back && mask in WITH_ARROW, planeswalker = planeswalker)
        else -> null
    }
}

private val WITH_ARROW = setOf(
    Mask.M15, Mask.M15_EXTENDED, Mask.BORDERLESS, "m15_extended_short", "borderless_short",
    "planeswalker_borderless", "planeswalker_borderless_tall",
)

/** Draws them into [regions]. They are printed like the frame, with a calmer middle. */
fun addFaceMarks(regions: IntArray, width: Int, height: Int, marks: FaceMarks) {
    if (marks.arrow) addArrow(regions, width, height, if (marks.planeswalker) 651f else 647f)
    val scale = width / PICTURE_WIDTH
    val iconX = if (marks.iconOnRight) PICTURE_WIDTH - ICON_X else ICON_X
    val iconY = if (marks.planeswalker) 59f else 72f
    for (y in 0 until height) for (x in 0 until width) {
        val px = (x + 0.5f) / scale
        val py = (y + 0.5f) / scale
        val icon = ICON_RADIUS - hypot(px - iconX, py - iconY)
        val tip = STRIP_RIGHT - 0.55f * abs(py - (STRIP_TOP + STRIP_BOTTOM) / 2) - px
        val strip = if (marks.strip) minOf(px - STRIP_LEFT, py - STRIP_TOP, STRIP_BOTTOM - py, tip) else -1f
        val inside = maxOf(icon, strip)
        if (inside > 0) regions[y * width + x] = if (inside < RIM) FRAME else CALM_FRAME
    }
}

private fun addArrow(regions: IntArray, width: Int, height: Int, tip: Float) {
    val scale = width / PICTURE_WIDTH
    for (y in 0 until height) for (x in (ARROW_LEFT * scale).toInt() until width) {
        val inside = tip - (x + 0.5f) / scale - 0.82f * abs((y + 0.5f) / scale - ARROW_Y)
        if (inside > 0) regions[y * width + x] = if (inside < ARROW_RIM) FRAME else PANEL
    }
}

private const val ICON_X = 66f
private const val ICON_RADIUS = 28f
private const val STRIP_LEFT = 27f
private const val STRIP_RIGHT = 300f
private const val STRIP_TOP = 833f
private const val STRIP_BOTTOM = 869f
private const val ARROW_LEFT = 618f
private const val ARROW_Y = 803f
private const val ARROW_RIM = 10f
private const val RIM = 3f
