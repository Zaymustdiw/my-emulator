package com.zay.emulator

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.Gravity
import android.widget.*
import java.io.File

/** Search and change values inside a save file. A backup is written before the first change. */
class SaveEditor(private val activity: Activity, private val file: File, private val saved: () -> Unit) {
    private var mode = "Bag"
    private var size = "16-bit"
    private var results: List<Int>? = null
    private var item = ""
    private var current = ""
    private val game = File(file.parentFile, "roms/${file.name.removeSuffix(".srm").removeSuffix(".bak")}")
    private val keys = activity.getSharedPreferences("savekeys", Activity.MODE_PRIVATE)
    private var names: Map<Int, String> = emptyMap()
    private var filter = ""
    private var money: List<Pair<Int, Long>>? = null
    private var amount = 0L
    private val itemKey get() = keys.getInt(file.name, 0)
    private val body = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(activity.dp(20), activity.dp(8), activity.dp(20), activity.dp(8))
    }

    fun show() {
        draw()
        // Reading the game file takes a moment, so do it in the background
        if (game.isFile) Thread {
            val found = runCatching { ItemNames.read(game.readBytes()) }.getOrDefault(emptyMap())
            activity.runOnUiThread { names = found; draw() }
        }.start()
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
        add(activity.choiceRow(listOf("Bag", "Money", "Find item", "Any value"), mode) { mode = it; results = null; draw() })
        when (mode) {
            "Bag" -> bag()
            "Money" -> moneyPage()
            "Find item" -> itemSearch()
            else -> valueSearch()
        }
        if (File(file.path + ".bak").exists()) button("Undo: restore the backup") {
            File(file.path + ".bak").copyTo(file, overwrite = true)
            toast("Backup restored")
            saved()
        }
    }

    private fun label(item: Int) = names[item] ?: "Item $item"

    private fun bag() {
        if (names.isEmpty()) return text("Reading item names from the game. If this stays, this game's names " +
            "cannot be read; use Find item instead.")
        text(if (itemKey == 0) "Showing plain counts. If your bag is missing or wrong, use Find item once with an " +
            "item you know the count of; the editor then remembers how counts are scrambled."
        else "Using the scrambling learned from Find item.")
        val search = EditText(activity).apply { hint = "Filter by item name"; setText(filter) }
        add(search)
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        add(list)
        val slots = load().bag(itemKey, names.keys)
        fun fill() {
            list.removeAllViews()
            val shown = slots.filter { label(it.item).contains(filter, true) }
            if (shown.isEmpty()) list.addView(activity.label("Nothing found", 13f, MUTED))
            shown.take(150).forEach { slot ->
                list.addView(activity.label("${label(slot.item)}   x${slot.count}", 14f, LIGHT).apply {
                    background = activity.pill(CARD, 14)
                    setPadding(activity.dp(16), activity.dp(13), activity.dp(16), activity.dp(13))
                    tap(14) { change(999) { value -> write(slot.at, 2, (value.toInt() xor itemKey).toLong()) {} } }
                }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = activity.dp(6) })
            }
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { filter = e.toString(); fill() }
        })
        fill()
    }

    private fun moneyPage() {
        text("Enter the money you have right now, exactly. If nothing is found, use Find item first so the " +
            "editor learns the scrambling.")
        val input = number("Money you have now", if (amount > 0) amount.toString() else "")
        button("Find money") {
            amount = input.text.toString().toLongOrNull() ?: return@button toast("Enter a number")
            money = load().findMoney(amount, itemKey)
            draw()
        }
        val found = money ?: return
        if (found.isEmpty()) return text("Not found in this save.")
        found.take(20).forEach { (at, key) ->
            button("Offset %05X".format(at) + if (key == 0L) "  (plain)" else "  (scrambled)") {
                change(999999) { value -> write(at, 4, value xor key) { amount = value; money = listOf(at to key) } }
            }
        }
    }

    private fun itemSearch() {
        text("For Pokemon style bags. Rare Candy is usually item number 68. Counts are often scrambled, " +
            "so enter how many you have now and the editor works out the rest.")
        val id = number("Item number", item)
        if (names.isNotEmpty()) button("Pick item by name") { pick { item = it.toString(); draw() } }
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
            button("Offset %05X: remember this scrambling".format(at)) {
                keys.edit().putInt(file.name, data.u16(at) xor have).apply()
                mode = "Bag"
                draw()
            }
            val stored = data.u16(at)
            val key = stored xor have
            val kind = if (key == 0) "plain" else "scrambled, key %04X".format(key)
            button("Offset %05X  ($kind)".format(at)) {
                change(999) { value -> write(at, 2, (value.toInt() xor key).toLong()) { current = value.toString() } }
            }
        }
    }

    private fun pick(chosen: (Int) -> Unit) {
        val input = EditText(activity).apply { hint = "Item name" }
        AlertDialog.Builder(activity).setTitle("Find an item").setView(input)
            .setPositiveButton("Search") { _, _ ->
                val query = input.text.toString().trim()
                val hits = names.filterValues { it.replace('é', 'e').contains(query.replace('é', 'e'), true) }.entries.take(100)
                if (hits.isEmpty()) return@setPositiveButton toast("No item with that name")
                AlertDialog.Builder(activity).setTitle("Choose")
                    .setItems(hits.map { "${it.value}  (${it.key})" }.toTypedArray()) { _, i -> chosen(hits[i].key) }
                    .show()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
