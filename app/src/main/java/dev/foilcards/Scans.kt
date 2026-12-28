package dev.foilcards

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

data class ScanName(val id: String, val back: Boolean) {
    val file get() = id + (if (back) "-back" else "") + ".png"
}

private val SCAN_NAME = Regex("([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})(-back)?")

/** Reads names like "<scryfall id>_intensity.png" and "<scryfall id>-back_intensity.png". */
fun parseScanName(name: String): ScanName? =
    SCAN_NAME.find(name.lowercase())?.let { ScanName(it.groupValues[1], it.groupValues[2].isNotEmpty()) }

/** Foil maps from the scanner app: grey pictures, black where there is no foil and white where it is strongest. */
class Scans(private val context: Context) {
    private val folder = File(context.filesDir, "scans")

    /** Keeps the picture another app has shared. Null if it doesn't say which card it belongs to. */
    fun receive(intent: Intent): ScanName? {
        @Suppress("DEPRECATION") // The replacement needs Android 13.
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return null
        val name = intent.getStringExtra("scryfall_id")?.let(::parseScanName)
            ?.let { it.copy(back = it.back || intent.getIntExtra("face", 0) == 1) }
            ?: parseScanName(displayName(uri)) ?: return null
        if (uri.scheme != "content") throw IOException("Not a shared file")
        val bytes = shared { openInputStream(uri)?.use { it.readBytes() } } ?: throw IOException("Empty file")
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth !in 1..4096 || size.outHeight !in 1..4096) throw IOException("Not a foil map")
        folder.mkdirs()
        File(folder, name.file).writeBytes(bytes)
        return name
    }

    fun has(card: Card) = file(card).exists()

    /** The scan stretched to this size, 0 to 1, or null when there is none. */
    fun load(card: Card, width: Int, height: Int): FloatArray? {
        val picture = BitmapFactory.decodeFile(file(card).path) ?: return null
        val pixels = picture.pixels(width, height)
        return FloatArray(pixels.size) { (pixels[it] shr 8 and 0xFF) / 255f }
    }

    private fun file(card: Card) = File(folder, card.id + ".png")

    private fun displayName(uri: Uri): String = shared {
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } ?: uri.lastPathSegment.orEmpty()

    /** Reads from another app, which may not allow it. */
    private inline fun <T> shared(read: ContentResolver.() -> T): T =
        try { context.contentResolver.read() } catch (e: SecurityException) { throw IOException(e) }
}
