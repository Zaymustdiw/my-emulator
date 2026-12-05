package com.zay.emulator

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.*

fun themedSwitch(context: android.content.Context, checked: Boolean, change: (Boolean) -> Unit) = Switch(context).apply {
    isChecked = checked
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(states, intArrayOf(ACCENT, MUTED))
    trackTintList = ColorStateList(states, intArrayOf(ACCENT, MUTED))
    setOnCheckedChangeListener { _, value -> change(value) }
}

/** A row of pill choices that scrolls sideways when it does not fit. */
fun android.content.Context.choiceRow(choices: List<String>, selected: String, pick: (String) -> Unit): View {
    val row = LinearLayout(this)
    val scroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(row)
    }
    val chips = mutableListOf<TextView>()
    fun paint(value: String) = chips.forEach {
        val on = it.text == value
        it.setTextColor(if (on) BG else LIGHT)
        it.background = if (on) rounded(ACCENT) else pill(CARD)
    }
    choices.forEach { choice ->
        val chip = label(choice, 13f).apply {
            gravity = Gravity.CENTER
            minWidth = dp(52)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        chip.tap { paint(choice); pick(choice) }
        chips.add(chip)
        row.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
    }
    paint(selected)
    return scroll
}

/** The settings list used by both the main menu and the in-game menu. */
@SuppressLint("ViewConstructor")
class SettingsView(
    context: android.content.Context,
    private val changed: (String) -> Unit,
) : LinearLayout(context) {
    private val body = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        val names = listOf("All") + SECTIONS.map { it.first }
        addView(context.choiceRow(names, current) { current = it; fill() },
            LayoutParams(-1, -2).apply { bottomMargin = context.dp(12) })
        addView(body)
        fill()
    }

    private fun dp(v: Int) = context.dp(v)

    private var generation = 0

    private fun fill() {
        body.removeAllViews()
        val mine = ++generation
        val wanted = SECTIONS.filter { current == "All" || it.first == current }
        // One section per frame keeps the screen responsive while it fills
        fun next(index: Int) {
            if (mine != generation) return
            if (index < wanted.size) {
                section(wanted[index].first, wanted[index].second)
                body.postOnAnimation { next(index + 1) }
            } else reset()
        }
        next(0)
    }

    private fun section(name: String, options: List<Opt>) {
        body.addView(context.label(name.uppercase(), 11f, ACCENT).apply {
            letterSpacing = 0.14f
            setPadding(dp(6), dp(8), 0, dp(8))
        })
        val group = LinearLayout(context).apply { orientation = VERTICAL; background = context.pill(CARD, 20) }
        options.forEachIndexed { i, opt ->
            if (i > 0) group.addView(View(context).apply { setBackgroundColor(LINE) },
                LayoutParams(-1, 1).apply { marginStart = dp(16); marginEnd = dp(16) })
            group.addView(row(opt))
        }
        body.addView(group, LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }

    private fun reset() {
        body.addView(context.label("Reset all settings", 14f, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            tap {
                AlertDialog.Builder(context).setTitle("Reset all settings?")
                    .setPositiveButton("Reset") { _, _ -> context.prefs().edit().clear().apply(); fill(); changed("reset") }
                    .setNegativeButton("Cancel", null).show()
            }
        })
    }

    private fun row(opt: Opt): View {
        val box = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(context.label(opt.title, 15f, LIGHT))
            if (opt.note.isNotEmpty()) addView(context.label(opt.note, 12f, MUTED))
        }, LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
        box.addView(head)

        fun save(value: String) {
            context.prefs().edit().putString(opt.key, value).apply()
            changed(opt.key)
        }
        val value = context.setting(opt.key)
        if (opt.choices.size == 2 && "On" in opt.choices) {
            head.addView(themedSwitch(context, value == "On") { save(if (it) "On" else "Off") })
        } else if (opt.slider) {
            val shown = context.label(value, 13f, ACCENT)
            head.addView(shown)
            box.addView(SeekBar(context).apply {
                max = opt.choices.size - 1
                progress = opt.choices.indexOf(value)
                progressTintList = ColorStateList.valueOf(ACCENT)
                thumbTintList = ColorStateList.valueOf(ACCENT)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) { shown.text = opt.choices[p] }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) = save(opt.choices[s.progress])
                })
            }, LayoutParams(-1, -2).apply { topMargin = dp(10) })
        } else {
            box.addView(context.choiceRow(opt.choices, value) { save(it) },
                LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        return box
    }

    companion object {
        private var current = "Display"
    }
}
