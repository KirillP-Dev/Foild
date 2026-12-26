package dev.foilcards

import android.content.Intent
import android.graphics.Rect
import android.net.http.HttpResponseCache
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.DynamicColors
import com.google.android.material.slider.Slider
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

private enum class Mode { GALLERY, SEARCH }

private enum class Tool(val button: Int, val content: Int) {
    PRINTING(R.id.tool_printing, R.id.printings_row),
    FOIL(R.id.tool_foil, R.id.treatments_row), LIGHT(R.id.tool_light, R.id.light),
    TUNE(R.id.tool_tune, R.id.tune), PEEL(R.id.tool_peel, R.id.peel_row),
}

class MainActivity : AppCompatActivity() {
    private val background = Executors.newSingleThreadExecutor()
    private lateinit var tilt: Tilt
    private val cardView: FoilView by view(R.id.card)
    private val drawer: SideMenu by view(R.id.root)
    private val title: View by view(R.id.title)
    private val titleName: TextView by view(R.id.title_name)
    private val titlePrinting: TextView by view(R.id.title_printing)
    private val searchBar: View by view(R.id.search_bar)
    private val openSearch: TextView by view(R.id.open_search)
    private val progress: View by view(R.id.progress)
    private val message: TextView by view(R.id.message)
    private val tools: View by view(R.id.tools)
    private val toolButtons by lazy(LazyThreadSafetyMode.NONE) { Tool.entries.associateWith { findViewById<MaterialButton>(it.button) } }
    private val toolContents by lazy(LazyThreadSafetyMode.NONE) { Tool.entries.associateWith { findViewById<View>(it.content) } }
    private val flip: View by view(R.id.flip)
    private val brightnessRow: View by view(R.id.brightness_row)
    private val panel: View by view(R.id.panel)
    private val treatments: ChipGroup by view(R.id.treatments)
    private val peel: Slider by view(R.id.peel)
    private val printingsRow: RecyclerView by view(R.id.printings)
    private val printingsStatus: TextView by view(R.id.printings_status)
    private val previous: View by view(R.id.previous)
    private val next: View by view(R.id.next)
    private val modes: MaterialButtonToggleGroup by view(R.id.modes)
    private val tiles: RecyclerView by view(R.id.grid)

    private lateinit var search: SearchPanel
    private lateinit var tuning: TuningPanel
    private var open: Tool? = null

    private val grid = CardGrid(onPick = ::pick)
    /** The printings of [printingsOf], the card on the screen when the Printing tool was last open. */
    private val printingTiles by lazy { CardGrid(dp(96f).toInt(), ::pickPrinting) }
    private var printings = CardList()
    private var printingsOf: Card? = null
    private var shown: Card? = null
    private val scans by lazy { Scans(this) }
    private val saved by lazy { Saved(this) }
    private val artist by lazy { CardArtist(assets, saved, scans, later) }
    /** Drops what comes in after closing, because a card may still be in the works then. */
    private val later = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, LinkedBlockingQueue(), ThreadPoolExecutor.DiscardPolicy())
    private var mode = Mode.GALLERY
    private var gallery = CardList()
    /** The list that the card on the screen comes from. The arrows step through it. */
    private var showing = CardList()
    private var neonInk = false
    private var sticker = false
    private var twoSided = false
    private var controlsShown = true
    private val frames by lazy { SpecialFrames(JSONObject(assets.readText("masks/frames.json"))) }
    /** Goes up with every request, so that a slow answer to an old one is ignored. */
    @Volatile private var request = 0

    @Suppress("DEPRECATION") // The replacements for the system bar calls need Android 11.
    override fun onCreate(savedInstanceState: Bundle?) {
        DynamicColors.applyToActivityIfAvailable(this)
        super.onCreate(savedInstanceState)
        attempt("No picture cache") {
            if (HttpResponseCache.getInstalled() == null) HttpResponseCache.install(File(cacheDir, "http"), 100L shl 20)
        }
        if (Build.VERSION.SDK_INT >= 28) {
            // Otherwise the window shrinks away from the camera cutout when the status bar hides.
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContentView(R.layout.activity_main)
        findViewById<Slider>(R.id.brightness).addOnChangeListener { _, value, _ -> cardView.setBrightness(value) }
        peel.addOnChangeListener { _, value, _ -> cardView.setPeel(value) }
        tuning = TuningPanel(findViewById(R.id.tunings), cardView::tune)
        findViewById<View>(R.id.reset_tuning).setOnClickListener { tuning.reset() }
        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> makeRoom() }
        for ((tool, button) in toolButtons) button.setOnClickListener {
            open = if (open == tool) null else tool
            showTools()
        }
        flip.setOnClickListener { cardView.flip() }
        setUpMenu()
        tilt = Tilt(this, cardView::move)
        cardView.setOnClickListener { showControls(!controlsShown) }
        val saved = getPreferences(MODE_PRIVATE)
        val joystick = findViewById<JoystickView>(R.id.joystick)
        joystick.set(saved.getFloat("lightX", 0f), saved.getFloat("lightY", 0f))
        cardView.setLight(joystick.knobX, joystick.knobY)
        fun placeLight(x: Float, y: Float, save: Boolean) {
            cardView.setLight(x, y)
            if (save) saved.edit().putFloat("lightX", x).putFloat("lightY", y).apply()
        }
        joystick.onMove = ::placeLight
        findViewById<View>(R.id.reset_light).setOnClickListener {
            tilt.recenter()
            cardView.move(0f, 0f, 0f)
            joystick.set(0f, 0f)
            placeLight(0f, 0f, true)
        }
        cardView.onError = { say(getString(R.string.gl_error)) }

        val content = findViewById<View>(R.id.content)
        val menu = findViewById<View>(R.id.menu)
        val lists = listOf(tiles, findViewById(R.id.suggestions))
        drawer.setOnApplyWindowInsetsListener { _, insets ->
            // Room for the system bars is kept even while they are hidden, so the card never moves.
            content.setPadding(
                insets.stableInsetLeft, insets.stableInsetTop,
                insets.stableInsetRight, insets.stableInsetBottom,
            )
            menu.setPadding(insets.stableInsetLeft, insets.stableInsetTop, 0, 0)
            // The keyboard lies over the end of the lists, so they can be scrolled further.
            val bottom = maxOf(insets.stableInsetBottom, insets.systemWindowInsetBottom)
            for (list in lists) list.setPadding(list.paddingLeft, 0, list.paddingRight, bottom)
            insets
        }

        window.decorView.systemUiVisibility = LAYOUT_BEHIND_BARS

        loadGallery(showFirst = savedInstanceState != null || !openScan(intent))
    }

    private fun setUpMenu() {
        tiles.layoutManager = GridLayoutManager(this, 3)
        tiles.adapter = grid
        tiles.setHasFixedSize(true)
        tiles.onNearEnd(24) { search.more(menuList()) }
        printingsRow.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        printingsRow.adapter = printingTiles
        printingsRow.onNearEnd(10) { search.more(printings) }
        search = SearchPanel(findViewById(R.id.menu), saved, frames, object : SearchPanel.Listener {
            override fun onFound() {
                openSearch.text = search.query
                if (mode == Mode.SEARCH) fillMenu()
            }

            override fun onMore(list: CardList) {
                if (menuList() === list) grid.grow()
                if (printings === list) printingTiles.grow()
                updateArrows()
            }
        })
        findViewById<View>(R.id.open_menu).setOnClickListener { drawer.open() }
        openSearch.setOnClickListener {
            switchTo(Mode.SEARCH)
            drawer.open()
            search.type()
        }
        modes.addOnButtonCheckedListener { _, id, checked ->
            if (checked) switchTo(if (id == R.id.mode_gallery) Mode.GALLERY else Mode.SEARCH)
        }
        previous.setOnClickListener { step(-1) }
        next.setOnClickListener { step(1) }
        updateArrows()
        drawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerClosed(view: View) = search.stopTyping()
        })
        drawer.handleBack(this)
        if (Build.VERSION.SDK_INT >= 29) {
            // Lets the menu follow the finger from the very edge. Android allows it for 200 dp of the height.
            drawer.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                val half = dp(100f).toInt()
                val middle = view.height / 2
                view.systemGestureExclusionRects = listOf(Rect(0, middle - half, dp(32f).toInt(), middle + half))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openScan(intent)
    }

    override fun onResume() {
        super.onResume()
        cardView.onResume()
        tilt.start()
    }

    override fun onPause() {
        tilt.stop()
        cardView.onPause()
        super.onPause()
    }

    override fun onStop() {
        HttpResponseCache.getInstalled()?.flush()
        super.onStop()
    }

    override fun onDestroy() {
        search.close()
        background.shutdownNow()
        later.shutdown()
        grid.close()
        printingTiles.close()
        super.onDestroy()
    }

    /** Shows the card that a foil map from the scanner app belongs to. False if nothing was shared. */
    private fun openScan(intent: Intent): Boolean {
        if (intent.action != Intent.ACTION_SEND) return false
        startLoading(clear = true)
        title.isInvisible = true
        load({ scans.receive(intent)?.let { Scryfall.card(it, frames) } }) { card ->
            if (card == null) say(getString(R.string.unknown_scan)) else show(CardList(listOf(card)), 0)
        }
        return true
    }

    private fun loadGallery(showFirst: Boolean) {
        if (showFirst) {
            startLoading(clear = true)
            title.isInvisible = true
        }
        load({ saved.examples(frames) }, always = true) { found ->
            gallery = CardList(found) { lookOf(it) to it.name }
            if (mode == Mode.GALLERY) fillMenu()
            if (showFirst && showing.cards.isEmpty()) show(gallery, 0)
        }
        later.execute(saved::refreshExamples)
    }

    private fun pick(position: Int) {
        drawer.close()
        show(menuList(), position)
    }

    private fun show(list: CardList, position: Int) {
        val card = list.cards.getOrNull(position) ?: return
        showing = list
        list.picked = position
        if (menuList() === list) grid.pick(position)
        updateArrows()
        // The arrows soon get to the end of what is loaded.
        if (position >= list.cards.size - 10) search.more(list)

        showInstead(card)
        val mine = request
        for (near in listOf(position + 1, position - 1)) list.cards.getOrNull(near)?.let { prepare(it, mine) }
    }

    private fun showInstead(card: Card) {
        shown = card
        val options = treatmentsOf(card)
        // Without clearing there is no empty moment between two cards that are ready.
        startLoading(clear = artist.ready(card, options.first()) == null)
        titleName.text = card.name
        titlePrinting.text = card.printing
        title.isInvisible = !controlsShown
        for (treatment in options) {
            val chip = layoutInflater.inflate(R.layout.treatment, treatments, false) as Chip
            chip.id = View.generateViewId()
            chip.text = treatment.label
            chip.setOnCheckedChangeListener { _, checked -> if (checked) apply(card, treatment) }
            treatments.addView(chip)
        }
        (treatments.getChildAt(0) as Chip).isChecked = true
    }

    private fun pickPrinting(position: Int) {
        val card = printings.cards.getOrNull(position) ?: return
        if (card.id == shown?.id) return
        val known = showing.cards.indexOfFirst { it.id == card.id }
        when {
            known >= 0 -> show(showing, known)
            // The gallery keeps its test cards, so this one is shown by itself and the arrows go on from the same place.
            showing === gallery -> showInstead(card)
            else -> {
                showing.replace(showing.picked, card)
                show(showing, showing.picked)
            }
        }
    }

    private fun loadPrintings() {
        val card = shown ?: return
        val before = printingsOf
        val same = before != null && if (card.oracleId != null) card.oracleId == before.oracleId else card.name == before.name
        fun mark() {
            val at = printings.cards.indexOfFirst { it.id == shown?.id }
            if (at == printings.picked) return
            printings.picked = at
            printingTiles.pick(at)
            if (at >= 0) printingsRow.scrollToPosition(at)
        }
        if (same) return mark()
        printingsOf = card
        printings = CardList()
        printingTiles.show(printings)
        printingsStatus.setText(R.string.loading)
        search.printings(card) { found ->
            if (printingsOf !== card || isDestroyed) return@printings
            // Opening the tool again gives it another try.
            if (found == null) printingsOf = null
            printingsStatus.setText(if (found == null) R.string.network_error else if (found.cards.isEmpty()) R.string.no_printings else R.string.nothing)
            printings = found ?: return@printings
            printingTiles.show(printings)
            mark()
        }
    }

    /** Works out a card before it is asked for, unless another one was picked in the meantime. */
    private fun prepare(card: Card, mine: Int) = background.execute {
        if (mine != request) return@execute
        attempt("Not prepared: ${card.name}") { artist.make(card, treatmentsOf(card).first()) }
    }

    private fun treatmentsOf(card: Card): List<Treatment> =
        (if (scans.has(card)) listOf(Treatment(getString(R.string.scanned), Foil.TRADITIONAL, true)) else emptyList()) + card.treatments

    private fun apply(card: Card, treatment: Treatment) {
        fun display(art: CardArt) {
            progress.isVisible = false
            cardView.show(art.card, art.under, art.back)
            cardView.contentDescription =
                getString(R.string.card_description, card.name, card.printing, treatment.label)
            titlePrinting.text = getString(R.string.printing_and_foil, card.printing, treatment.label)
            neonInk = treatment.foil == Foil.NEON_INK
            sticker = art.under != null
            twoSided = art.back != null
            tuning.show(treatment.foil)
            showTools()
        }
        val ready = artist.ready(card, treatment)
        if (ready != null) {
            request++
            display(ready)
        } else {
            load({ artist.make(card, treatment) }, done = ::display)
        }
    }

    private fun step(by: Int) {
        val position = showing.picked + by
        if (position !in showing.cards.indices) return
        show(showing, position)
        if (menuList() === showing) tiles.scrollToPosition(position)
    }

    private fun updateArrows() {
        previous.isInvisible = !controlsShown || showing.picked <= 0
        next.isInvisible = !controlsShown || showing.picked >= showing.cards.size - 1
    }

    private fun menuList() = if (mode == Mode.GALLERY) gallery else search.found

    private fun switchTo(wanted: Mode) {
        if (wanted == mode) return
        menuList().scroll = tiles.layoutManager?.onSaveInstanceState()
        mode = wanted
        modes.check(if (mode == Mode.GALLERY) R.id.mode_gallery else R.id.mode_search)
        search.show(mode == Mode.SEARCH)
        fillMenu()
    }

    private fun fillMenu() {
        val list = menuList()
        grid.show(list)
        val layout = tiles.layoutManager!!
        if (list.scroll != null) layout.onRestoreInstanceState(list.scroll) else layout.scrollToPosition(0)
    }

    /** Brings the bar and its panel up to date with the card. Tools that do nothing for this card can't be opened. */
    private fun showTools() {
        tools.isInvisible = !controlsShown || showing.cards.isEmpty()
        toolButtons.getValue(Tool.FOIL).isEnabled = treatments.childCount > 1
        toolButtons.getValue(Tool.TUNE).isEnabled = !tuning.isEmpty
        toolButtons.getValue(Tool.PEEL).isVisible = sticker
        flip.isVisible = twoSided
        // An open tool stays picked, so its panel is back with the next card that has a use for it.
        val tool = open?.takeIf { controlsShown && toolButtons.getValue(it).run { isEnabled && isVisible } }
        for ((each, button) in toolButtons) button.isChecked = each == tool
        for ((each, content) in toolContents) content.isVisible = each == tool
        if (tool == Tool.PRINTING) loadPrintings()
        brightnessRow.isVisible = tool == Tool.LIGHT && neonInk
        panel.isVisible = tool != null
        if (tool == null) makeRoom()
    }

    private fun makeRoom() = cardView.setRoom(if (panel.isVisible) panel.height.toFloat() else 0f)

    @Suppress("DEPRECATION") // The replacement needs Android 11.
    private fun showControls(show: Boolean) {
        if (showing.cards.isEmpty()) return
        controlsShown = show
        // INVISIBLE keeps their space. If the layout changed, the card would jump for a frame.
        title.isInvisible = !show
        searchBar.isInvisible = !show
        updateArrows()
        showTools()
        window.decorView.systemUiVisibility = LAYOUT_BEHIND_BARS or if (show) 0 else
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun startLoading(clear: Boolean) {
        if (clear) cardView.clear()
        cardView.contentDescription = null
        neonInk = false
        sticker = false
        twoSided = false
        peel.value = 0f
        treatments.removeAllViews()
        tuning.show(Foil.NONE)
        titlePrinting.text = ""
        message.text = ""
        progress.isVisible = clear
        if (clear) showTools()
    }

    private fun say(text: String) {
        progress.isVisible = false
        message.text = text
    }

    /** Does [work] in the background and hands its result to [done], unless something else was asked for since. */
    private fun <T> load(work: () -> T, always: Boolean = false, done: (T) -> Unit) {
        val mine = if (always) request else ++request
        background.execute {
            // Several quick steps in a row leave only the last card to load.
            if (mine != request && !always) return@execute
            val result = attempt("Load failed", work)
            runOnUiThread {
                if (mine != request && !always || isDestroyed) return@runOnUiThread
                result.onSuccess(done).onFailure { say(getString(R.string.network_error)) }
            }
        }
    }

    private fun <T : View> view(id: Int) = lazy(LazyThreadSafetyMode.NONE) { findViewById<T>(id) }

    /** Calls [load] while fewer than [left] items remain after the visible ones, so there is time to fetch more. */
    private fun RecyclerView.onNearEnd(left: Int, load: () -> Unit) = addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
            val last = (layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
            if (last >= adapter!!.itemCount - left) load()
        }
    })

    @Suppress("DEPRECATION")
    private companion object {
        /** The window always reaches behind the system bars, so hiding them doesn't resize it. */
        const val LAYOUT_BEHIND_BARS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }
}
