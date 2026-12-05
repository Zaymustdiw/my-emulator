package com.zay.emulator

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.Gravity
import android.widget.*
import java.io.File

/** Search and change values inside a save file. A backup is written before the first change. */
class SaveEditor(private val activity: Activity, private val file: File, private val saved: () -> Unit) {
    private var mode = "Item count"
    private var size = "16-bit"
    private var results: List<Int>? = null
    private var item = ""
    private var current = ""
    private val body = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(activity.dp(20), activity.dp(8), activity.dp(20), activity.dp(8))
    }

    fun show() {
        draw()
        AlertDialog.Builder(activity).setTitle("Edit save")
            .setView(ScrollView(activity).apply { addView(body) })
            .setNegativeButton("Close", null)
            .show()
    }

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
    private fun load() = SaveData(file.readBytes())
    private val width get() = when (size) { "8-bit" -> 1; "32-bit" -> 4; else -> 2 }

    private fun add(view: android.view.View) =
        body.addView(view, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = activity.dp(8) })

    private fun text(value: String) = add(activity.label(value, 12f, MUTED))

    private fun number(hintText: String, value: String) = EditText(activity).apply {
        hint = hintText
        setText(value)
        inputType = InputType.TYPE_CLASS_NUMBER
        this@SaveEditor.add(this)
    }

    private fun button(value: String, action: () -> Unit) = add(activity.label(value, 14f, LIGHT).apply {
        gravity = Gravity.CENTER
        background = activity.pill(CARD, 14)
        setPadding(0, activity.dp(13), 0, activity.dp(13))
        tap(14, action)
    })

    private fun draw() {
        body.removeAllViews()
        text("Save inside the game first, then close it. A save state loaded later will undo your edit.")
        add(activity.choiceRow(listOf("Item count", "Any value"), mode) { mode = it; results = null; draw() })
        if (mode == "Item count") itemSearch() else valueSearch()
        if (File(file.path + ".bak").exists()) button("Undo: restore the backup") {
            File(file.path + ".bak").copyTo(file, overwrite = true)
            toast("Backup restored")
            saved()
        }
    }

    private fun itemSearch() {
        text("For Pokemon style bags. Rare Candy is usually item number 68. Counts are often scrambled, " +
            "so enter how many you have now and the editor works out the rest.")
        val id = number("Item number", item)
        val count = number("How many you have now", current)
        button("Find item") {
            item = id.text.toString()
            current = count.text.toString()
            val wanted = item.toIntOrNull()
            if (wanted == null || current.toIntOrNull() == null) return@button toast("Fill in both numbers")
            results = load().findItem(wanted)
            draw()
        }
        val found = results ?: return
        if (found.isEmpty()) return text("Not found. The item number may differ in this game, or it stores the bag another way.")
        text("${found.size} possible place(s). If there are several, change one and check in game; undo if wrong.")
        val data = load()
        val have = current.toIntOrNull() ?: return
        found.take(30).forEach { at ->
            val stored = data.u16(at)
            val key = stored xor have
            val kind = if (key == 0) "plain" else "scrambled, key %04X".format(key)
            button("Offset %05X  ($kind)".format(at)) {
                change(999) { value -> write(at, 2, (value.toInt() xor key).toLong()) { current = value.toString() } }
            }
        }
    }

    private fun valueSearch() {
        text("Search a number such as 1. If too many appear, change it in the game, save, come back and search the new number.")
        add(activity.choiceRow(listOf("8-bit", "16-bit", "32-bit"), size) { size = it; results = null; draw() })
        val input = number("Value to find", current)
        button(if (results == null) "Search" else "Search within ${results!!.size} results") {
            current = input.text.toString()
            val value = current.toLongOrNull() ?: return@button toast("Enter a number")
            results = load().search(value, width, results)
            draw()
        }
        val found = results ?: return
        button("Start over") { results = null; draw() }
        if (found.size > 40) return text("${found.size} results. Narrow it to 40 or fewer to edit.")
        if (found.isEmpty()) return text("No results.")
        val data = load()
        found.forEach { at ->
            button("Offset %05X  =  ${data.read(at, width)}".format(at)) {
                val most = if (width == 4) 999999999L else (1L shl (8 * width)) - 1
                change(most) { value -> write(at, width, value) {} }
            }
        }
    }

    private fun change(most: Long, apply: (Long) -> Unit) {
        val input = EditText(activity).apply {
            hint = "New value, up to $most"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(activity).setTitle("New value").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().toLongOrNull()
                if (value == null || value > most) toast("Enter a number up to $most") else apply(value)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun write(at: Int, width: Int, value: Long, after: () -> Unit) {
        runCatching {
            val backup = File(file.path + ".bak")
            // Keep the oldest copy so undo always returns to the untouched save
            if (!backup.exists()) file.copyTo(backup)
            val data = load()
            data.write(at, width, value)
            file.writeBytes(data.bytes)
        }.onSuccess {
            after()
            toast("Saved. Open the game and choose Continue")
            saved()
            draw()
        }.onFailure { toast("Not changed: ${it.message}") }
    }
}
