package com.zay.emulator

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.TextView

val BG = Color.parseColor("#101018")
val CARD = Color.parseColor("#1D1D2B")
val ACCENT = Color.parseColor("#7C5CFF")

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
