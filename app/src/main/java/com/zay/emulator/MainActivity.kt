package com.zay.emulator

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

class MainActivity : ComponentActivity() {
    private val roms by lazy { File(filesDir, "roms").apply { mkdirs() } }
    private lateinit var list: LinearLayout

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) import(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(20), dp(32), dp(20), dp(20))
            fitsSystemWindows = false
        }
        root.addView(label("My Emulator", 28f))
        root.addView(label("Game Boy Advance library", 14f, Color.GRAY))
        root.addView(ScrollView(this).apply { addView(list) },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(20); bottomMargin = dp(12) })
        root.addView(label("+  Add game", 18f).apply {
            gravity = Gravity.CENTER
            background = rounded(ACCENT)
            setPadding(0, dp(16), 0, dp(16))
            setOnClickListener { picker.launch(arrayOf("*/*")) }
        })
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        val games = roms.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (games.isEmpty()) list.addView(label("No games yet. Tap \"Add game\" and pick a .gba file.", 16f, Color.GRAY))
        games.forEach { rom ->
            list.addView(label(rom.nameWithoutExtension, 17f).apply {
                background = rounded(CARD)
                setPadding(dp(18), dp(20), dp(18), dp(20))
                setOnClickListener {
                    rom.setLastModified(System.currentTimeMillis())
                    startActivity(Intent(context, GameActivity::class.java).putExtra("rom", rom.name))
                }
                setOnLongClickListener { confirmRemove(rom); true }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun confirmRemove(rom: File) {
        AlertDialog.Builder(this)
            .setTitle("Remove ${rom.nameWithoutExtension}?")
            .setMessage("Your saves are kept.")
            .setPositiveButton("Remove") { _, _ -> rom.delete(); refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun import(uri: Uri) {
        val name = contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        } ?: "game.gba"
        if (!name.endsWith(".gba", true)) {
            Toast.makeText(this, "Pick an unzipped .gba file", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            contentResolver.openInputStream(uri)!!.use { input ->
                File(roms, File(name).name).outputStream().use { input.copyTo(it) }
            }
        }.onFailure { Toast.makeText(this, "Could not add game", Toast.LENGTH_SHORT).show() }
        refresh()
    }
}
