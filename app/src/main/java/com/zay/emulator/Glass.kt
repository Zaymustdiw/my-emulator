package com.zay.emulator

import android.graphics.*
import android.graphics.drawable.Drawable

/** Paints a frosted "liquid glass" shape: tinted body, top sheen and a light-catching rim. */
fun drawGlass(canvas: Canvas, paint: Paint, box: RectF, radius: Float, tint: Int, strength: Float, lit: Boolean) {
    fun a(alpha: Int, color: Int = Color.WHITE) =
        Color.argb((alpha * strength).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    paint.style = Paint.Style.FILL
    paint.alpha = 255
    paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom,
        a(if (lit) 215 else 62, tint), a(if (lit) 120 else 18, tint), Shader.TileMode.CLAMP)
    canvas.drawRoundRect(box, radius, radius, paint)
    // Sheen across the upper half
    val sheen = RectF(box.left + box.width() * 0.08f, box.top + box.height() * 0.05f,
        box.right - box.width() * 0.08f, box.top + box.height() * 0.48f)
    paint.shader = LinearGradient(0f, sheen.top, 0f, sheen.bottom, a(80), a(0), Shader.TileMode.CLAMP)
    canvas.drawRoundRect(sheen, radius * 0.8f, radius * 0.8f, paint)
    // Rim, bright at the top-left and bottom-right
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = (box.height() * 0.018f).coerceIn(2f, 5f)
    paint.shader = LinearGradient(box.left, box.top, box.right, box.bottom,
        intArrayOf(a(190), a(25), a(110)), null, Shader.TileMode.CLAMP)
    canvas.drawRoundRect(box, radius, radius, paint)
    paint.shader = null
    paint.style = Paint.Style.FILL
}

class GlassDrawable(private val radius: Float, private val tint: Int = Color.WHITE) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val box = RectF(bounds).apply { inset(2f, 2f) }
        drawGlass(canvas, paint, box, minOf(radius, box.height() / 2), tint, 0.75f, false)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Dark backdrop with two soft colour glows, so the glass has something to show. */
class AuroraDrawable(private val base: Int, private val glow: Int) : Drawable() {
    private val paint = Paint()
    override fun draw(canvas: Canvas) {
        canvas.drawColor(base)
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0 || h <= 0) return
        listOf(Triple(w * 0.9f, h * 0.12f, glow), Triple(0f, h * 0.82f, Color.parseColor("#5B6CFF"))).forEach { (x, y, c) ->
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
