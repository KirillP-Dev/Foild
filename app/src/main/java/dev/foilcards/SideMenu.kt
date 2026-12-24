package dev.foilcards

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import kotlin.math.abs

/** A drawer that opens with a swipe that starts anywhere near the left border, not only on the last few pixels. */
class SideMenu(context: Context, attrs: AttributeSet?) : DrawerLayout(context, attrs) {
    private val border = context.dp(64f)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    /** The current touch started at the border and could still become a swipe. */
    private var waiting = false
    /** The current touch has opened the menu, and the rest of it does nothing. */
    private var done = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
            waiting = event.x < border && !isDrawerVisible(GravityCompat.START)
            done = false
        }
        // The usual drawer follows the finger when the touch starts right at the edge.
        return super.onInterceptTouchEvent(event) || opens(event)
    }

    // Moves arrive here instead when the touch started where nothing else reacts to it.
    override fun onTouchEvent(event: MotionEvent): Boolean = done || opens(event) || super.onTouchEvent(event)

    /** True once the current touch has turned into a swipe from the border, which opens the menu. */
    private fun opens(event: MotionEvent): Boolean {
        if (!waiting || event.actionMasked != MotionEvent.ACTION_MOVE) return false
        if (isDrawerVisible(GravityCompat.START)) {
            waiting = false
            return false
        }
        val across = event.x - downX
        val down = abs(event.y - downY)
        if (across > slop && across > down) {
            waiting = false
            done = true
            open()
            return true
        }
        if (down > slop || across < -slop) waiting = false
        return false
    }

    /**
     * With gesture navigation Android itself takes swipes that start on the very edge, as "back". When that
     * comes from the left while the menu is closed, it opens the menu. "Back" from the right still leaves the app.
     */
    fun handleBack(activity: AppCompatActivity) {
        activity.onBackPressedDispatcher.addCallback(activity, object : OnBackPressedCallback(true) {
            private var fromLeft = false

            override fun handleOnBackStarted(backEvent: BackEventCompat) {
                // The back button has no position.
                fromLeft = backEvent.swipeEdge == BackEventCompat.EDGE_LEFT && !backEvent.touchX.isNaN()
            }

            override fun handleOnBackCancelled() { fromLeft = false }

            override fun handleOnBackPressed() {
                val swipe = fromLeft
                fromLeft = false
                when {
                    isDrawerVisible(GravityCompat.START) -> close()
                    swipe -> open()
                    else -> {
                        isEnabled = false
                        activity.onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
    }
}
