package com.zay.emulator

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.KeyEvent.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/** Draws the virtual controller and handles multi-touch, sliding and diagonals. */
@SuppressLint("ViewConstructor")
class GamePad(context: Context, private val ds: Boolean = false, private val psp: Boolean = false,
              private val send: (action: Int, key: Int) -> Unit) : View(context) {
    /** Reports the PSP analog stick, each axis from -1 to 1. */
    var analog: ((Float, Float) -> Unit)? = null
    private var stickMode = psp && context.setting("pspStick") == "Analog stick"
    private var lastAx = 0f
    private var lastAy = 0f
    private val diamond = ds || psp
    // PSP games get a small separate D-pad as well as the analog stick
    private var d2x = 0f
    private var d2y = 0f
    /** Touches that land on no control are passed on, so the DS touch screen works under the controls. */
    var touchThrough: ((MotionEvent) -> Unit)? = null
    private var screenId = -1
    private class Btn(val label: String, val key: Int, val box: RectF, val id: String)
    private val faces = mapOf("A" to "\u25CB", "B" to "\u2715", "X" to "\u25B3", "Y" to "\u25A1")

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
    private val saved = context.getSharedPreferences(Profile.name(context, "layout"), Context.MODE_PRIVATE)
    private var turboDown = false
    private val style = context.setting("dpadStyle")
    private val joystick = style == "Joystick"
    private val disk get() = style == "Disk" || joystick || stickMode
    private val autoHide = context.on("autoHide")
    private var homeX = 0f
    private var homeY = 0f
    private var floatId = -1
    private var lastUse = SystemClock.uptimeMillis()
    private var dpadShow = 1f
    private var lastFrame = 0L
    private val idleCheck = Runnable { invalidate() }
    private val dpadKeys = setOf(KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT)

    init { touchedDpad() }

    /** Restarts the 3 second countdown after which the direction pad fades out. */
    private fun touchedDpad() {
        lastUse = SystemClock.uptimeMillis()
        removeCallbacks(idleCheck)
        postDelayed(idleCheck, 3050)
        invalidate()
    }

    // The joystick appears under the thumb anywhere in this strip of the screen
    private fun inZone(x: Float) = if (mirror) x > width * 0.68f else x < width * 0.32f

    private fun onButton(x: Float, y: Float): Boolean {
        val slack = 0.25f * u
        return buttons.any { x >= it.box.left - slack && x <= it.box.right + slack && y >= it.box.top - slack && y <= it.box.bottom + slack }
    }

    private fun floatTouch(event: MotionEvent) {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val i = event.actionIndex
            val x = event.getX(i)
            val y = event.getY(i)
            if (floatId < 0 && inZone(x) && !onButton(x, y)) {
                floatId = event.getPointerId(i)
                val reach = 2.5f * u * scale
                padX = x.coerceIn(reach, width - reach)
                padY = y.coerceIn(reach, height - reach)
                touchedDpad()
            }
        }
        val lifted = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
            (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.actionIndex) == floatId)
        if (floatId >= 0 && lifted) {
            floatId = -1
            padX = homeX
            padY = homeY
            touchedDpad()
        }
    }
    private val finish = context.setting("finish")
    private val combos = listOf(context.setting("combo1"), context.setting("combo2"))
    private var sent = setOf<Int>()
    private var stickX = 0f
    private var stickY = 0f

    private fun expand(key: Int): List<Int> = if (key < COMBO) listOf(key) else when (combos[key - COMBO]) {
        "A+B" -> listOf(KEYCODE_BUTTON_A, KEYCODE_BUTTON_B)
        "L+A" -> listOf(KEYCODE_BUTTON_L1, KEYCODE_BUTTON_A)
        "R+A" -> listOf(KEYCODE_BUTTON_R1, KEYCODE_BUTTON_A)
        "L+R" -> listOf(KEYCODE_BUTTON_L1, KEYCODE_BUTTON_R1)
        else -> listOf(KEYCODE_BUTTON_A, KEYCODE_BUTTON_B, KEYCODE_BUTTON_SELECT, KEYCODE_BUTTON_START)
    }

    private fun surface(canvas: Canvas, box: RectF, radius: Float, color: Int, strength: Float, lit: Boolean, shape: Path? = null) {
        val path = shape ?: Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) }
        if (finish == "Glass") return drawGlass(canvas, paint, box, radius, color, strength, lit, path)
        paint.shader = null
        paint.style = if (finish == "Outline" && !lit) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = 4f
        paint.color = if (lit) color else if (finish == "Matte") Color.parseColor("#3A4750") else Color.WHITE
        paint.alpha = ((if (finish == "Matte") 230 else 190) * strength).toInt()
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }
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
            if (value) before = saved.all.mapValues { it.value as Float }
            release()
        }
    private var before = mapOf<String, Float>()
    private val glow = HashMap<String, Float>()

    fun cancelEdit() {
        val edit = saved.edit().clear()
        before.forEach { (k, v) -> edit.putFloat(k, v) }
        edit.apply()
        onSizeChanged(width, height, width, height)
        invalidate()
    }

    /** Moves a button's glow towards pressed or released and keeps drawing until it settles. */
    private fun level(id: String, down: Boolean): Float {
        val target = if (down) 1f else 0f
        val now = glow[id] ?: 0f
        val next = if (!ANIMATE || abs(target - now) < 0.02f) target else now + (target - now) * if (down) 0.45f else 0.16f
        glow[id] = next
        if (next != target) postInvalidateOnAnimation()
        return next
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
            return Btn(if (psp) faces[label] ?: label else label, key, box, id)
        }
        padX = if (mirror) w - (left + 2.4f * u) else left + 2.4f * u
        padY = top + 4.2f * u
        padX += saved.getFloat(place("dpad.x"), 0f) * w
        padY += saved.getFloat(place("dpad.y"), 0f) * h
        homeX = padX
        homeY = padY
        if (psp) {
            val cx = left + 1.5f * u
            d2x = (if (mirror) w - cx else cx) + saved.getFloat(place("dpad2.x"), 0f) * w
            d2y = top + 7.5f * u + saved.getFloat(place("dpad2.y"), 0f) * h
        }
        buttons = listOfNotNull(
            at("L", KEYCODE_BUTTON_L1, 1.6f, 0.9f, 2.6f, 1.1f).takeIf { shoulders },
            at("R", KEYCODE_BUTTON_R1, 8.4f, 0.9f, 2.6f, 1.1f).takeIf { shoulders },
            // The DS has four face buttons in a diamond
            at(if (swap) "A" else "B", if (swap) KEYCODE_BUTTON_A else KEYCODE_BUTTON_B, if (diamond) 7.6f else 6.5f, if (diamond) 5.6f else 4.9f, if (diamond) 1.6f else 1.8f, if (diamond) 1.6f else 1.8f),
            at(if (swap) "B" else "A", if (swap) KEYCODE_BUTTON_B else KEYCODE_BUTTON_A, if (diamond) 9.0f else 8.7f, if (diamond) 4.3f else 3.7f, if (diamond) 1.6f else 1.8f, if (diamond) 1.6f else 1.8f),
            at("X", KEYCODE_BUTTON_X, 7.6f, 3.0f, 1.6f, 1.6f).takeIf { diamond },
            at("Y", KEYCODE_BUTTON_Y, 6.2f, 4.3f, 1.6f, 1.6f).takeIf { diamond },
            at("TA", -KEYCODE_BUTTON_A, 8.8f, 5.9f, 1.2f, 1.2f).takeIf { turbo && !ds },
            at("TB", -KEYCODE_BUTTON_B, 6.4f, 3.0f, 1.2f, 1.2f).takeIf { turbo && !ds },
            at("C1", COMBO, 5.0f, 1.0f, 1.5f, 1.0f).takeIf { combos[0] != "Off" },
            at("C2", COMBO + 1, 5.0f, 2.3f, 1.5f, 1.0f).takeIf { combos[1] != "Off" },
            at("SELECT", KEYCODE_BUTTON_SELECT, if (psp) 4.4f else 3.7f, 7.7f, 2.1f, 0.9f),
            at("START", KEYCODE_BUTTON_START, if (psp) 6.6f else 6.3f, 7.7f, 2.1f, 0.9f),
        )
    }

    override fun onDraw(canvas: Canvas) {
        val strengthValue = alphaValue / 255f
        // The D-pad is one merged cross, so no layers overlap
        val arm = 0.66f * u * scale
        val len = 2f * u * scale
        val corner = arm * 0.55f
        val cross = Path().apply { addRoundRect(padX - len, padY - arm, padX + len, padY + arm, corner, corner, Path.Direction.CW) }
        cross.op(Path().apply { addRoundRect(padX - arm, padY - len, padX + arm, padY + len, corner, corner, Path.Direction.CW) },
            Path.Op.UNION)
        // The direction pad fades out when nobody has used it for 3 seconds. The other buttons never do.
        val now = SystemClock.uptimeMillis()
        val idle = autoHide && !stickMode && !editing && floatId < 0 && now - lastUse >= 3000 && pressed.none { it in dpadKeys }
        val step = if (lastFrame == 0L) 16L else (now - lastFrame).coerceIn(1L, 50L)
        lastFrame = now
        dpadShow = (dpadShow + if (idle) -step / 350f else step / 120f).coerceIn(0f, 1f)
        if (idle && dpadShow > 0f || !idle && dpadShow < 1f) postInvalidateOnAnimation() else lastFrame = 0L
        val reach = 3.2f * u * scale
        val layer = if (dpadShow > 0f) canvas.saveLayerAlpha(padX - reach, padY - reach, padX + reach, padY + reach, (255 * dpadShow).toInt()) else -1
        if (dpadShow > 0f) {
        if (disk) {
            val r = len
            surface(canvas, RectF(padX - r, padY - r, padX + r, padY + r), r, tint, strengthValue, false)
            val k = r * 0.45f
            val x = padX + stickX
            val y = padY + stickY
            surface(canvas, RectF(x - k, y - k, x + k, y + k), k, tint, strengthValue, false)
        } else surface(canvas, RectF(padX - len, padY - len, padX + len, padY + len), corner, tint, strengthValue, false, cross)
        val arrows = listOf(Triple(KEYCODE_DPAD_UP, 0f, -1f), Triple(KEYCODE_DPAD_DOWN, 0f, 1f),
            Triple(KEYCODE_DPAD_LEFT, -1f, 0f), Triple(KEYCODE_DPAD_RIGHT, 1f, 0f))
        arrows.forEach { (key, dx, dy) ->
            val x = padX + dx * 1.35f * u * scale
            val y = padY + dy * 1.35f * u * scale
            drawGlow(canvas, paint, x, y, 1.1f * u * scale, activeColor, level("d$key", key in pressed) * strengthValue)
            // Arrows are drawn as shapes so no font can turn them into emoji
            val t = 0.26f * u * scale
            paint.color = Color.WHITE
            paint.alpha = alphaValue
            canvas.drawPath(Path().apply {
                moveTo(x + dx * t, y + dy * t)
                lineTo(x - dx * t - dy * t, y - dy * t + dx * t)
                lineTo(x - dx * t + dy * t, y - dy * t - dx * t)
                close()
            }, paint)
        }
        canvas.restoreToCount(layer)
        }
        if (psp) drawSmallPad(canvas, strengthValue)
        buttons.forEach {
            val amount = level(it.id, it.key in pressed)
            val box = RectF(it.box).apply { inset(-width() * 0.05f * amount, -height() * 0.05f * amount) }
            drawGlow(canvas, paint, box.centerX(), box.centerY(), box.width() * 0.85f, activeColor, amount * strengthValue)
            surface(canvas, box, box.height() / 2, if (amount > 0.5f) activeColor else tint, strengthValue, amount > 0.5f)
            if (labels) text(canvas, it.label, box.centerX(), box.centerY(), false)
        }
        if (editing) text(canvas, "Drag to arrange", width / 2f, u * 0.4f, false)
    }

    private fun drawSmallPad(canvas: Canvas, strengthValue: Float) {
        val arm = 0.5f * u * scale
        val len = 1.5f * u * scale
        val corner = arm * 0.55f
        val cross = Path().apply { addRoundRect(d2x - len, d2y - arm, d2x + len, d2y + arm, corner, corner, Path.Direction.CW) }
        cross.op(Path().apply { addRoundRect(d2x - arm, d2y - len, d2x + arm, d2y + len, corner, corner, Path.Direction.CW) }, Path.Op.UNION)
        surface(canvas, RectF(d2x - len, d2y - len, d2x + len, d2y + len), corner, tint, strengthValue, false, cross)
        listOf(Triple(KEYCODE_DPAD_UP, 0f, -1f), Triple(KEYCODE_DPAD_DOWN, 0f, 1f),
            Triple(KEYCODE_DPAD_LEFT, -1f, 0f), Triple(KEYCODE_DPAD_RIGHT, 1f, 0f)).forEach { (key, dx, dy) ->
            val x = d2x + dx * 1.0f * u * scale
            val y = d2y + dy * 1.0f * u * scale
            drawGlow(canvas, paint, x, y, 0.8f * u * scale, activeColor, level("e$key", key in pressed) * strengthValue)
            val t = 0.2f * u * scale
            paint.color = Color.WHITE
            paint.alpha = alphaValue
            canvas.drawPath(Path().apply {
                moveTo(x + dx * t, y + dy * t)
                lineTo(x - dx * t - dy * t, y - dy * t + dx * t)
                lineTo(x - dx * t + dy * t, y - dy * t - dx * t)
                close()
            }, paint)
        }
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, active: Boolean) {
        paint.color = if (active) activeColor else Color.WHITE
        paint.alpha = alphaValue
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = if (value.length > 2) u * 0.36f else if (value.length > 1) u * 0.45f else u * 0.65f
        canvas.drawText(value, x, y - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private fun keysAt(x: Float, y: Float): List<Int> {
        if (psp) {
            val ex = x - d2x
            val ey = y - d2y
            if (hypot(ex, ey) < 1.9f * u * scale) {
                val keys = mutableListOf<Int>()
                if (hypot(ex, ey) < 0.35f * u) return keys
                if (abs(ex) > abs(ey) * 0.4f) keys.add(if (ex > 0) KEYCODE_DPAD_RIGHT else KEYCODE_DPAD_LEFT)
                if (abs(ey) > abs(ex) * 0.4f) keys.add(if (ey > 0) KEYCODE_DPAD_DOWN else KEYCODE_DPAD_UP)
                if (!diagonals && keys.size > 1) keys.removeAt(if (abs(ex) > abs(ey)) 1 else 0)
                return keys
            }
        }
        val dx = x - padX
        val dy = y - padY
        if (hypot(dx, dy) < 2.5f * u * scale) {
            val keys = mutableListOf<Int>()
            if (stickMode) return keys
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
        if (joystick) floatTouch(event)
        val action = event.actionMasked
        val now = mutableSetOf<Int>()
        stickX = 0f
        stickY = 0f
        if (disk && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
            for (i in 0 until event.pointerCount) {
                val dx = event.getX(i) - padX
                val dy = event.getY(i) - padY
                val distance = hypot(dx, dy)
                if (distance < 2.5f * u * scale && !(action == MotionEvent.ACTION_POINTER_UP && i == event.actionIndex)) {
                    val limit = min(1f, 1.1f * u * scale / maxOf(distance, 1f))
                    stickX = dx * limit
                    stickY = dy * limit
                }
            }
        }
        if (stickMode) reportStick()
        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
            for (i in 0 until event.pointerCount) {
                if (action == MotionEvent.ACTION_POINTER_UP && i == event.actionIndex) continue
                now.addAll(keysAt(event.getX(i), event.getY(i)))
            }
        }
        update(now)
        if (ds) forward(event)
        return true
    }

    private fun onControl(x: Float, y: Float): Boolean {
        if (hypot(x - padX, y - padY) < 2.5f * u * scale) return true
        if (joystick && inZone(x)) return true
        return onButton(x, y)
    }

    /** One finger that started away from every control acts as the stylus. */
    private fun forward(event: MotionEvent) {
        val sink = touchThrough ?: return
        val action = event.actionMasked
        val starting = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN
        if (starting && screenId < 0 && !onControl(event.getX(event.actionIndex), event.getY(event.actionIndex))) {
            screenId = event.getPointerId(event.actionIndex)
        }
        if (screenId < 0) return
        val index = event.findPointerIndex(screenId)
        val lifted = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
            (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.actionIndex) == screenId)
        if (index >= 0) {
            val kind = when {
                lifted -> MotionEvent.ACTION_UP
                starting && event.getPointerId(event.actionIndex) == screenId -> MotionEvent.ACTION_DOWN
                else -> MotionEvent.ACTION_MOVE
            }
            val copy = MotionEvent.obtain(event.downTime, event.eventTime, kind, event.getX(index), event.getY(index), 0)
            sink(copy)
            copy.recycle()
        }
        if (lifted) screenId = -1
    }

    private fun drag(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> dragId = buttons.firstOrNull { it.box.contains(e.x, e.y) }?.id
                ?: "dpad".takeIf { hypot(e.x - padX, e.y - padY) < 2.3f * u * scale }
                ?: "dpad2".takeIf { psp && hypot(e.x - d2x, e.y - d2y) < 1.9f * u * scale }
            MotionEvent.ACTION_MOVE -> dragId?.let { id ->
                val dx = e.x - lastX
                val dy = e.y - lastY
                val button = buttons.firstOrNull { it.id == id }
                // Keep every control's centre on screen
                val cx = button?.box?.centerX() ?: if (id == "dpad2") d2x else padX
                val cy = button?.box?.centerY() ?: if (id == "dpad2") d2y else padY
                val mx = (cx + dx).coerceIn(0f, width.toFloat()) - cx
                val my = (cy + dy).coerceIn(0f, height.toFloat()) - cy
                if (button != null) button.box.offset(mx, my) else if (id == "dpad2") { d2x += mx; d2y += my } else { padX += mx; padY += my; homeX = padX; homeY = padY }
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

    private fun reportStick() {
        val range = 1.1f * u * scale
        val x = if (range > 0f) (stickX / range).coerceIn(-1f, 1f) else 0f
        val y = if (range > 0f) (stickY / range).coerceIn(-1f, 1f) else 0f
        if (x != lastAx || y != lastAy) { lastAx = x; lastAy = y; analog?.invoke(x, y) }
    }

    private fun switchStick() {
        stickMode = !stickMode
        stickX = 0f
        stickY = 0f
        reportStick()
        onSizeChanged(width, height, width, height)
    }

    fun release() {
        stickX = 0f
        stickY = 0f
        if (stickMode) reportStick()
        update(emptySet())
    }

    private fun update(now: Set<Int>) {
        if (now.any { it in dpadKeys } || pressed.any { it in dpadKeys }) touchedDpad()
        if (MODE in now && MODE !in pressed) switchStick()
        // Compare real keys so a combo and a single button can be held together
        val real = now.filter { it in 1 until COMBO }.plus(now.filter { it in COMBO until MODE }).flatMap { expand(it) }.toSet()
        (sent - real).forEach { send(ACTION_UP, it) }
        (real - sent).forEach { send(ACTION_DOWN, it) }
        sent = real
        (pressed - now).filter { it < 0 }.forEach { send(ACTION_UP, -it) }
        val added = now - pressed
        if (added.isNotEmpty() && haptics) performHapticFeedback(strength)
        pressed = now
        if (added.any { it < 0 }) {
            removeCallbacks(repeat)
            turboDown = false
            post(repeat)
        }
        invalidate()
    }

    private companion object {
        const val COMBO = 1000
        const val MODE = 2000
    }
}
