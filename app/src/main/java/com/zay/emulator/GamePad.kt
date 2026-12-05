package com.zay.emulator

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.KeyEvent.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Draws the virtual controller and handles multi-touch, sliding and diagonals. */
@SuppressLint("ViewConstructor")
class GamePad(context: Context, private val send: (action: Int, key: Int) -> Unit) : View(context) {
    private class Btn(val label: String, val key: Int, val box: RectF, val id: String)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var buttons = listOf<Btn>()
    private var pressed = setOf<Int>()
    private var u = 0f
    private var padX = 0f
    private var padY = 0f
    private val turbo = context.on("turbo")
    private val tint = when (context.setting("glass")) {
        "Accent" -> ACCENT; "Ice" -> Color.parseColor("#9FD8FF"); "Smoke" -> Color.parseColor("#6A6D80"); else -> Color.WHITE
    }
    private val saved = context.getSharedPreferences("layout", Context.MODE_PRIVATE)
    private var turboDown = false
    private var dragId: String? = null
    private var lastX = 0f
    private var lastY = 0f
    private val repeat = object : Runnable {
        override fun run() {
            val held = pressed.filter { it < 0 }
            if (held.isEmpty()) return
            turboDown = !turboDown
            held.forEach { send(if (turboDown) ACTION_DOWN else ACTION_UP, -it) }
            postDelayed(this, 45)
        }
    }

    var editing = false
        set(value) {
            field = value
            release()
        }

    private fun place(id: String) = "${if (width > height * 1.4f) "w" else "p"}.$id"

    fun resetLayout() {
        saved.edit().clear().apply()
        onSizeChanged(width, height, width, height)
        invalidate()
    }
    private val haptics = context.on("haptics")
    private val strength = if (context.setting("hapticStrength") == "Strong") HapticFeedbackConstants.LONG_PRESS
        else HapticFeedbackConstants.VIRTUAL_KEY
    private val alphaValue = context.setting("opacity").dropLast(1).toInt() * 255 / 100
    private val scale = when (context.setting("padSize")) { "Small" -> 0.85f; "Large" -> 1.12f; else -> 1f }
    private val mirror = context.on("mirror")
    private val swap = context.on("swapAB")
    private val shoulders = context.on("shoulders")
    private val diagonals = context.on("diagonals")
    private val labels = context.on("labels")
    private val dead = when (context.setting("deadZone")) { "Small" -> 0.15f; "Large" -> 0.6f; else -> 0.3f }
    private val activeColor = when (context.setting("padColor")) {
        "White" -> Color.GRAY; "Red" -> Color.parseColor("#E5484D"); "Blue" -> Color.parseColor("#3E7BFA")
        "Green" -> Color.parseColor("#30A46C"); else -> ACCENT
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Portrait uses a 10 x 9 grid. Wide screens put the controls at the two edges.
        val wide = w > h * 1.4f
        u = if (wide) min(w / 20f, h / 9f) else min(w / 10f, h / 9f)
        val top = (h - 9 * u) / 2
        val left = if (wide) 0f else (w - 10 * u) / 2
        val right = if (wide) w - 10 * u else left
        fun at(label: String, key: Int, x: Float, y: Float, bw: Float, bh: Float, id: String = label): Btn {
            val origin = if (x < 5f) left else right
            val cx = origin + x * u
            val px = if (mirror) w - cx else cx
            val cy = top + y * u
            val box = RectF(px - bw * scale * u / 2, cy - bh * scale * u / 2,
                px + bw * scale * u / 2, cy + bh * scale * u / 2)
            box.offset(saved.getFloat(place("$id.x"), 0f) * w, saved.getFloat(place("$id.y"), 0f) * h)
            return Btn(label, key, box, id)
        }
        padX = if (mirror) w - (left + 2.4f * u) else left + 2.4f * u
        padY = top + 4.2f * u
        padX += saved.getFloat(place("dpad.x"), 0f) * w
        padY += saved.getFloat(place("dpad.y"), 0f) * h
        buttons = listOfNotNull(
            at("L", KEYCODE_BUTTON_L1, 1.6f, 0.9f, 2.6f, 1.1f).takeIf { shoulders },
            at("R", KEYCODE_BUTTON_R1, 8.4f, 0.9f, 2.6f, 1.1f).takeIf { shoulders },
            at(if (swap) "A" else "B", if (swap) KEYCODE_BUTTON_A else KEYCODE_BUTTON_B, 6.5f, 4.9f, 1.8f, 1.8f),
            at(if (swap) "B" else "A", if (swap) KEYCODE_BUTTON_B else KEYCODE_BUTTON_A, 8.7f, 3.7f, 1.8f, 1.8f),
            at("TA", -KEYCODE_BUTTON_A, 8.8f, 5.9f, 1.2f, 1.2f).takeIf { turbo },
            at("TB", -KEYCODE_BUTTON_B, 6.4f, 3.0f, 1.2f, 1.2f).takeIf { turbo },
            at("SELECT", KEYCODE_BUTTON_SELECT, 3.7f, 7.7f, 2.1f, 0.9f),
            at("START", KEYCODE_BUTTON_START, 6.3f, 7.7f, 2.1f, 0.9f),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val strengthValue = alphaValue / 255f
        val r = 2.1f * u * scale
        drawGlass(canvas, paint, RectF(padX - r, padY - r, padX + r, padY + r), r, tint, strengthValue, false)
        val arm = 0.62f * u * scale
        val len = 1.85f * u * scale
        drawGlass(canvas, paint, RectF(padX - len, padY - arm, padX + len, padY + arm), arm * 0.6f, tint, strengthValue, false)
        drawGlass(canvas, paint, RectF(padX - arm, padY - len, padX + arm, padY + len), arm * 0.6f, tint, strengthValue, false)
        val arrows = listOf(Triple(KEYCODE_DPAD_UP, "▲", 0f to -1.3f), Triple(KEYCODE_DPAD_DOWN, "▼", 0f to 1.3f),
            Triple(KEYCODE_DPAD_LEFT, "◀", -1.3f to 0f), Triple(KEYCODE_DPAD_RIGHT, "▶", 1.3f to 0f))
        arrows.forEach { (key, text, p) ->
            val x = padX + p.first * u * scale
            val y = padY + p.second * u * scale
            if (key in pressed) {
                val g = 0.55f * u * scale
                drawGlass(canvas, paint, RectF(x - g, y - g, x + g, y + g), g, activeColor, strengthValue, true)
            }
            text(canvas, text, x, y, false)
        }
        buttons.forEach {
            val down = it.key in pressed
            // Pressed buttons sink slightly
            val box = RectF(it.box).apply { if (down) inset(width() * 0.04f, height() * 0.04f) }
            drawGlass(canvas, paint, box, box.height() / 2, if (down) activeColor else tint, strengthValue, down)
            if (labels) text(canvas, it.label, box.centerX(), box.centerY(), false)
        }
        if (editing) text(canvas, "Drag to arrange", width / 2f, u * 0.4f, false)
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, active: Boolean) {
        paint.color = if (active) activeColor else Color.WHITE
        paint.alpha = alphaValue
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = if (value.length > 2) u * 0.36f else if (value.length > 1) u * 0.45f else u * 0.65f
        canvas.drawText(value, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun keysAt(x: Float, y: Float): List<Int> {
        val dx = x - padX
        val dy = y - padY
        if (hypot(dx, dy) < 2.5f * u * scale) {
            val keys = mutableListOf<Int>()
            if (hypot(dx, dy) < dead * u) return keys
            // The 0.4 ratio leaves a wide enough zone for diagonals
            if (abs(dx) > abs(dy) * 0.4f) keys.add(if (dx > 0) KEYCODE_DPAD_RIGHT else KEYCODE_DPAD_LEFT)
            if (abs(dy) > abs(dx) * 0.4f) keys.add(if (dy > 0) KEYCODE_DPAD_DOWN else KEYCODE_DPAD_UP)
            if (!diagonals && keys.size > 1) keys.removeAt(if (abs(dx) > abs(dy)) 1 else 0)
            return keys
        }
        val slack = 0.25f * u
        return buttons.filter {
            x >= it.box.left - slack && x <= it.box.right + slack &&
                y >= it.box.top - slack && y <= it.box.bottom + slack
        }.map { it.key }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (editing) return drag(event)
        val action = event.actionMasked
        val now = mutableSetOf<Int>()
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
            for (i in 0 until event.pointerCount) {
                if (action == MotionEvent.ACTION_POINTER_UP && i == event.actionIndex) continue
                now.addAll(keysAt(event.getX(i), event.getY(i)))
            }
        }
        update(now)
        return true
    }

    private fun drag(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> dragId = buttons.firstOrNull { it.box.contains(e.x, e.y) }?.id
                ?: "dpad".takeIf { hypot(e.x - padX, e.y - padY) < 2.3f * u * scale }
            MotionEvent.ACTION_MOVE -> dragId?.let { id ->
                val dx = e.x - lastX
                val dy = e.y - lastY
                val button = buttons.firstOrNull { it.id == id }
                // Keep every control's centre on screen
                val cx = button?.box?.centerX() ?: padX
                val cy = button?.box?.centerY() ?: padY
                val mx = (cx + dx).coerceIn(0f, width.toFloat()) - cx
                val my = (cy + dy).coerceIn(0f, height.toFloat()) - cy
                if (button != null) button.box.offset(mx, my) else { padX += mx; padY += my }
                saved.edit()
                    .putFloat(place("$id.x"), saved.getFloat(place("$id.x"), 0f) + mx / width)
                    .putFloat(place("$id.y"), saved.getFloat(place("$id.y"), 0f) + my / height)
                    .apply()
                invalidate()
            }
        }
        lastX = e.x
        lastY = e.y
        return true
    }

    fun release() = update(emptySet())

    private fun update(now: Set<Int>) {
        (pressed - now).forEach { send(ACTION_UP, abs(it)) }
        val added = now - pressed
        added.forEach { if (it > 0) send(ACTION_DOWN, it) }
        if (added.isNotEmpty() && haptics) performHapticFeedback(strength)
        pressed = now
        if (added.any { it < 0 }) {
            removeCallbacks(repeat)
            turboDown = false
            post(repeat)
        }
        invalidate()
    }
}
