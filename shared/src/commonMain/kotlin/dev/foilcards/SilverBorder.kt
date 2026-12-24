package dev.foilcards

/** How far the border reaches in from the edges of a card, with some room for its rounded corners. */
private const val SIDE = 34
/** The strip with the artist's name stays black. */
private const val STRIP = 858
private const val SILVER = 0xFFD2D2D2.toInt()

/**
 * Turns the black border at the top and sides of a card silver, which is the bare foil. Starts from the edges and goes
 * on while it finds black, so that artwork reaching over the border stays as it is.
 */
fun paintBorderSilver(image: IntArray, width: Int, height: Int) {
    val scale = width / PICTURE_WIDTH
    val side = (SIDE * scale).toInt()
    val bottom = (STRIP * scale).toInt().coerceAtMost(height)
    val seen = BooleanArray(image.size)
    val queue = IntArray(image.size)
    var end = 0
    fun brightest(p: Int) = maxOf(p shr 16 and 0xFF, p shr 8 and 0xFF, p and 0xFF)
    fun visit(x: Int, y: Int) {
        if (x !in 0 until width || y !in 0 until bottom || x >= side && x < width - side && y >= side) return
        val i = y * width + x
        if (seen[i] || brightest(image[i]) > 60) return
        seen[i] = true
        queue[end++] = i
    }
    for (x in 0 until width) visit(x, 0)
    for (y in 0 until bottom) { visit(0, y); visit(width - 1, y) }
    var next = 0
    while (next < end) {
        val i = queue[next++]
        val x = i % width
        val y = i / width
        visit(x - 1, y); visit(x + 1, y); visit(x, y - 1); visit(x, y + 1)
    }
    for (k in 0 until end) image[queue[k]] = SILVER
}
