package dev.foilcards

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.google.android.material.color.MaterialColors
import kotlin.math.hypot

/** A round pad whose knob stays where it is left. It sets where the light rests on the card. */
class JoystickView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    /** Knob position, -1..1 on each axis, right and up. */
    var knobX = 0f
        private set
    var knobY = 0f
        private set

    /** Called while the user moves the knob. The last value is true once the finger lifts. */
    var onMove: ((Float, Float, Boolean) -> Unit)? = null

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1.5f)
        color = MaterialColors.getColor(this@JoystickView, com.google.android.material.R.attr.colorOutline)
    }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MaterialColors.getColor(this@JoystickView, androidx.appcompat.R.attr.colorPrimary) }
    private val pad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(this@JoystickView, com.google.android.material.R.attr.colorSurfaceContainerHigh)
    }
    private val knobRadius = context.dp(13f)

    fun set(x: Float, y: Float) {
        val length = maxOf(1f, hypot(x, y))
        knobX = x / length
        knobY = y / length
        invalidate()
    }

    private fun reach() = minOf(width, height) / 2f - knobRadius - ring.strokeWidth

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        canvas.drawCircle(x, y, reach() + knobRadius, pad)
        canvas.drawCircle(x, y, reach() + knobRadius, ring)
        canvas.drawCircle(x, y, context.dp(2f), ring)
        canvas.drawCircle(x + knobX * reach(), y - knobY * reach(), knobRadius, knob)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val done = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL
        if (event.actionMasked != MotionEvent.ACTION_CANCEL) {
            set((event.x - width / 2f) / reach(), (height / 2f - event.y) / reach())
        }
        onMove?.invoke(knobX, knobY, done)
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
