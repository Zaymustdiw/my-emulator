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
    private class Btn(val label: String, val key: Int, val box: RectF)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var buttons = listOf<Btn>()
    private var pressed = setOf<Int>()
    private var u = 0f
    private var padX = 0f
    private var padY = 0f
    private val haptics = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("haptics", true)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Layout is designed on a 10 x 9 grid and scaled to fit
        u = min(w / 10f, h / 9f)
        val top = (h - 9 * u) / 2
        val left = (w - 10 * u) / 2
        fun at(label: String, key: Int, x: Float, y: Float, bw: Float, bh: Float) =
            Btn(label, key, RectF(left + (x - bw / 2) * u, top + (y - bh / 2) * u,
                left + (x + bw / 2) * u, top + (y + bh / 2) * u))
        padX = left + 2.4f * u
        padY = top + 4.2f * u
        buttons = listOf(
            at("L", KEYCODE_BUTTON_L1, 1.6f, 0.9f, 2.6f, 1.1f),
            at("R", KEYCODE_BUTTON_R1, 8.4f, 0.9f, 2.6f, 1.1f),
            at("B", KEYCODE_BUTTON_B, 6.5f, 4.9f, 1.9f, 1.9f),
            at("A", KEYCODE_BUTTON_A, 8.7f, 3.7f, 1.9f, 1.9f),
            at("SELECT", KEYCODE_BUTTON_SELECT, 3.7f, 7.7f, 2.1f, 0.9f),
            at("START", KEYCODE_BUTTON_START, 6.3f, 7.7f, 2.1f, 0.9f),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val arm = 0.7f * u
        val len = 2f * u
        paint.color = CARD
        canvas.drawRoundRect(padX - len, padY - arm, padX + len, padY + arm, u / 4, u / 4, paint)
        canvas.drawRoundRect(padX - arm, padY - len, padX + arm, padY + len, u / 4, u / 4, paint)
        val arrows = listOf(Triple(KEYCODE_DPAD_UP, "▲", 0f to -1.35f), Triple(KEYCODE_DPAD_DOWN, "▼", 0f to 1.35f),
            Triple(KEYCODE_DPAD_LEFT, "◀", -1.35f to 0f), Triple(KEYCODE_DPAD_RIGHT, "▶", 1.35f to 0f))
        arrows.forEach { (key, text, p) -> text(canvas, text, padX + p.first * u, padY + p.second * u, key in pressed) }
        buttons.forEach {
            paint.color = if (it.key in pressed) ACCENT else CARD
            val r = it.box.height() / 2
            canvas.drawRoundRect(it.box, r, r, paint)
            text(canvas, it.label, it.box.centerX(), it.box.centerY(), false)
        }
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, active: Boolean) {
        paint.color = if (active) ACCENT else Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = if (value.length > 1) u * 0.4f else u * 0.65f
        canvas.drawText(value, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun keysAt(x: Float, y: Float): List<Int> {
        val dx = x - padX
        val dy = y - padY
        if (hypot(dx, dy) < 2.5f * u) {
            val keys = mutableListOf<Int>()
            if (hypot(dx, dy) < 0.3f * u) return keys
            // The 0.4 ratio leaves a wide enough zone for diagonals
            if (abs(dx) > abs(dy) * 0.4f) keys.add(if (dx > 0) KEYCODE_DPAD_RIGHT else KEYCODE_DPAD_LEFT)
            if (abs(dy) > abs(dx) * 0.4f) keys.add(if (dy > 0) KEYCODE_DPAD_DOWN else KEYCODE_DPAD_UP)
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

    fun release() = update(emptySet())

    private fun update(now: Set<Int>) {
        (pressed - now).forEach { send(ACTION_UP, it) }
        val added = now - pressed
        added.forEach { send(ACTION_DOWN, it) }
        if (added.isNotEmpty() && haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        pressed = now
        invalidate()
    }
}
