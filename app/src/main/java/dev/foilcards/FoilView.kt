package dev.foilcards

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.google.android.material.color.MaterialColors
import kotlin.math.abs

/**
 * Shows one card, flat on the screen. [move] and [setLight] move the light on it, and a dragging finger leans it.
 * [FoilRenderer] says what each of the functions does.
 */
class FoilView(context: Context, attrs: AttributeSet?) : GLSurfaceView(context, attrs) {
    private val background = MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurface)
    private val renderer = FoilRenderer(context.assets, background, ::requestRender) { post { onError?.invoke() } }
    private var downX = 0f
    private var downY = 0f
    private var tapping = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    var onError: (() -> Unit)? = null

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun show(card: Layer, under: Layer?, back: Layer?) = update { show(card, under, back) }

    fun clear() = update { clear() }

    fun move(x: Float, y: Float, turn: Float) = update { setPhone(x, y, turn) }

    fun setLight(x: Float, y: Float) = update { setLight(x, y) }

    fun setBrightness(value: Float) = update { setBrightness(value) }

    fun flip() = update { flip() }

    fun setPeel(value: Float) = update { setPeel(value) }

    fun tune(tuning: Tuning, value: Float) = update { tune(tuning, value) }

    fun setRoom(pixels: Float) = update { setRoom(pixels) }

    private inline fun update(change: FoilRenderer.() -> Unit) {
        renderer.change()
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                tapping = true
            }
            // Dragging half the card's width leans it all the way.
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = downY - event.y
                if (abs(dx) + abs(dy) > slop) tapping = false
                if (!tapping) {
                    renderer.setFingerLean((dx / width * 2).coerceIn(-1f, 1f), (dy / width * 2).coerceIn(-1f, 1f))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                renderer.setFingerLean(0f, 0f)
                if (tapping && event.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        requestRender()
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
