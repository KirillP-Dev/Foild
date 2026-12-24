package dev.foilcards

import kotlin.math.abs
import kotlin.math.hypot

enum class FaceMarks { NONE, ICON, ICON_AND_STRIP, ICON_AND_ARROW }

fun faceMarks(layout: String, frame: String, mask: String, back: Boolean): FaceMarks = when {
    // Older frames have a smaller mark, and full-art cards count as artwork all over anyway.
    frame != "2015" || mask == Mask.FULL_ART || mask == Mask.FULL_BLEED || mask == "battle" -> FaceMarks.NONE
    layout == "modal_dfc" -> FaceMarks.ICON_AND_STRIP
    layout == "transform" && !back && mask in WITH_ARROW -> FaceMarks.ICON_AND_ARROW
    layout == "transform" -> FaceMarks.ICON
    else -> FaceMarks.NONE
}

private val WITH_ARROW = setOf(Mask.M15, Mask.M15_EXTENDED, Mask.BORDERLESS, "m15_extended_short", "borderless_short")

/**
 * Draws the round icon beside the name into [regions], and the strip at the bottom left that names the
 * other side or the arrow at the right of the text box that points to it. They are printed like the frame, with a calmer middle.
 */
fun addFaceMarks(regions: IntArray, width: Int, height: Int, marks: FaceMarks) {
    if (marks == FaceMarks.NONE) return
    if (marks == FaceMarks.ICON_AND_ARROW) addArrow(regions, width, height)
    val scale = width / PICTURE_WIDTH
    for (y in 0 until height) for (x in 0 until width / 2) {
        val px = (x + 0.5f) / scale
        val py = (y + 0.5f) / scale
        val icon = ICON_RADIUS - hypot(px - ICON_X, py - ICON_Y)
        val tip = STRIP_RIGHT - 0.55f * abs(py - (STRIP_TOP + STRIP_BOTTOM) / 2) - px
        val strip = if (marks != FaceMarks.ICON_AND_STRIP) -1f else minOf(px - STRIP_LEFT, py - STRIP_TOP, STRIP_BOTTOM - py, tip)
        val inside = maxOf(icon, strip)
        if (inside > 0) regions[y * width + x] = if (inside < RIM) FRAME else CALM_FRAME
    }
}

private fun addArrow(regions: IntArray, width: Int, height: Int) {
    val scale = width / PICTURE_WIDTH
    for (y in 0 until height) for (x in (ARROW_LEFT * scale).toInt() until width) {
        val inside = ARROW_TIP - (x + 0.5f) / scale - 0.82f * abs((y + 0.5f) / scale - ARROW_Y)
        if (inside > 0) regions[y * width + x] = if (inside < ARROW_RIM) FRAME else PANEL
    }
}

private const val ICON_X = 51f
private const val ICON_Y = 72f
private const val ICON_RADIUS = 26f
private const val STRIP_LEFT = 27f
private const val STRIP_RIGHT = 300f
private const val STRIP_TOP = 834f
private const val STRIP_BOTTOM = 867f
private const val ARROW_LEFT = 618f
private const val ARROW_TIP = 647f
private const val ARROW_Y = 802.5f
private const val ARROW_RIM = 10f
private const val RIM = 3f
