package com.zay.emulator

import android.app.AlertDialog
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.view.KeyEvent

/** The game being played, so that it can have its own settings and button layout. */
object Profile {
    var game: String? = null

    fun name(context: Context, base: String): String {
        val current = game ?: return base
        val own = context.getSharedPreferences("library", Context.MODE_PRIVATE).getBoolean("own.$current", false)
        return if (own) "$base.${current.hashCode()}" else base
    }

    fun setOwn(context: Context, on: Boolean) {
        val current = game ?: return
        val library = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        library.edit().putBoolean("own.$current", on).apply()
        if (!on) return
        // A new profile starts as a copy of the shared settings and layout
        listOf("settings", "layout").forEach { base ->
            val target = context.getSharedPreferences("$base.${current.hashCode()}", Context.MODE_PRIVATE)
            if (target.all.isNotEmpty()) return@forEach
            val edit = target.edit()
            context.getSharedPreferences(base, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                when (value) {
                    is String -> edit.putString(key, value)
                    is Float -> edit.putFloat(key, value)
                    is Boolean -> edit.putBoolean(key, value)
                }
            }
            edit.commit()
        }
    }
}

/** Physical controller buttons mapped to Game Boy Advance buttons. */
object Gamepad {
    val BUTTONS = listOf(
        "A" to KeyEvent.KEYCODE_BUTTON_A, "B" to KeyEvent.KEYCODE_BUTTON_B,
        "X" to KeyEvent.KEYCODE_BUTTON_X, "Y" to KeyEvent.KEYCODE_BUTTON_Y,
        "L" to KeyEvent.KEYCODE_BUTTON_L1, "R" to KeyEvent.KEYCODE_BUTTON_R1,
        "Start" to KeyEvent.KEYCODE_BUTTON_START, "Select" to KeyEvent.KEYCODE_BUTTON_SELECT,
        "Up" to KeyEvent.KEYCODE_DPAD_UP, "Down" to KeyEvent.KEYCODE_DPAD_DOWN,
        "Left" to KeyEvent.KEYCODE_DPAD_LEFT, "Right" to KeyEvent.KEYCODE_DPAD_RIGHT,
    )

    private fun prefs(context: Context) = context.getSharedPreferences("gamepad", Context.MODE_PRIVATE)

    fun mapped(context: Context, physical: Int): Int? =
        prefs(context).getInt("key.$physical", 0).takeIf { it != 0 }

    fun configure(context: Context) {
        val items = BUTTONS.map { (title, code) ->
            val bound = prefs(context).all.entries.firstOrNull { it.value == code }?.key?.removePrefix("key.")?.toIntOrNull()
            title + "   " + (bound?.let { KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_") } ?: "default")
        }
        AlertDialog.Builder(context).setTitle("Controller mapping")
            .setItems(items.toTypedArray()) { _, i -> listen(context, BUTTONS[i].first, BUTTONS[i].second) }
            .setNeutralButton("Reset all") { _, _ -> prefs(context).edit().clear().apply() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun listen(context: Context, title: String, code: Int) {
        AlertDialog.Builder(context).setTitle("Press the button for $title")
            .setMessage("Press it on your connected controller.")
            .setNegativeButton("Cancel", null)
            .setOnKeyListener { dialog, key, event ->
                if (event.action != KeyEvent.ACTION_DOWN || key == KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
                val edit = prefs(context).edit()
                prefs(context).all.filterValues { it == code }.keys.forEach { edit.remove(it) }
                edit.putInt("key.$key", code).apply()
                dialog.dismiss()
                configure(context)
                true
            }
            .show()
    }
}

/** Writes a full backup into a folder the user picked, keeping the last three. */
object AutoBackup {
    private fun prefs(context: Context) = context.getSharedPreferences("backup", Context.MODE_PRIVATE)

    fun folder(context: Context): Uri? = prefs(context).getString("folder", null)?.let(Uri::parse)

    fun setFolder(context: Context, uri: Uri?) {
        prefs(context).edit().putString("folder", uri?.toString()).apply()
    }

    fun status(context: Context): String = prefs(context).getString("status", "No automatic backup yet")!!

    @Synchronized
    fun run(context: Context) {
        val tree = folder(context) ?: return
        val result = runCatching {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            // Three rotating files, so one bad backup cannot replace every good one
            val slot = (prefs(context).getInt("slot", 0) + 1) % 3
            val title = "Lumiere-auto-${slot + 1}.zip"
            val resolver = context.contentResolver
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                while (it.moveToNext()) if (it.getString(1) == title) {
                    DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)))
                }
            }
            val file = DocumentsContract.createDocument(resolver, parent, "application/zip", title)!!
            resolver.openOutputStream(file)!!.use { Archives.backup(context, it) }
            prefs(context).edit().putInt("slot", slot).apply()
        }
        val time = java.text.DateFormat.getDateTimeInstance().format(java.util.Date())
        prefs(context).edit().putString("status",
            if (result.isSuccess) "Last backup: $time" else "Backup failed: $time").apply()
    }
}
