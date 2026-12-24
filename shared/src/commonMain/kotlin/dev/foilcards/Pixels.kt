package dev.foilcards

/** The size of Scryfall's "large" pictures. All positions on a card are measured in their pixels. */
const val PICTURE_WIDTH = 672f
const val PICTURE_HEIGHT = 936f

internal const val BLACK = 0xFF000000.toInt()
internal const val WHITE = 0xFFFFFFFF.toInt()

/** How a region mask marks the frame, and the calmer middle of boxes that are printed like it. */
internal const val FRAME = 0xFF00FF00.toInt()
internal const val CALM_FRAME = 0xFF009966.toInt()
internal const val PANEL = 0xFF0000FF.toInt()

internal fun red(p: Int) = (p shr 16 and 0xFF) / 255f
internal fun green(p: Int) = (p shr 8 and 0xFF) / 255f
internal fun blue(p: Int) = (p and 0xFF) / 255f
internal fun light(p: Int) = 0.299f * red(p) + 0.587f * green(p) + 0.114f * blue(p)
