package com.zay.emulator

import android.animation.ValueAnimator
import android.graphics.*
import android.graphics.drawable.Drawable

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
            Color.argb((alpha * 0.75f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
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
        set(value) { field = value; invalidateSelf() }
    private val paint = Paint()
    override fun draw(canvas: Canvas) {
        canvas.drawColor(base)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0 || h <= 0) return
        listOf(Triple(w * (0.9f - 0.35f * drift), h * (0.12f + 0.12f * drift), glow), Triple(w * 0.4f * drift, h * (0.82f - 0.1f * drift), Color.parseColor("#7A5CE0"))).forEach { (x, y, c) ->
            paint.shader = RadialGradient(x, y, w * 0.85f, Color.argb(60, Color.red(c), Color.green(c), Color.blue(c)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
        }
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
