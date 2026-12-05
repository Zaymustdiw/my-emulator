package com.zay.emulator

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

class MainActivity : ComponentActivity() {
    private val roms by lazy { File(filesDir, "roms").apply { mkdirs() } }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var content: LinearLayout
    private lateinit var indicator: View
    private var list: LinearLayout? = null
    private var tab = 0
    private var query = ""

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) import(uri)
    }

    private val version by lazy { packageManager.getPackageInfo(packageName, 0).versionName }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = column().apply {
            setBackgroundColor(BG)
            setPadding(dp(20), dp(20), dp(20), dp(14))
        }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply { setImageResource(R.drawable.logo); background = pill(CARD, 14) },
            LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(label("Lumière", 26f, LIGHT), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(14) })
        header.addView(label("v$version", 12f, MUTED).apply {
            background = pill(BG)
            setPadding(dp(10), dp(3), dp(10), dp(3))
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
        root.addView(header)
        root.addView(View(this).apply { setBackgroundColor(LINE) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(16); bottomMargin = dp(16) })

        content = column()
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(navBar())
        setContentView(root)
        header.enter()
    }

    override fun onResume() {
        super.onResume()
        show(tab)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun navBar(): View {
        val names = listOf("Home", "Controls", "About")
        val frame = FrameLayout(this).apply { background = pill(CARD, 32); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        indicator = View(this).apply { background = pill(LINE, 24) }
        frame.addView(indicator, FrameLayout.LayoutParams(0, dp(48)))
        val row = LinearLayout(this)
        names.forEachIndexed { i, name ->
            row.addView(label(name, 14f, LIGHT).apply {
                gravity = Gravity.CENTER
                tap { if (tab != i) { show(i); slide(true) } }
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        frame.addView(row)
        row.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val width = (right - left) / names.size
            indicator.post {
                indicator.layoutParams = indicator.layoutParams.apply { this.width = width }
                slide(false)
            }
        }
        return frame
    }

    private fun slide(animated: Boolean) {
        val x = (tab * indicator.layoutParams.width).toFloat()
        if (animated) indicator.animate().translationX(x).setDuration(260).start() else indicator.translationX = x
    }

    private fun show(index: Int) {
        tab = index
        list = null
        content.removeAllViews()
        when (index) {
            0 -> home()
            1 -> controls()
            else -> about()
        }
        content.enter()
    }

    private fun home() {
        val bar = LinearLayout(this)
        bar.addView(EditText(this).apply {
            hint = "Search games"
            setText(query)
            textSize = 15f
            isSingleLine = true
            setTextColor(LIGHT)
            setHintTextColor(MUTED)
            background = pill(CARD)
            setPadding(dp(18), 0, dp(18), 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { query = s.toString(); refresh() }
            })
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        bar.addView(label("+", 24f, LIGHT).apply {
            gravity = Gravity.CENTER
            background = pill(CARD)
            tap { pick() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(10) })
        content.addView(bar)
        val games = column()
        list = games
        content.addView(ScrollView(this).apply { addView(games) },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(16); bottomMargin = dp(12) })
        refresh()
    }

    private fun pick() = picker.launch(arrayOf("*/*"))

    private fun refresh() {
        val target = list ?: return
        target.removeAllViews()
        val all = roms.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (all.isEmpty()) return target.addView(emptyCard())
        val games = all.filter { it.nameWithoutExtension.contains(query, true) }
        if (games.isEmpty()) target.addView(label("No matching games", 15f, MUTED))
        games.forEachIndexed { i, rom ->
            val card = column().apply {
                background = pill(CARD, 20)
                setPadding(dp(20), dp(16), dp(20), dp(16))
                addView(label(rom.nameWithoutExtension, 17f, LIGHT))
                addView(label("Game Boy Advance", 12f, MUTED))
                tap {
                    rom.setLastModified(System.currentTimeMillis())
                    startActivity(Intent(context, GameActivity::class.java).putExtra("rom", rom.name))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }
                setOnLongClickListener { confirmRemove(rom); true }
            }
            target.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            card.enter(minOf(i, 8))
        }
    }

    private fun emptyCard() = column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        background = pill(CARD, 28)
        setPadding(dp(24), dp(36), dp(24), dp(36))
        addView(ImageView(context).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(80), dp(80)))
        addView(label("No games yet", 20f, LIGHT).apply { setPadding(0, dp(20), 0, dp(8)) })
        addView(label("Import a .gba file to start playing.", 14f, MUTED).apply { gravity = Gravity.CENTER })
        addView(label("+  Import game", 15f, BG).apply {
            background = pill(LIGHT)
            setPadding(dp(24), dp(14), dp(24), dp(14))
            tap { pick() }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(24) })
    }

    private fun card(title: String, body: String) = column().apply {
        background = pill(CARD, 20)
        setPadding(dp(20), dp(18), dp(20), dp(18))
        addView(label(title, 17f, LIGHT))
        addView(label(body, 14f, MUTED))
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }

    private fun controls() {
        val on = settings.getBoolean("haptics", true)
        card("Vibration: " + if (on) "On" else "Off", "Tap to change. Also follows your phone's vibration settings.")
            .tap { settings.edit().putBoolean("haptics", !on).apply(); show(1) }
        card("In game", "Slide across the pad for directions and diagonals. Tap Menu or Back to save, load or use cheats.")
    }

    private fun about() {
        card("Lumière", "Version $version")
        card("Emulation", "mGBA core, via LibretroDroid (GPL-3.0)")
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
