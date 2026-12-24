package dev.foilcards

import kotlin.math.abs
import kotlin.math.hypot

/**
 * The plate with a creature's power and toughness. It lies on top of the rules text and the black
 * border, so it needs foil of its own.
 */
data class PowerBox(val left: Int, val top: Int, val right: Int, val bottom: Int, val radius: Int = 14)

/** Nearly every frame since 2015 has the plate in the same place. */
private val USUAL = PowerBox(523, 832, 634, 887)

private val BY_MASK = mapOf(
    Mask.MODERN_2003 to PowerBox(498, 829, 605, 888),
    Mask.FUTURE to PowerBox(510, 833, 616, 896),
    "assassin" to PowerBox(530, 823, 638, 886, radius = 4),
    "dossier" to PowerBox(522, 824, 643, 885, radius = 6),
    "magnified" to PowerBox(522, 824, 643, 885, radius = 6),
    "fang" to PowerBox(516, 826, 644, 890),
    "hedron" to PowerBox(516, 826, 644, 890),
    "ninja" to PowerBox(520, 828, 644, 888),
    "scroll" to PowerBox(522, 826, 636, 886, radius = 4),
    "stained_glass" to PowerBox(526, 832, 640, 890, radius = 10),
    "pip_boy" to PowerBox(530, 830, 626, 882, radius = 6),
)

/** Where the plate is on a creature with this mask, or null when its numbers are printed without one. */
fun powerBox(mask: String, frame: String): PowerBox? = when {
    mask == Mask.CLASSIC_1993 || mask == Mask.CLASSIC_1997 || mask == "ghostfire" || mask == "multiverse_invocation" -> null
    mask in BY_MASK -> BY_MASK[mask]
    frame == "2015" -> USUAL
    else -> null
}

/** Draws the plate into [regions]: a raised rim that counts as frame, around a slightly calmer middle. */
fun addPowerBox(regions: IntArray, width: Int, height: Int, box: PowerBox) {
    val scale = width / PICTURE_WIDTH
    val halfWidth = (box.right - box.left) / 2f
    val halfHeight = (box.bottom - box.top) / 2f
    val rows = (box.top * scale).toInt()..minOf((box.bottom * scale).toInt() + 1, height - 1)
    val columns = (box.left * scale).toInt()..minOf((box.right * scale).toInt() + 1, width - 1)
    for (y in rows) for (x in columns) {
        // Distance to the edge of the plate, negative inside.
        val dx = abs((x + 0.5f) / scale - box.left - halfWidth) - halfWidth + box.radius
        val dy = abs((y + 0.5f) / scale - box.top - halfHeight) - halfHeight + box.radius
        val edge = hypot(maxOf(dx, 0f), maxOf(dy, 0f)) + minOf(maxOf(dx, dy), 0f) - box.radius
        val cover = (0.5f - edge).coerceIn(0f, 1f)
        val middle = (-RIM - edge + 0.5f).coerceIn(0f, 1f)
        val i = y * width + x
        val old = regions[i]
        fun blend(shift: Int, new: Float): Int {
            val before = (old shr shift and 0xFF).toFloat()
            return (before + (new * 255 - before) * cover + 0.5f).toInt() shl shift
        }
        regions[i] = BLACK or blend(16, 0f) or blend(8, 1 - 0.4f * middle) or blend(0, 0.4f * middle)
    }
}

private const val RIM = 7f
