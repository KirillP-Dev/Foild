package dev.foilcards

import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class SearchPanel(menu: View, private val saved: Saved, private val frames: SpecialFrames, private val listener: Listener) {
    interface Listener {
        fun onFound()

        fun onMore(list: CardList)
    }

    private val context = menu.context
    private val bar: View = menu.findViewById(R.id.query_bar)
    private val field: EditText = menu.findViewById(R.id.query)
    private val clear: View = menu.findViewById(R.id.clear_query)
    private val status: TextView = menu.findViewById(R.id.status)
    private val results: View = menu.findViewById(R.id.grid)
    private val help: RecyclerView = menu.findViewById(R.id.suggestions)
    private val lines = SuggestionList(::pick)

    private val main = Handler(Looper.getMainLooper())
    private val searcher = Executors.newSingleThreadExecutor()
    /** Apart from the searches, so that neither waits for the other. */
    private val helper = Executors.newSingleThreadExecutor()
    private var words: Words? = null
    /** Goes up with every search, so that a slow answer to an old one is ignored. */
    private var request = 0
    /** The same for the search help. */
    @Volatile private var asked = 0
    private var loadingMore: CardList? = null
    private val helpSoon = Runnable(::offerHelp)

    var found = CardList()
        private set
    var query = ""
        private set

    init {
        help.layoutManager = LinearLayoutManager(context)
        help.adapter = lines
        help.itemAnimator = null
        field.doAfterTextChanged {
            // The cursor only gets to its new place after this.
            main.removeCallbacks(helpSoon)
            if (bar.isVisible) main.post(helpSoon)
        }
        field.setOnClickListener { offerHelp() }
        field.setOnFocusChangeListener { _, focused -> if (focused) offerHelp() }
        field.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) search()
            true
        }
        clear.setOnClickListener {
            field.text.clear()
            type()
        }
        status.setText(R.string.search_intro)
    }

    fun show(shown: Boolean) {
        bar.isVisible = shown
        status.isVisible = shown
        if (!shown) stopTyping()
        if (shown && words == null) helper.execute {
            val read = saved.words()
            main.post {
                words = read
                if (field.hasFocus()) offerHelp()
            }
            // Takes several seconds, so it gets a thread of its own.
            thread { saved.refreshWords() }
        }
    }

    fun type() {
        field.requestFocus()
        // The field can only take the keyboard once the menu is on the screen.
        field.post { keyboard().showSoftInput(field, 0) }
        offerHelp()
    }

    fun stopTyping() {
        main.removeCallbacks(helpSoon)
        asked++
        keyboard().hideSoftInputFromWindow(field.windowToken, 0)
        // The list takes the focus, otherwise it would go straight back to the field.
        results.isVisible = true
        help.isVisible = false
        results.requestFocus()
        field.clearFocus()
    }

    private fun keyboard() = context.getSystemService(InputMethodManager::class.java)

    private fun offerHelp() {
        val text = field.text.toString()
        val cursor = field.selectionStart.coerceIn(0, text.length)
        clear.isInvisible = text.isEmpty()
        val words = words ?: return
        val mine = ++asked
        helper.execute {
            if (mine != asked) return@execute
            val found = suggest(text, cursor, words)
            main.post {
                if (mine != asked) return@post
                lines.show(found)
                help.isVisible = found.isNotEmpty()
                results.isVisible = found.isEmpty()
                help.scrollToPosition(0)
            }
        }
    }

    private fun pick(line: Suggestion) {
        field.setText(line.text)
        field.setSelection(line.cursor)
        if (line.search) search()
    }

    private fun search() {
        val text = field.text.toString().trim()
        if (text.isEmpty()) return
        stopTyping()
        status.setText(R.string.searching)
        val mine = ++request
        fetch({
            val page = Scryfall.search(text, frames)
            // A name with a typing mistake finds nothing, but Scryfall can guess what was meant.
            if (page.total > 0 || !isName(text)) page
            else Scryfall.findName(text)?.let { Scryfall.search(exactly(it), frames) } ?: page
        }) { page ->
            if (mine != request) return@fetch
            if (page == null) status.setText(R.string.network_error) else show(text, page)
        }
    }

    /** Asks Scryfall in the background. [done] gets null when that fails. */
    private fun fetch(ask: () -> Page, done: (Page?) -> Unit) = searcher.execute {
        val page = attempt("Search failed", ask).getOrNull()
        main.post { done(page) }
    }

    private fun show(text: String, page: Page) {
        query = text
        // Printings of one card differ in their look, and different cards in their name.
        found = if (page.oneCard) CardList(page.cards, page.next) { lookOf(it) to it.printing } else CardList(page.cards, page.next)
        val count = when {
            page.total == 0 && page.problems.isNotEmpty() -> null
            page.total == 0 || page.oneCard && page.cards.isEmpty() -> context.getString(R.string.nothing_found)
            page.oneCard -> context.resources.getQuantityString(R.plurals.printings, page.total, page.total, page.cards.first().name)
            else -> context.resources.getQuantityString(R.plurals.cards, page.total, page.total)
        }
        status.text = (listOfNotNull(count) + page.problems).joinToString("\n")
        listener.onFound()
    }

    /** Finds the foil printings of [card]. [done] gets null when Scryfall can't be reached. */
    fun printings(card: Card, done: (CardList?) -> Unit) = fetch({ Scryfall.printings(card, frames) }) { page ->
        done(page?.let { CardList(it.cards, it.next) { card -> card.printing to lookOf(card) } })
    }

    fun more(list: CardList) {
        val next = list.next ?: return
        if (loadingMore === list) return
        loadingMore = list
        fetch({ Scryfall.page(next, frames) }) { page ->
            loadingMore = null
            if (page == null) return@fetch
            list.add(page)
            listener.onMore(list)
        }
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
        searcher.shutdownNow()
        helper.shutdownNow()
    }
}

private class SuggestionList(private val onPick: (Suggestion) -> Unit) : RecyclerView.Adapter<SuggestionList.Line>() {
    class Line(view: View) : RecyclerView.ViewHolder(view) {
        val label: TextView = view.findViewById(R.id.label)
        val note: TextView = view.findViewById(R.id.note)
    }

    private var lines = emptyList<Suggestion>()

    @Suppress("NotifyDataSetChanged") // The whole list is new.
    fun show(lines: List<Suggestion>) {
        this.lines = lines
        notifyDataSetChanged()
    }

    override fun getItemCount() = lines.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Line {
        val line = Line(LayoutInflater.from(parent.context).inflate(R.layout.suggestion, parent, false))
        line.itemView.setOnClickListener { lines.getOrNull(line.bindingAdapterPosition)?.let(onPick) }
        return line
    }

    override fun onBindViewHolder(line: Line, position: Int) {
        line.label.text = lines[position].label
        line.note.text = lines[position].note
    }
}
