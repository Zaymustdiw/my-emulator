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
var PRESS_SCALE = 1.02f
var BOUNCE = 3f
var SPEED = 1f
var PRESS_LIGHT = true
var MENU_HAPTICS = false
var ENTRANCE = "Rise"
var GLOW_ALPHA = 1f
var TRAIL_LENGTH = 5
var GLOW_PULSE = true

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
    PRESS_SCALE = when (setting("pressScale")) { "Off" -> 1f; "Grow a lot" -> 1.07f; "Shrink" -> 0.96f; else -> 1.02f }
    BOUNCE = when (setting("bounce")) { "None" -> 0f; "Soft" -> 1.5f; "Wobbly" -> 5f; else -> 3f }
    SPEED = when (setting("animSpeed")) { "Slow" -> 1.7f; "Fast" -> 0.6f; else -> 1f }
    PRESS_LIGHT = on("pressLight")
    MENU_HAPTICS = on("menuHaptics")
    ENTRANCE = setting("entrance")
    GLOW_ALPHA = when (setting("glowBrightness")) { "Soft" -> 0.6f; "Bright" -> 1.5f; else -> 1f }
    TRAIL_LENGTH = when (setting("trailLength")) { "Short" -> 3; "Long" -> 10; else -> 5 }
    GLOW_PULSE = on("glowPulse")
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
    if (ANIMATE && PRESS_LIGHT) foreground = light
    setOnTouchListener { v, e ->
        if (!ANIMATE) return@setOnTouchListener false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                light.moveTo(e.x, e.y)
                light.show(true)
                if (MENU_HAPTICS) v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                v.animate().scaleX(PRESS_SCALE).scaleY(PRESS_SCALE).setStartDelay(0).setDuration((140 * SPEED).toLong()).start()
            }
            MotionEvent.ACTION_MOVE -> light.moveTo(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                light.show(false)
                v.animate().scaleX(1f).scaleY(1f).setStartDelay(0)
                    .setInterpolator(OvershootInterpolator(BOUNCE)).setDuration((320 * SPEED).toLong()).start()
            }
        }
        false
    }
}

/** Arrives in the style chosen in Settings > Animations. */
fun View.enter(order: Int = 0) {
    if (!ANIMATE || ENTRANCE == "Off") return
    alpha = 0f
    when (ENTRANCE) {
        "Slide in" -> translationX = -context.dp(36).toFloat()
        "Zoom" -> { scaleX = 0.92f; scaleY = 0.92f }
        "Fade" -> {}
        else -> translationY = context.dp(18).toFloat()
    }
    animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
        .setStartDelay((order * 45 * SPEED).toLong()).setDuration((320 * SPEED).toLong())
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

/**
 * Picks the screen mode that shows 60 frames a second evenly. A 90 Hz screen would show some frames twice as long as
 * others, which looks like judder, so only multiples of 60 Hz are chosen (or the closest rate to 60 if none exists).
 */
fun Activity.matchGameRefresh() {
    @Suppress("DEPRECATION")
    val display = windowManager.defaultDisplay
    val now = display.mode
    val modes = display.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
    val even = modes.filter { Math.abs(it.refreshRate / 60f - Math.round(it.refreshRate / 60f)) < 0.02f }
    val best = even.maxByOrNull { it.refreshRate } ?: modes.minByOrNull { Math.abs(it.refreshRate - 60f) } ?: return
    window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
}
