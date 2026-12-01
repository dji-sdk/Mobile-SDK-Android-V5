package com.dji.open.pilot.plugin.sampleitem.intelligentflight

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView

/** Keep the 30-line diagnostics scrollable without stealing map taps or manual target gestures. */
class IntelligentFlightStatusView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AppCompatTextView(context, attrs) {
    private var isScrolling = false
    private var lastY = 0f

    /** Only the narrow scrollbar gutter captures touches; diagnostics themselves are transparent to input. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isScrolling = event.x >= width - SCROLL_GUTTER_DP * resources.displayMetrics.density
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> if (isScrolling) {
                scrollContent((lastY - event.y).toInt())
                lastY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasScrolling = isScrolling
                isScrolling = false
                if (wasScrolling) performClick()
                return wasScrolling
            }
        }
        return isScrolling
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        if (event.action == MotionEvent.ACTION_SCROLL) {
            scrollContent((-event.getAxisValue(MotionEvent.AXIS_VSCROLL) * lineHeight).toInt())
            true
        } else super.dispatchGenericMotionEvent(event)

    private fun scrollContent(delta: Int) {
        val maximum = ((layout?.height ?: 0) - height + totalPaddingTop + totalPaddingBottom).coerceAtLeast(0)
        scrollTo(0, (scrollY + delta).coerceIn(0, maximum))
    }

    companion object {
        private const val SCROLL_GUTTER_DP = 20
    }
}
