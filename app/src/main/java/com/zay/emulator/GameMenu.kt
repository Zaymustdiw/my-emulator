package com.zay.emulator

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Full-screen glass panel shown over the paused game. */
@SuppressLint("ViewConstructor")
class GameMenu(private val activity: GameActivity) : FrameLayout(activity) {
    private val body = column()
    private val heading = activity.label("", 20f, LIGHT)
    private val back = activity.label("Back", 14f, ACCENT)
    private var onMain = true

    init {
        visibility = View.GONE
        isClickable = true
        setBackgroundColor(Color.argb(225, Color.red(BG), Color.green(BG), Color.blue(BG)))
        val panel = column().apply { setPadding(dp(20), dp(24), dp(20), dp(20)) }
        val top = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(heading.apply { maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(back.apply {
            background = activity.pill(CARD)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            tap { goBack() }
        })
        panel.addView(top, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        panel.addView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(body)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(panel, LayoutParams(dp(520).coerceAtMost(resources.displayMetrics.widthPixels), -1, Gravity.CENTER_HORIZONTAL))
    }

    private fun dp(v: Int) = context.dp(v)
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun open() {
        visibility = View.VISIBLE
        main()
        enter()
    }

    fun close() {
        visibility = View.GONE
        activity.play()
    }

    fun goBack() = if (onMain) close() else main()

    private fun page(title: String, isMain: Boolean = false) {
        onMain = isMain
        heading.text = title
        back.text = if (isMain) "Resume" else "Back"
        body.removeAllViews()
    }

    private fun tile(title: String, detail: String, onClick: () -> Unit) = column().apply {
        gravity = Gravity.CENTER
        background = context.pill(CARD, 18)
        minimumHeight = dp(84)
        setPadding(dp(8), dp(12), dp(8), dp(12))
        addView(context.label(title, 14f, LIGHT).apply { gravity = Gravity.CENTER })
        if (detail.isNotEmpty()) addView(context.label(detail, 11f, ACCENT).apply { gravity = Gravity.CENTER })
        tap(18, onClick)
    }

    private fun section(title: String, tiles: List<View>) {
        body.addView(context.label(title.uppercase(), 11f, MUTED).apply {
            letterSpacing = 0.14f
            setPadding(dp(4), dp(6), 0, dp(8))
        })
        tiles.chunked(3).forEach { row ->
            val line = LinearLayout(context)
            for (i in 0 until 3) {
                line.addView(row.getOrNull(i) ?: View(context),
                    LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
            }
            body.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun main() {
        page(activity.gameTitle, true)
        val cheats = activity.cheats.load()
        section("Progress", listOf(
            tile("Save state", "6 slots") { slots(true) },
            tile("Load state", "") { slots(false) },
            tile("Cheats", "${cheats.count { it.enabled }} on") { cheatList() },
        ))
        section("Tools", listOf(
            tile("Speed", "${activity.speed}x") { speed() },
            tile("Screenshot", "Save picture") { activity.screenshot() },
            tile("Sound", if (activity.soundOn) "On" else "Off") { activity.toggleSound(); main() },
            tile("Screen filter", context.setting("filter")) { cycleFilter() },
            tile("Edit layout", "Move buttons") { close(); activity.editLayout() },
            tile("Reset layout", "Default") { activity.resetLayout(); close() },
        ))
        section("Game", listOf(
            tile("Resume", "") { close() },
            tile("Restart", "") { ask("Restart the game?", "Unsaved progress is lost.", "Restart") { activity.restart(); close() } },
            tile("Exit", "To library") {
                if (context.on("confirmExit")) ask("Exit game?", "", "Exit") { activity.finish() } else activity.finish()
            },
        ))
    }

    private fun ask(title: String, message: String, yes: String, action: () -> Unit) {
        AlertDialog.Builder(context).setTitle(title).setMessage(message.ifEmpty { null })
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun speed() {
        page("Speed")
        section("Game speed", listOf(1, 2, 3, 4, 6, 8).map { value ->
            tile("${value}x", if (value == activity.speed) "Selected" else "") { activity.applySpeed(value); close() }
        })
    }

    private fun cycleFilter() {
        val choices = listOf("Default", "Sharp", "LCD", "CRT")
        val next = choices[(choices.indexOf(context.setting("filter")) + 1) % choices.size]
        context.prefs().edit().putString("filter", next).apply()
        activity.applyFilter()
        main()
    }

    private fun slots(saving: Boolean) {
        page(if (saving) "Save state" else "Load state")
        val entries = (1..6).map { "Slot $it" to activity.slot(it) }.toMutableList()
        if (!saving) {
            entries.add("Quick save" to activity.file("quick"))
            entries.add("Auto save" to activity.file("auto"))
        }
        entries.forEach { (title, file) -> body.addView(slotRow(title, file, saving),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }) }
    }

    private fun slotRow(title: String, file: File, saving: Boolean) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = context.pill(CARD, 18)
        setPadding(dp(12), dp(12), dp(16), dp(12))
        val picture = File(file.path + ".png")
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.BLACK)
            if (file.exists() && picture.exists()) setImageBitmap(BitmapFactory.decodeFile(picture.path))
        }, LinearLayout.LayoutParams(dp(84), dp(56)))
        addView(column().apply {
            addView(context.label(title, 15f, LIGHT))
            val when_ = if (file.exists()) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(file.lastModified())) else "Empty"
            addView(context.label(when_, 12f, MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
        tap(18) {
            when {
                saving && file.exists() -> ask("Overwrite $title?", "", "Overwrite") { activity.saveState(file); close() }
                saving -> { activity.saveState(file); close() }
                file.exists() -> { activity.loadState(file); close() }
                else -> Toast.makeText(context, "That slot is empty", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun wide(title: String, onClick: () -> Unit) = context.label(title, 14f, LIGHT).apply {
        gravity = Gravity.CENTER
        background = context.pill(CARD)
        setPadding(0, dp(14), 0, dp(14))
        tap(onClick = onClick)
        body.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    private fun cheatList() {
        page("Cheats")
        val list = activity.cheats.load()
        fun store() {
            activity.cheats.save(list)
            activity.applyCheats()
        }
        if (list.isEmpty()) body.addView(context.label("No cheats yet. Add GameShark or CodeBreaker codes below.", 14f, MUTED))
        list.forEach { cheat ->
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = context.pill(CARD, 18)
                setPadding(dp(16), dp(12), dp(12), dp(12))
            }
            row.addView(column().apply {
                addView(context.label(cheat.title, 15f, LIGHT))
                addView(context.label(cheat.code.replace("+", "  "), 11f, MUTED).apply { maxLines = 1 })
                setOnClickListener { editCheat(list, cheat) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Switch(context).apply {
                isChecked = cheat.enabled
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                thumbTintList = ColorStateList(states, intArrayOf(ACCENT, MUTED))
                trackTintList = ColorStateList(states, intArrayOf(ACCENT, MUTED))
                setOnCheckedChangeListener { _, checked -> cheat.enabled = checked; store() }
            })
            body.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        wide("Add cheat") { editCheat(list, null) }
        if (list.isNotEmpty()) {
            wide("Turn all off") { list.forEach { it.enabled = false }; store(); cheatList() }
            body.addView(context.label("Tap a cheat's name to edit or delete it. Some effects stay until you restart the game.",
                12f, MUTED).apply { setPadding(dp(4), dp(12), 0, 0) })
        }
    }

    private fun editCheat(list: MutableList<Cheat>, cheat: Cheat?) {
        val title = EditText(context).apply { hint = "Name"; setText(cheat?.title) }
        val code = EditText(context).apply {
            hint = "Code, one line per row"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            minLines = 3
            setText(cheat?.code?.replace("+", "\n"))
        }
        val form = column().apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(title)
            addView(code)
        }
        fun store() {
            activity.cheats.save(list)
            activity.applyCheats()
            cheatList()
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(if (cheat == null) "Add cheat" else "Edit cheat")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val value = CheatStore.normalise(code.text.toString())
                if (value.isEmpty()) return@setPositiveButton
                val named = title.text.toString().trim().ifEmpty { "Cheat ${list.size + 1}" }
                if (cheat == null) list.add(Cheat(named, value, true)) else { cheat.title = named; cheat.code = value }
                store()
            }
            .setNegativeButton("Cancel", null)
        if (cheat != null) dialog.setNeutralButton("Delete") { _, _ -> list.remove(cheat); store() }
        dialog.show()
    }
}
