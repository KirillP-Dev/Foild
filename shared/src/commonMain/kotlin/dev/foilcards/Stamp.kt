package dev.foilcards

import kotlin.math.abs
import kotlin.math.hypot

/** The small hologram at the bottom of rare cards. */
enum class Stamp(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    OVAL(306, 855, 366, 886),
    TRIANGLE(306, 855, 366, 889),
    ACORN(324, 860, 351, 889),
    HEART(311, 866, 360, 912),
    /** New cards in the frame of 1997 have a round one, higher up. */
    ROUND(320, 834, 354, 868);

    /** Roughly how far a point is outside the stamp, negative inside. */
    fun distance(x: Float, y: Float): Float {
        val halfWidth = (right - left) / 2f
        val halfHeight = (bottom - top) / 2f
        val dx = x - left - halfWidth
        val dy = y - top - halfHeight
        if (this == TRIANGLE) {
            // Three sides, with the point at the bottom.
            val slant = hypot(halfWidth, 2 * halfHeight)
            val side = (abs(dx) * 2 * halfHeight + (dy - halfHeight) * halfWidth) / slant
            return maxOf(-halfHeight - dy, side)
        }
        return (hypot(dx / halfWidth, dy / halfHeight) - 1) * minOf(halfWidth, halfHeight)
    }
}

fun stamp(name: String, frame: String): Stamp? = when {
    name.isEmpty() -> null
    frame == "1997" || frame == "1993" -> if (name == "circle" || name == "oval") Stamp.ROUND else null
    frame != "2015" -> null
    name == "triangle" -> Stamp.TRIANGLE
    name == "acorn" -> Stamp.ACORN
    name == "heart" -> Stamp.HEART
    else -> Stamp.OVAL
}

/** Marks the stamp in [regions] as white. With [bend] the piece of frame that bends around its top is marked as frame. */
fun addStamp(regions: IntArray, width: Int, height: Int, stamp: Stamp, bend: Boolean = true) {
    val scale = width / PICTURE_WIDTH
    val rows = ((stamp.top - BEND) * scale).toInt()..minOf(((stamp.bottom + 2) * scale).toInt(), height - 1)
    val columns = ((stamp.left - BEND) * scale).toInt()..minOf(((stamp.right + BEND) * scale).toInt(), width - 1)
    for (y in rows) for (x in columns) {
        val outside = stamp.distance((x + 0.5f) / scale, (y + 0.5f) / scale)
        val i = y * width + x
        if (outside < 0) {
            regions[i] = WHITE
        } else if (bend && outside < BEND && y / scale < BEND_BOTTOM && regions[i] and 0xFF0000 == 0) {
            regions[i] = FRAME
        }
    }
}

private const val BEND = 13
private const val BEND_BOTTOM = 868
