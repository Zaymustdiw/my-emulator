package com.zay.emulator

import android.content.Context
import android.view.View
import android.view.ViewGroup

/** Lays children left to right and wraps to a new line, so no choice is hidden off screen. */
class FlowRow(context: Context) : ViewGroup(context) {
    private val gap = context.dp(8)

    /** Walks the lines for a given width, optionally placing the children. Returns the total height. */
    private fun flow(width: Int, place: Boolean): Int {
        var x = 0
        var y = 0
        var line = 0
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            if (x > 0 && x + child.measuredWidth > width) {
                x = 0
                y += line + gap
                line = 0
            }
            if (place) child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
            x += child.measuredWidth + gap
            line = maxOf(line, child.measuredHeight)
        }
        return y + line
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2
            else MeasureSpec.getSize(widthSpec)
        val unbounded = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        for (i in 0 until childCount) {
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), unbounded)
        }
        setMeasuredDimension(width, flow(width, false))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        flow(r - l, true)
    }
}
