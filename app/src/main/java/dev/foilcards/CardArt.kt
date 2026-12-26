package dev.foilcards

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.core.graphics.PathParser
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.Executor
import kotlin.random.Random

class CardArt(val card: Layer, val under: Layer?, val back: Layer?) {
    val bytes = listOfNotNull(card, under, back).sumOf { it.image.byteCount + it.map.byteCount }
}

/** Fetches pictures and works out foil maps. The latest ones stay in memory, so going back to a card takes no time. */
class CardArtist(
    private val assets: AssetManager,
    private val saved: Saved,
    private val scans: Scans,
    private val later: Executor,
) {
    private val recent = object : LruCache<String, CardArt>(MOST_BYTES) {
        override fun sizeOf(key: String, value: CardArt) = value.bytes
    }

    fun ready(card: Card, treatment: Treatment): CardArt? = recent[key(card, treatment)]

    /** Takes a while, so call it from a background thread. */
    fun make(card: Card, treatment: Treatment): CardArt {
        ready(card, treatment)?.let { return it }
        var complete = true
        fun layer(side: Card): Layer {
            val clean = attempt("No clean picture") { saved.plainPicture(side) }.onFailure { complete = false }.getOrNull()
            val address = clean ?: side.imageUrl
            val picture = saved.picture(address)
                .let { if (clean != null && side.plainTwin?.silverBorder == true) withSilverBorder(it, side) else it }
                .let { image -> side.missingStar(treatment.foil, clean != null)?.let { withFoilStar(image, it) } ?: image }
                .let { image -> side.serialPlate?.let { withSerialPlate(image, saved.picture(side.imageUrl), it) } ?: image }
            // Step-and-compleat foil gets its marks drawn only over a picture that has none.
            return Layer(picture, foilMap(side, address, picture, treatment), treatment.foil, marks = clean != null)
        }
        val art = CardArt(layer(card), card.under?.let(::layer), if (treatment.scanned) null else card.back?.let(::layer))
        if (!treatment.scanned && complete) recent.put(key(card, treatment), art)
        return art
    }

    private fun key(card: Card, treatment: Treatment) = "${card.id} ${treatment.label}"

    private fun foilMap(card: Card, address: String, image: Bitmap, treatment: Treatment): Bitmap {
        val foil = treatment.foil
        // Scans can be replaced at any time, and mana foil starts in a random place.
        val keep = !treatment.scanned && foil != Foil.MANA
        if (keep) saved.map(card, address, foil)?.let { return it }
        val w = image.width
        val h = image.height
        val before = image.pixels()
        val fitted = card.fitted(before, w, h)
        val mask = picture(maskFile(fitted, foil), w, h) ?: throw IOException("No mask ${fitted.mask}")
        val regions = regionsOf(fitted, foil, mask, w, h)
        val pattern = patternFile(fitted, foil)?.let { if (it == MANA_PATTERN) scattered(it, w, h) else picture(it, w, h) }
        val watermark = fitted.watermark?.let { watermark(it, w, h) }
        val logo = logoOf(fitted).takeIf { watermark == null }?.let { logo ->
            attempt("No logo") { saved.logo(logo.url)?.let { drawLogo(it, logo, w, h) } }
        }
        val scan = if (treatment.scanned) scans.load(card, w, h) else null
        val pixels = foilMap(before, regions, w, h, fitted, foil, scan, pattern, watermark ?: logo?.getOrNull())
        val map = bitmap(pixels, w, h)
        // Without its logo the map is only good until the site can be reached.
        if (keep && logo?.isFailure != true) later.execute { saved.saveMap(card, address, foil, map) }
        return map
    }

    private fun withSilverBorder(image: Bitmap, card: Card): Bitmap {
        val pixels = image.pixels()
        paintBorderSilver(pixels, image.width, image.height, card)
        return bitmap(pixels, image.width, image.height)
    }

    private fun withFoilStar(image: Bitmap, star: FoilStar): Bitmap {
        val pixels = image.pixels()
        paintFoilStar(pixels, image.width, image.height, star)
        return bitmap(pixels, image.width, image.height)
    }

    private fun withSerialPlate(image: Bitmap, scan: Bitmap, plate: SerialPlate): Bitmap {
        val pixels = image.pixels()
        paintSerialPlate(pixels, Bitmap.createScaledBitmap(scan, image.width, image.height, true).pixels(), image.width, image.height, plate)
        return bitmap(pixels, image.width, image.height)
    }

    /** The symbol behind the rules text on a card of this size, or null when the app has no picture of it. */
    private fun watermark(name: String, w: Int, h: Int): IntArray? {
        val picture = open("watermarks/$name.png") ?: return null
        val left = WATERMARK_LEFT * w / PICTURE_WIDTH
        val top = WATERMARK_TOP * h / PICTURE_HEIGHT
        val place = RectF(left, top, left + picture.width * w / PICTURE_WIDTH, top + picture.height * h / PICTURE_HEIGHT)
        return painted(w, h) { drawBitmap(picture, null, place, Paint(Paint.FILTER_BITMAP_FLAG)) }
    }

    private fun picture(path: String, w: Int, h: Int): IntArray? {
        val picture = open(path) ?: return null
        return Bitmap.createScaledBitmap(picture, w, h, true).pixels()
    }

    private fun scattered(path: String, w: Int, h: Int): IntArray? {
        val tile = open(path) ?: return null
        val scale = w / CARD_WIDTH_MM.toFloat() / MANA_SCALE
        val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        shader.setLocalMatrix(Matrix().apply {
            setTranslate(-Random.nextInt(tile.width).toFloat(), -Random.nextInt(tile.height).toFloat())
            postScale(scale, scale)
        })
        return painted(w, h) { drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }) }
    }

    /** Null when the app doesn't have the picture, which is normal for watermarks and patterns. */
    private fun open(path: String): Bitmap? =
        try { assets.open(path).use(BitmapFactory::decodeStream) } catch (_: FileNotFoundException) { null }

    private companion object {
        /** Room for about ten cards. */
        val MOST_BYTES = minOf(56L shl 20, Runtime.getRuntime().maxMemory() / 4).toInt()
    }
}

private fun drawLogo(svg: String, logo: Logo, w: Int, h: Int) = painted(w, h) {
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    scale(w / PICTURE_WIDTH, h / PICTURE_HEIGHT)
    logo.ring?.let {
        drawCircle(it.x, it.y, it.outer, ink)
        clipPath(Path().apply { addCircle(it.x, it.y, it.inner, Path.Direction.CW) })
        ink.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    translate(logo.left, logo.top)
    scale(logo.scaleX, logo.scaleY)
    for (path in Regex("<path[^>]* d=\"([^\"]+)\"").findAll(svg)) {
        val shape = try { PathParser.createPathFromPathData(path.groupValues[1]) } catch (e: RuntimeException) { throw IOException("Not a logo", e) }
        drawPath(shape, ink)
    }
}

/** The pixels of what [draw] paints on an empty picture of this size. */
private inline fun painted(w: Int, h: Int, draw: Canvas.() -> Unit): IntArray {
    val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(picture).draw()
    return picture.pixels()
}

private fun bitmap(pixels: IntArray, w: Int, h: Int) = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)

fun Bitmap.pixels() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
