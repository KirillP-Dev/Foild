package dev.foilcards

import kotlin.math.hypot

private val BUSY = setOf(Foil.SURGE, Foil.CONFETTI, Foil.FRACTURE)
/** These have beams or rings bright enough to cross the frame and the text box. */
private val BEAMS = setOf(Foil.DRAGONSCALE, Foil.MANA, Foil.RIPPLE)

/**
 * Works out where the foil shows through, for one card and one treatment.
 *
 * Real foil cards are printed on a shiny sheet. A layer of white ink goes down first and blocks the
 * shine under the darker parts of the artwork, so the light and vivid parts gleam while the rest
 * stays matte. That layer isn't published, so this estimates it from the colours of the card image.
 *
 * [image] and [regions] are ARGB pixels of the same size. In the result red is how much foil shows,
 * green is metallic or neon ink or a foil pattern, and blue is a smoothed copy of red that the shader uses as height.
 *
 * [pattern] is a picture of the same size with the scales of dragonscale foil or the symbols of mana foil in
 * white. It goes in green. For textured foil it says which way the ribs run.
 *
 * [watermark] has the symbol behind the rules text in white. No white ink lies under it, so it shines far more than the
 * rest of the text box. The text on top of it doesn't.
 *
 * [scan] is a foil map measured from the real card, in greys from 0 to 1. It replaces the estimate.
 */
fun foilMap(
    image: IntArray, regions: IntArray, width: Int, height: Int, card: Card, foil: Foil,
    scan: FloatArray? = null, pattern: IntArray? = null, watermark: IntArray? = null,
): IntArray {
    val size = width * height
    val light = FloatArray(size)
    val intensity = FloatArray(size)
    for (i in 0 until size) {
        val r = red(image[i]); val g = green(image[i]); val b = blue(image[i])
        light[i] = light(image[i])
        // Vivid colours count as intense even when they aren't light, so fire and magic glow.
        // Red counts for a little less: whole red pictures would otherwise light up at once.
        val redness = (r - maxOf(g, b)).coerceIn(0f, 1f)
        val vivid = vividness(image[i]) * (1 - 0.35f * redness)
        intensity[i] = 0.65f * light[i] + 0.35f * vivid
    }
    val smooth = blur(intensity, width, height, 1)
    val surroundings = blur(smooth, width, height, width / 14)
    // How light the paper around each spot is, which tells black text from a dark box.
    val around = if (foil == Foil.EMBOSSED) blur(light, width, height, width / 50) else null
    // On woodland cards the spots show clearly on the frame and text box too.
    val woodland = card.mask == Mask.WOODLAND
    // Kaldheim's carved frame is calmer than others, and so is its artwork.
    val strength = if (card.mask == Mask.VIKING || card.mask == Mask.VIKING_PLANESWALKER) 0.45f else if (card.darkFoil) 0.7f else 1f
    val (low, high) = artRange(smooth, regions)
    val rim = "borderless" in card.mask
    val breakingNews = card.mask == Mask.BREAKING_NEWS
    val beams = foil in BEAMS
    val busy = foil in BUSY
    val confetti = foil == Foil.CONFETTI
    val vault = foil == Foil.VAULT
    // Solid black, such as the strip at the bottom of borderless cards, lets nothing through.
    val least = if (beams || vault) 0.40f else 0.10f
    // On real cards frames show far less colour than the artwork.
    val frameStrength = if (busy || beams || vault || foil == Foil.TEXTURED) 0.60f else if (woodland) 0.50f else 0.34f
    val panelStrength = when {
        card.oldFoil -> 0f
        confetti -> 0.60f
        beams -> 0.45f
        woodland || vault -> 0.30f
        busy -> 0.25f
        else -> 0.16f
    }

    val open = FloatArray(size)
    val metal = FloatArray(size)
    for (i in 0 until size) {
        // White in the mask is the security stamp, which is a silver hologram of its own.
        val stamp = ((red(regions[i]) + green(regions[i]) + blue(regions[i]) - 1) / 2).coerceIn(0f, 1f)
        val art = (red(regions[i]) - stamp).coerceAtLeast(0f)
        val frame = (green(regions[i]) - stamp).coerceAtLeast(0f)
        val panel = (blue(regions[i]) - stamp).coerceAtLeast(0f)
        val border = (1 - art - frame - panel - stamp).coerceIn(0f, 1f)

        // Artwork: stretched to the card's own range, plus a lift where it outshines its surroundings.
        val relative = (smooth[i] - low) / (high - low)
        val artOpen = (least + (1 - least) * step(0.05f, 1f, 0.8f * relative + 1.3f * (smooth[i] - surroundings[i]))) *
            step(0.06f, 0.14f, light[i])
        // Frames are evenly foiled. Black lines are solid ink.
        var frameOpen = frameStrength * step(0.04f, 0.30f, light[i])
        // Old foils had the white name and power/toughness printed in solid white ink.
        if (card.oldFoil) frameOpen *= 1 - step(0.86f, 0.96f, light[i])
        var panelOpen = panelStrength * if (beams || confetti) step(0.06f, 0.25f, light[i]) else step(0.30f, 0.85f, light[i])
        // White lettering stays readable between the flakes.
        if (confetti) panelOpen *= 1 - 0.6f * step(0.55f, 0.75f, light[i])
        if (watermark != null) panelOpen = maxOf(panelOpen, 0.85f * red(watermark[i]) * step(0.12f, 0.40f, light[i]))
        // Black borders are black ink on top of the foil, so only old white and silver borders show any.
        val borderOpen = 0.5f * step(0.25f, 0.7f, light[i])
        val stampOpen = stamp * 0.9f * step(0.10f, 0.35f, light[i])

        val usual = if (breakingNews) {
            // Printed like a newspaper. Only the colours in the picture reflect, and mildly.
            0.45f * art * step(0.10f, 0.26f, vividness(image[i])) * step(0.10f, 0.30f, light[i]) + stampOpen
        } else strength * (art * artOpen + frame * frameOpen + panel * panelOpen + border * borderOpen) + stampOpen
        val marked = if (pattern == null) 0f else red(pattern[i])
        when (foil) {
            Foil.NONE -> Unit
            // The stars shine through the boxes too. Only the rim is plain print: the card's edge, and on
            // borderless cards the outline around the boxes.
            Foil.GALAXY -> {
                val letter = step(0.55f, 0.75f, light[i])
                val boxOpen = 0.80f * step(0.05f, 0.22f, light[i]) * (1 - 0.7f * letter)
                val paleBox = panelStrength * 2 * step(0.30f, 0.85f, light[i])
                open[i] = art * artOpen + panel * (if (rim) boxOpen else paleBox) + (if (rim) 0f else frame * frameOpen) + stampOpen
            }
            // Etched cards have metallic paint on the frame and only touches of it elsewhere.
            Foil.ETCHED -> open[i] = art * artOpen * (if (card.plainArt) 0f else 0.45f) + frame * frameOpen + panel * panelOpen * 0.25f
            // Every card has a picture of its own metallic ink, because the frame isn't in quite the same place on each.
            Foil.METALLIC_INK -> metal[i] = marked
            // The marked lines are a little wide, and take in paper and black border next to them.
            Foil.METALLIC_LINES -> metal[i] = marked * step(0.06f, 0.13f, light[i]) * (1 - step(0.55f, 0.72f, light[i]))
            Foil.SILVER -> open[i] = (0.15f + 0.85f * step(0.25f, 0.8f, light[i])) * step(0.05f, 0.14f, light[i])
            // The whole card is a slick, with the black drawn over it in raised ink.
            // Lettering picks up less of it, so it stays readable.
            Foil.OIL_SLICK -> {
                val letter = panel * step(0.45f, 0.65f, light[i])
                open[i] = step(0.07f, 0.30f, light[i]) * (1 - 0.2f * panel) * (1 - 0.6f * letter)
            }
            // No foil at all except the gold, which Gilding.kt marks as frame.
            Foil.GILDED -> {
                metal[i] = frame
                open[i] = stampOpen
            }
            // Raised gold with traditional foil around it.
            Foil.RAISED -> {
                metal[i] = (1 - art) * goldness(image[i])
                open[i] = usual
            }
            // The logo is bare foil over the whole card, and shines like the symbols behind rules text. Solid black
            // text on pale paper stays readable, while dark artwork and dark boxes take part.
            Foil.EMBOSSED -> {
                val ink = panel * step(0.35f, 0.55f, around!![i]) * (1 - step(0.15f, 0.45f, light[i]))
                open[i] = maxOf(usual, 0.85f * marked * (1 - step(0.55f, 0.75f, light[i]) * panel * 0.3f) * (1 - ink))
            }
            // The ribs are pressed into the whole card, so they shine through black ink too.
            Foil.TEXTURED -> open[i] = maxOf(usual, 0.65f + 0.25f * art * artOpen - 0.30f * (panel + border)) *
                (1 - 0.6f * panel * step(0.55f, 0.75f, light[i]))
            Foil.GOLD -> metal[i] = goldness(image[i])
            // Twinkles through every ink, so the shader needs to know nothing but where the paper ends.
            Foil.DAZZLE, Foil.METAL_CARD -> open[i] = 1f
            Foil.NEON_INK -> {
                metal[i] = step(0.35f, 0.65f, vividness(image[i]))
                open[i] = usual
            }
            else -> open[i] = usual
        }
        if (pattern != null && foil != Foil.METALLIC_LINES) metal[i] = marked
    }
    scan?.copyInto(open)
    if (foil == Foil.TEXTURED) {
        // Only these have ribs on the frame and in the text box too.
        val everywhere = card.varnish?.startsWith("ribs/otp") == true
        val (alongX, alongY) = ribs(light, regions, pattern, everywhere, width, height)
        val matte = if (everywhere) BooleanArray(size) else textBoxes(regions, width, height)
        return IntArray(size) { i ->
            val g = if (matte[i]) 0.5f else alongX[i]
            val b = if (matte[i]) 0.5f else alongY[i]
            BLACK or (byte(open[i]) shl 16) or (byte(g) shl 8) or byte(b)
        }
    }
    val height3d = when (foil) {
        Foil.GILDED, Foil.RAISED -> metal
        // Engraved: the lighter, the higher.
        Foil.METAL_CARD -> light
        else -> open
    }
    val relief = blur(height3d, width, height, 2)
    return IntArray(size) { i ->
        BLACK or (byte(open[i]) shl 16) or (byte(metal[i]) shl 8) or byte(relief[i])
    }
}

/**
 * Which way the ribs of textured foil run. As the cosine and sine of twice the angle, moved to 0..1, because a rib has no
 * front end. [traced] has them in red and green as seen in the scan of the card, shorter where the scan is
 * unclear. There they follow the shapes in the artwork, and run smoothly on where it has none. The deeper the ribs, the
 * longer the result.
 */
private fun ribs(light: FloatArray, regions: IntArray, traced: IntArray?, onFrame: Boolean, width: Int, height: Int): Pair<FloatArray, FloatArray> {
    val soft = blur(light, width, height, 2)
    val x = FloatArray(light.size)
    val y = FloatArray(light.size)
    for (row in 1 until height - 1) for (column in 1 until width - 1) {
        val i = row * width + column
        val right = soft[i + 1] - soft[i - 1]
        val down = soft[i + width] - soft[i - width]
        val art = red(regions[i])
        x[i] = art * (down * down - right * right)
        y[i] = -2 * art * right * down
    }
    val near = width / 24
    val wideX = blur(blur(x, width, height, near), width, height, near * 4)
    val wideY = blur(blur(y, width, height, near), width, height, near * 4)
    val nearX = blur(blur(x, width, height, near), width, height, near)
    val nearY = blur(blur(y, width, height, near), width, height, near)
    for (i in light.indices) {
        var a = nearX[i] + 0.3f * wideX[i] + 1e-6f
        var b = nearY[i] + 0.3f * wideY[i]
        if (traced != null) {
            val guess = 0.15f / hypot(a, b)
            a = a * guess + 2 * red(traced[i]) - 1
            b = b * guess + 2 * green(traced[i]) - 1
        }
        val depth = 0.3f + 0.7f * (if (traced == null) 0.6f else blue(traced[i])) * (if (onFrame) 1f else red(regions[i]))
        val scale = 0.5f * depth / hypot(a, b).coerceAtLeast(1e-9f)
        x[i] = 0.5f + a * scale
        y[i] = 0.5f + b * scale
    }
    return x to y
}

/** The boxes that are too high to be the bar of a name or type. */
private fun textBoxes(regions: IntArray, width: Int, height: Int): BooleanArray {
    val result = BooleanArray(regions.size)
    for (column in 0 until width) {
        var top = 0
        for (row in 0..height) {
            if (row < height && blue(regions[row * width + column]) - red(regions[row * width + column]) > 0.5f) continue
            if (row - top > height / 12) for (inside in top until row) result[inside * width + column] = true
            top = row + 1
        }
    }
    // The arrow of a double-faced card is lower than a box, but belongs to the one on its left.
    for (i in regions.indices) if (i % width > 0 && result[i - 1] && blue(regions[i]) - red(regions[i]) > 0.5f) result[i] = true
    return result
}

private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255 + 0.5f).toInt()

private fun step(from: Float, to: Float, v: Float): Float {
    val t = ((v - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

/** 1 for the golden lines of a gilded frame, 0 for other colours. */
internal fun goldness(p: Int): Float {
    val r = red(p); val g = green(p); val b = blue(p)
    if (r < g || g < b) return 0f
    return step(0.30f, 0.45f, (r - b) / (r + 0.001f)) * step(0.30f, 0.50f, r) * step(0.35f, 0.55f, (g - b) / (r - b + 0.001f))
}

private fun vividness(p: Int): Float {
    val top = maxOf(red(p), green(p), blue(p))
    return top - minOf(red(p), green(p), blue(p))
}

/** The dark and bright ends of the artwork, without the most extreme pixels. */
private fun artRange(values: FloatArray, regions: IntArray): Pair<Float, Float> {
    val counts = IntArray(256)
    var total = 0
    for (i in values.indices) if (red(regions[i]) > 0.5f) {
        counts[byte(values[i])]++
        total++
    }
    if (total == 0) return 0f to 1f
    fun percentile(share: Float): Float {
        var seen = 0
        for (v in 0..255) {
            seen += counts[v]
            if (seen >= total * share) return v / 255f
        }
        return 1f
    }
    val low = percentile(0.10f)
    return low to maxOf(percentile(0.95f), low + 0.15f)
}

private fun blur(source: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
    val middle = FloatArray(source.size)
    val result = FloatArray(source.size)
    line(source, middle, height, width, 1, width, radius)
    line(middle, result, width, height, width, 1, radius)
    return result
}

private fun line(from: FloatArray, to: FloatArray, lines: Int, length: Int, next: Int, nextLine: Int, radius: Int) {
    for (l in 0 until lines) {
        val start = l * nextLine
        var sum = 0f
        for (k in -radius..radius) sum += from[start + k.coerceIn(0, length - 1) * next]
        for (k in 0 until length) {
            to[start + k * next] = sum / (2 * radius + 1)
            sum += from[start + minOf(k + radius + 1, length - 1) * next] - from[start + maxOf(k - radius, 0) * next]
        }
    }
}
