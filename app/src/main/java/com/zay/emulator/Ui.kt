package com.zay.emulator

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.TextView

val BG = Color.parseColor("#0D0D12")
val CARD = Color.parseColor("#1B1C25")
val ACCENT = Color.parseColor("#E0A95A")

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
}

fun Context.rounded(color: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(14).toFloat()
}

val MUTED = Color.parseColor("#8E90A3")
val LIGHT = Color.parseColor("#F4F4F8")
val LINE = Color.parseColor("#30323F")

fun Context.pill(color: Int, radius: Int = 24) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
    setStroke(dp(1), LINE)
}

/** Click handler with a small press-in animation. */
@SuppressLint("ClickableViewAccessibility")
fun View.tap(onClick: () -> Unit) {
    setOnClickListener { onClick() }
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
        }
        false
    }
}

/** Fade and slide up into place. */
fun View.enter(order: Int = 0) {
    alpha = 0f
    translationY = context.dp(18).toFloat()
    animate().alpha(1f).translationY(0f).setStartDelay(order * 45L).setDuration(320)
        .setInterpolator(DecelerateInterpolator()).start()
}
