package dev.foilcards

import kotlin.math.hypot

/** The golden line bends around the top of the stamp, as part of a circle. */
private const val ARC_X = 336f
private const val ARC_Y = 893.3f
private const val ARC_OUTSIDE = 45.8f
private const val ARC_INSIDE = 39.3f
private const val ARC_BOTTOM = 869f

/**
 * The region mask of a gilded card, where frame means gold and everything else is plain print.
 *
 * [layers] is assets/masks/art_deco_gilded.png as ARGB pixels. Red is the gold of ordinary cards, green that of
 * legendary ones, which have a crown, and blue the outline of the power and toughness plate.
 */
fun gildedRegions(layers: IntArray, width: Int, height: Int, card: Card): IntArray {
    val scale = width / PICTURE_WIDTH
    val regions = IntArray(layers.size) { i ->
        val x = (i % width + 0.5f) / scale
        val y = (i / width + 0.5f) / scale
        val plate = card.powerBox?.let { x > it.left - 4 && x < it.right + 2 && y > it.top - 4 && y < it.bottom + 2 } ?: false
        val shift = if (plate) 0 else if (card.legendary) 8 else 16
        BLACK or ((layers[i] shr shift and 0xFF) shl 8)
    }
    val stamp = card.stamp ?: return regions
    for (i in regions.indices) {
        val y = (i / width + 0.5f) / scale
        val away = hypot((i % width + 0.5f) / scale - ARC_X, y - ARC_Y)
        if (away < ARC_OUTSIDE && y < ARC_BOTTOM) regions[i] = if (away > ARC_INSIDE) FRAME else BLACK
    }
    addStamp(regions, width, height, stamp, bend = false)
    return regions
}
