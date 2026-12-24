package dev.foilcards

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.imageview.ShapeableImageView
import java.util.concurrent.Executors

/** As wide as its parent allows, with the proportions of a card. */
class CardPicture(context: Context, attrs: AttributeSet?) : ShapeableImageView(context, attrs) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(width, width * 88 / 63)
    }
}

/** Three tiles in a row, or one long row when [tileWidth] says how many pixels wide they are. */
class CardGrid(private val tileWidth: Int = 0, private val onPick: (Int) -> Unit) : RecyclerView.Adapter<CardGrid.Tile>() {
    class Tile(view: View) : RecyclerView.ViewHolder(view) {
        val card = view as MaterialCardView
        val preview: ImageView = view.findViewById(R.id.preview)
        val first: TextView = view.findViewById(R.id.first)
        val second: TextView = view.findViewById(R.id.second)
    }

    private val main = Handler(Looper.getMainLooper())
    private val loader = Executors.newFixedThreadPool(3)
    private val pictures = object : LruCache<String, Bitmap>(40 shl 20) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private var list = CardList()
    private var picked = -1
    private var shownCount = 0
    /** Pictures are kept at the size they are shown in, so that many more fit into memory. */
    private var pictureWidth = 0

    @Suppress("NotifyDataSetChanged") // The whole list is new.
    fun show(list: CardList) {
        this.list = list
        picked = list.picked
        shownCount = list.cards.size
        notifyDataSetChanged()
    }

    /** The list got more cards at its end. */
    fun grow() {
        val before = shownCount
        shownCount = list.cards.size
        notifyItemRangeInserted(before, shownCount - before)
    }

    fun pick(position: Int) {
        val before = picked
        picked = position
        for (changed in listOf(before, position)) if (changed >= 0) notifyItemChanged(changed, Unit)
    }

    fun close() = loader.shutdownNow()

    override fun getItemCount() = shownCount

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Tile {
        val tile = Tile(LayoutInflater.from(parent.context).inflate(R.layout.card_tile, parent, false))
        if (tileWidth > 0) tile.card.layoutParams.width = tileWidth
        pictureWidth = if (tileWidth > 0) tileWidth else parent.width / 3
        tile.card.setOnClickListener {
            if (tile.bindingAdapterPosition != RecyclerView.NO_POSITION) onPick(tile.bindingAdapterPosition)
        }
        return tile
    }

    override fun onBindViewHolder(tile: Tile, position: Int) {
        val card = list.cards[position]
        val (first, second) = list.labels(card)
        tile.first.text = first
        tile.second.text = second
        tile.card.contentDescription = tile.card.context.getString(R.string.tile, first, second)
        tile.card.isSelected = position == picked
        tile.card.strokeWidth = if (position == picked) tile.card.context.dp(3f).toInt() else 0

        val url = card.previewUrl
        tile.preview.tag = url
        val ready = pictures[url]
        tile.preview.setImageBitmap(ready)
        if (ready == null) loader.execute {
            // Skipped when the tile has scrolled away. A missing preview leaves an empty tile that still works.
            if (tile.preview.tag != url) return@execute
            val picture = attempt("No preview") { Scryfall.decode(Scryfall.imageBytes(url), pictureWidth) }.getOrNull() ?: return@execute
            main.post {
                pictures.put(url, picture)
                if (tile.preview.tag == url) tile.preview.setImageBitmap(picture)
            }
        }
    }
}
