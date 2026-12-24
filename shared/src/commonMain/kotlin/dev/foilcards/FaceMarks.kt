package dev.foilcards

import kotlin.math.abs
import kotlin.math.hypot

enum class FaceMarks { NONE, ICON, ICON_AND_STRIP }

fun faceMarks(layout: String, frame: String, mask: String): FaceMarks = when {
    // Older frames have a smaller mark, and full-art cards count as artwork all over anyway.
    frame != "2015" || mask == Mask.FULL_ART || mask == Mask.FULL_BLEED || mask == "battle" -> FaceMarks.NONE
    layout == "modal_dfc" -> FaceMarks.ICON_AND_STRIP
    layout == "transform" -> FaceMarks.ICON
    else -> FaceMarks.NONE
}

/**
 * Draws the round icon beside the name into [regions], and the strip at the bottom left that names the
 * other side. Both are printed like the frame, with a calmer middle.
 */
fun addFaceMarks(regions: IntArray, width: Int, height: Int, marks: FaceMarks) {
    if (marks == FaceMarks.NONE) return
    val scale = width / PICTURE_WIDTH
    for (y in 0 until height) for (x in 0 until width / 2) {
        val px = (x + 0.5f) / scale
        val py = (y + 0.5f) / scale
        val icon = ICON_RADIUS - hypot(px - ICON_X, py - ICON_Y)
        val tip = STRIP_RIGHT - 0.55f * abs(py - (STRIP_TOP + STRIP_BOTTOM) / 2) - px
        val strip = if (marks == FaceMarks.ICON) -1f else minOf(px - STRIP_LEFT, py - STRIP_TOP, STRIP_BOTTOM - py, tip)
        val inside = maxOf(icon, strip)
        if (inside > 0) regions[y * width + x] = if (inside < RIM) FRAME else CALM_FRAME
    }
}

private const val ICON_X = 51f
private const val ICON_Y = 72f
private const val ICON_RADIUS = 26f
private const val STRIP_LEFT = 27f
private const val STRIP_RIGHT = 300f
private const val STRIP_TOP = 834f
private const val STRIP_BOTTOM = 867f
private const val RIM = 3f
