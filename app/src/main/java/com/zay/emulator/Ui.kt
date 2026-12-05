package com.zay.emulator

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.TextView

var BG = Color.parseColor("#08131A")
var CARD = Color.parseColor("#12242D")
var ACCENT = Color.parseColor("#5EE6D0")
var ANIMATE = true

fun Context.loadTheme() {
    val theme = THEMES.getValue(setting("theme"))
    BG = if (on("black")) Color.BLACK else Color.parseColor(theme.base)
    CARD = Color.parseColor(if (on("black")) "#0B1013" else theme.card)
    SECOND = Color.parseColor(theme.second)
    ACCENT = Color.parseColor(ACCENTS[setting("accent")] ?: theme.accent)
    ANIMATE = on("animations")
    CORNER = when (setting("corners")) { "Soft" -> 0.55f; "Sharp" -> 0.2f; else -> 1f }
    GLASS = when (setting("glassLevel")) { "Subtle" -> 0.45f; "Bold" -> 1.15f; else -> 0.75f }
    TEXT_SCALE = when (setting("textSize")) { "Small" -> 0.9f; "Large" -> 1.12f; else -> 1f }
    FONT = setting("font")
    BACKDROP = setting("backdrop")
    GLOW = setting("glow")
    GLOW_SIZE = when (setting("glowSize")) { "Small" -> 0.65f; "Large" -> 1.5f; else -> 1f }
    GLOW_TRAIL = on("glowTrail")
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
    text = value
    textSize = size * TEXT_SCALE
    setTextColor(color)
    typeface = when (FONT) {
        "Serif" -> Typeface.SERIF
        "Mono" -> Typeface.MONOSPACE
        "Light" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
        "Condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        else -> Typeface.DEFAULT
    }
}

fun Context.rounded(color: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(14) * CORNER
}

val MUTED = Color.parseColor("#8AA3AD")
val LIGHT = Color.parseColor("#EEF8F8")
val LINE = Color.parseColor("#24404B")

fun Context.pill(color: Int, radius: Int = 24) =
    GlassDrawable(dp(radius) * CORNER, if (color == CARD || color == BG) Color.WHITE else color)

/** Click handler with glass hover light and a springy lift. */
@SuppressLint("ClickableViewAccessibility")
fun View.tap(corner: Int = 24, onClick: () -> Unit) {
    setOnClickListener { onClick() }
    val light = TouchLight(context.dp(corner) * CORNER, ACCENT)
    if (ANIMATE) foreground = light
    setOnTouchListener { v, e ->
        if (!ANIMATE) return@setOnTouchListener false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                light.moveTo(e.x, e.y)
                light.show(true)
                v.animate().scaleX(1.02f).scaleY(1.02f).setStartDelay(0).setDuration(140).start()
            }
            MotionEvent.ACTION_MOVE -> light.moveTo(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                light.show(false)
                v.animate().scaleX(1f).scaleY(1f).setStartDelay(0)
                    .setInterpolator(OvershootInterpolator(3f)).setDuration(320).start()
            }
        }
        false
    }
}

/** Fade and slide up into place. */
fun View.enter(order: Int = 0) {
    if (!ANIMATE) return
    alpha = 0f
    translationY = context.dp(18).toFloat()
    animate().alpha(1f).translationY(0f).setStartDelay(order * 45L).setDuration(320)
        .setInterpolator(DecelerateInterpolator()).withLayer().start()
}

/** Asks for the screen's fastest refresh rate at its current resolution. */
fun Activity.smoothest() {
    @Suppress("DEPRECATION")
    val display = windowManager.defaultDisplay
    val now = display.mode
    val best = display.supportedModes
        .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
}
