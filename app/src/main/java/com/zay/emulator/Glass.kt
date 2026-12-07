package com.zay.emulator

import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import kotlin.math.sin

/** Paints one clean glass shape: a tinted body, a soft top light and a thin rim. No stacked inner shapes. */
fun drawGlass(canvas: Canvas, paint: Paint, box: RectF, radius: Float, tint: Int, strength: Float, lit: Boolean,
              shape: Path = Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) }) {
    fun a(alpha: Int, color: Int = Color.WHITE) =
        Color.argb((alpha * strength).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    paint.style = Paint.Style.FILL
    paint.alpha = 255
    paint.shader = LinearGradient(box.left, box.top, box.left, box.bottom,
        a(if (lit) 190 else 46, tint), a(if (lit) 110 else 20, tint), Shader.TileMode.CLAMP)
    canvas.drawPath(shape, paint)
    // The light fades out smoothly inside the same shape
    paint.shader = LinearGradient(0f, box.top, 0f, box.top + box.height() * 0.55f, a(34), a(0), Shader.TileMode.CLAMP)
    canvas.drawPath(shape, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2.5f
    paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom,
        intArrayOf(a(120), a(28), a(70)), null, Shader.TileMode.CLAMP)
    canvas.drawPath(shape, paint)
    paint.shader = null
    paint.style = Paint.Style.FILL
}

/** Soft blurred-looking light around a point. */
fun drawGlow(canvas: Canvas, paint: Paint, x: Float, y: Float, radius: Float, color: Int, amount: Float) {
    if (amount <= 0.01f || radius <= 0f) return
    paint.alpha = 255
    paint.shader = RadialGradient(x, y, radius,
        Color.argb((150 * amount).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color)),
        Color.TRANSPARENT, Shader.TileMode.CLAMP)
    canvas.drawCircle(x, y, radius, paint)
    paint.shader = null
}

class GlassDrawable(private val radius: Float, private val tint: Int = Color.WHITE) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private var shaders = listOf<Shader>()

    // Shapes and gradients are built only when the size changes, not on every frame
    override fun onBoundsChange(b: Rect) {
        box.set(b)
        box.inset(2f, 2f)
        val r = minOf(radius, box.height() / 2)
        path.reset()
        path.addRoundRect(box, r, r, Path.Direction.CW)
        fun a(alpha: Int, color: Int = Color.WHITE) =
            Color.argb((alpha * GLASS).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
        shaders = listOf(
            LinearGradient(0f, box.top, 0f, box.bottom, a(46, tint), a(20, tint), Shader.TileMode.CLAMP),
            LinearGradient(0f, box.top, 0f, box.top + box.height() * 0.55f, a(34), a(0), Shader.TileMode.CLAMP),
            LinearGradient(box.left, box.top, box.right, box.bottom, intArrayOf(a(120), a(28), a(70)), null,
                Shader.TileMode.CLAMP),
        )
    }

    override fun draw(canvas: Canvas) {
        if (shaders.isEmpty()) return
        paint.strokeWidth = 2.5f
        shaders.forEachIndexed { i, shader ->
            paint.style = if (i == 2) Paint.Style.STROKE else Paint.Style.FILL
            paint.shader = shader
            canvas.drawPath(path, paint)
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Dark backdrop with two soft colour glows, so the glass has something to show. */
class AuroraDrawable(private val base: Int, private val glow: Int) : Drawable() {
    var drift = 0f
        set(value) { field = value; moving = true; invalidateSelf() }
    private var moving = false
    private val paint = Paint()
    private val scaled = Paint(Paint.FILTER_BITMAP_FLAG)
    private var cache: Bitmap? = null

    private fun paintBackdrop(canvas: Canvas, w: Float, h: Float) {
        canvas.drawColor(base)
        fun tint(c: Int, alpha: Int) = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        fun pool(x: Float, y: Float, radius: Float, c: Int, alpha: Int) {
            paint.shader = RadialGradient(x, y, radius, tint(c, alpha), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
        }
        when (BACKDROP) {
            "Aurora" -> {
                pool(w * (0.9f - 0.35f * drift), h * (0.12f + 0.12f * drift), w * 0.85f, glow, 60)
                pool(w * 0.4f * drift, h * (0.82f - 0.1f * drift), w * 0.85f, SECOND, 60)
            }
            "Gradient" -> {
                paint.shader = LinearGradient(0f, 0f, w * (0.3f + 0.7f * drift), h,
                    intArrayOf(tint(glow, 55), Color.TRANSPARENT, tint(SECOND, 80)), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, paint)
            }
            "Orbs" -> for (i in 0 until 6) {
                val x = w * ((i * 0.37f + 0.1f) % 1f)
                val y = h * ((i * 0.23f + 0.08f) % 1f) + h * 0.06f * drift * (if (i % 2 == 0) 1 else -1)
                pool(x, y, w * (0.18f + 0.05f * (i % 3)), if (i % 2 == 0) glow else SECOND, 75)
            }
        }
        paint.shader = null
    }

    override fun onBoundsChange(b: Rect) { cache = null }

    override fun draw(canvas: Canvas) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return
        if (moving) return paintBackdrop(canvas, w.toFloat(), h.toFloat())
        // Still backdrops are soft, so a quarter-size copy looks the same and costs almost nothing to redraw
        val picture = cache ?: Bitmap.createBitmap(maxOf(1, w / 4), maxOf(1, h / 4), Bitmap.Config.ARGB_8888).also {
            val c = Canvas(it)
            c.scale(it.width / w.toFloat(), it.height / h.toFloat())
            paintBackdrop(c, w.toFloat(), h.toFloat())
            cache = it
        }
        canvas.drawBitmap(picture, null, bounds, scaled)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

fun AuroraDrawable.animateDrift(): ValueAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
    duration = 9000
    repeatCount = ValueAnimator.INFINITE
    repeatMode = ValueAnimator.REVERSE
    addUpdateListener { drift = it.animatedValue as Float }
    start()
}

/** A pool of light that follows the finger across a glass surface, then fades with a passing sheen. */
class TouchLight(private val corner: Float, private val color: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var x = 0f
    private var y = 0f
    private var amount = 0f
    private var sweep = 0f
    private var fade: ValueAnimator? = null

    fun moveTo(px: Float, py: Float) {
        x = px
        y = py
        invalidateSelf()
    }

    fun show(on: Boolean) {
        fade?.cancel()
        val from = amount
        fade = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (on) 160L else 520L
            addUpdateListener {
                val t = it.animatedValue as Float
                amount = from + ((if (on) 1f else 0f) - from) * t
                sweep = if (on) 0f else t
                invalidateSelf()
            }
            start()
        }
    }

    override fun draw(canvas: Canvas) {
        if (amount <= 0.01f) return
        val box = RectF(bounds)
        val r = minOf(corner, box.height() / 2)
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(box, r, r, Path.Direction.CW) })
        drawGlow(canvas, paint, x, y, maxOf(box.height() * 1.4f, box.width() * 0.4f), color, amount * 0.75f)
        if (sweep > 0f) {
            val at = box.width() * (sweep * 1.6f - 0.3f)
            val band = box.width() * 0.22f
            paint.shader = LinearGradient(at - band, 0f, at + band, box.height() * 0.5f,
                intArrayOf(Color.TRANSPARENT, Color.argb((55 * amount).toInt(), 255, 255, 255), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP)
            canvas.drawRect(box, paint)
            paint.shader = null
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Light that stays under the finger for as long as it is down, including while a list is scrolling. */
class HoverLight(private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trail = ArrayDeque<PointF>()
    private var x = 0f
    private var y = 0f
    private var amount = 0f
    private var held = false
    private var last = 0L

    fun touch(action: Int, px: Float, py: Float) {
        when (action) {
            MotionEvent.ACTION_DOWN -> { held = true; trail.clear(); x = px; y = py; last = 0L }
            MotionEvent.ACTION_MOVE -> { x = px; y = py }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = false
        }
        invalidateSelf()
    }

    fun clear() {
        held = false
        amount = 0f
        trail.clear()
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        if (!ANIMATE || GLOW == "Off" || (!held && amount <= 0f)) return
        val now = SystemClock.uptimeMillis()
        val step = if (last == 0L) 16L else (now - last).coerceIn(1L, 50L)
        last = now
        amount = (amount + if (held) step / 120f else -step / 380f).coerceIn(0f, 1f)
        if (amount <= 0f) { trail.clear(); return }
        trail.addLast(PointF(x, y))
        while (trail.size > if (GLOW_TRAIL) TRAIL_LENGTH else 1) trail.removeFirst()
        val color = when (GLOW) {
            "Rainbow" -> Color.HSVToColor(floatArrayOf((now / 12L % 360L).toFloat(), 0.6f, 1f))
            "White" -> Color.WHITE
            "Theme" -> SECOND
            else -> ACCENT
        }
        // A slow breathing pulse keeps the light alive while the finger rests
        val radius = 74f * density * GLOW_SIZE * (1f + if (GLOW_PULSE) 0.07f * sin(now / 260.0).toFloat() else 0f)
        trail.forEachIndexed { i, p ->
            val share = (i + 1f) / trail.size
            val head = i == trail.lastIndex
            drawGlow(canvas, paint, p.x, p.y, radius * (0.4f + 0.6f * share), color,
                amount * GLOW_ALPHA * if (head) 0.55f else 0.14f * share)
        }
        drawGlow(canvas, paint, x, y, radius * 0.35f, Color.WHITE, amount * GLOW_ALPHA * 0.25f)
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
