package com.zay.emulator

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.*

/** A square picture the user can drag, pinch, rotate, recolour and label. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ArtCanvas(context: Context) : View(context) {
    var source: Bitmap? = null
        set(value) { field = value; reset() }
    var zoom = 1f
    var panX = 0f
    var panY = 0f
    var turn = 0
    var brightness = 0f
        set(value) { field = value; invalidate() }
    var colour = 1f
        set(value) { field = value; invalidate() }
    var fill = true
    var title = ""
        set(value) { field = value; invalidate() }

    private var lastX = 0f
    private var lastY = 0f
    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom * d.scaleFactor).coerceIn(0.5f, 8f)
            invalidate()
            return true
        }
    })

    fun reset() {
        zoom = 1f; panX = 0f; panY = 0f; turn = 0
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        val side = minOf(MeasureSpec.getSize(w), (resources.displayMetrics.heightPixels * 0.5f).toInt())
        setMeasuredDimension(side, side)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        pinch.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_MOVE && e.pointerCount == 1 && !pinch.isInProgress) {
            // Pan is stored as a share of the picture, so it exports at any size
            panX += (e.x - lastX) / width
            panY += (e.y - lastY) / height
            invalidate()
        }
        // After a finger lifts, wait for the next move so the picture does not jump
        val index = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP && e.actionIndex == 0) 1 else 0
        lastX = e.getX(index)
        lastY = e.getY(index)
        return true
    }

    private fun paintArt(canvas: Canvas, side: Float) {
        canvas.drawColor(CARD)
        val image = source ?: return
        val fit = if (fill) maxOf(side / image.width, side / image.height) else minOf(side / image.width, side / image.height)
        val matrix = Matrix()
        matrix.postTranslate(-image.width / 2f, -image.height / 2f)
        matrix.postRotate(turn * 90f)
        matrix.postScale(fit * zoom, fit * zoom)
        matrix.postTranslate(side * (0.5f + panX), side * (0.5f + panY))
        val colours = ColorMatrix().apply { setSaturation(colour) }
        val light = brightness * 255
        colours.postConcat(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, light, 0f, 1f, 0f, 0f, light,
            0f, 0f, 1f, 0f, light, 0f, 0f, 0f, 1f, 0f)))
        canvas.drawBitmap(image, matrix, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(colours) })
        if (title.isNotEmpty()) {
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = side * 0.11f
                typeface = Typeface.DEFAULT_BOLD
                setShadowLayer(side * 0.02f, 0f, 0f, Color.BLACK)
            }
            val wide = text.measureText(title)
            if (wide > side * 0.92f) text.textSize *= side * 0.92f / wide
            canvas.drawText(title, side / 2, side * 0.9f, text)
        }
    }

    override fun onDraw(canvas: Canvas) = paintArt(canvas, width.toFloat())

    fun export(side: Int = 512): Bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
        paintArt(Canvas(it), side.toFloat())
    }
}

class ArtEditor(
    private val activity: Activity,
    private val heading: String,
    /** Pictures the user can start from. */
    private val sources: List<Pair<String, () -> Bitmap?>>,
    private val choosePhoto: () -> Unit,
    private val save: (Bitmap) -> Unit,
    private val remove: () -> Unit,
) {
    private val canvas = ArtCanvas(activity)
    private val dialog = Dialog(activity, android.R.style.Theme_Material_NoActionBar)

    fun show() = with(activity) {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        fun add(view: View, width: Int = -1) =
            page.addView(view, LinearLayout.LayoutParams(width, -2).apply { bottomMargin = dp(10) })
        fun button(text: String, run: () -> Unit) = label(text, 13f, LIGHT).apply {
            background = pill(CARD)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            tap { run() }
        }
        fun row(vararg buttons: View) = FlowRow(this).apply { buttons.forEach { addView(it) } }
        fun slider(name: String, change: (Int) -> Unit) {
            add(label(name, 12f, MUTED))
            add(SeekBar(this).apply {
                max = 100
                progress = 50
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { if (user) change(p) }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            })
        }
        add(label(heading, 20f, LIGHT))
        add(label("Drag to move, pinch to zoom.", 12f, MUTED))
        add(canvas, -2)
        add(row(*(sources.map { (name, load) -> button(name) { load()?.let { canvas.source = it } } } +
            button("Photo") { choosePhoto() }).toTypedArray()))
        add(row(button("Rotate") { canvas.turn = (canvas.turn + 1) % 4; canvas.invalidate() },
            button("Fill or fit") { canvas.fill = !canvas.fill; canvas.reset() },
            button("Reset position") { canvas.reset() }))
        slider("Brightness") { canvas.brightness = (it - 50) / 100f }
        slider("Colour") { canvas.colour = it / 50f }
        add(EditText(this).apply {
            hint = "Text on the picture (optional)"
            isSingleLine = true
            setTextColor(LIGHT)
            setHintTextColor(MUTED)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { canvas.title = s.toString() }
            })
        })
        add(row(button("Save") {
            if (canvas.source == null) Toast.makeText(this, "Choose a picture first", Toast.LENGTH_SHORT).show()
            else { save(canvas.export()); dialog.dismiss() }
        }, button("Use default") { remove(); dialog.dismiss() }, button("Cancel") { dialog.dismiss() }))
        canvas.source = sources.firstNotNullOfOrNull { it.second() }
        dialog.setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(page) })
        dialog.show()
    }

    fun photo(image: Bitmap) {
        canvas.source = image
    }
}
