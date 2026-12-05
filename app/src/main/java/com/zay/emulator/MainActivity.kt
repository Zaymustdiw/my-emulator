package com.zay.emulator

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.zip.ZipInputStream

class MainActivity : ComponentActivity() {
    private val roms by lazy { File(filesDir, "roms").apply { mkdirs() } }
    private var scrollY = 0
    private var section = 0
    private var chipX = 0
    private var drift: ValueAnimator? = null

    override fun onDestroy() {
        drift?.cancel()
        super.onDestroy()
    }
    private val library by lazy { getSharedPreferences("library", MODE_PRIVATE) }
    private fun title(rom: File) = library.getString("title.${rom.name}", null) ?: rom.nameWithoutExtension
    private fun favourite(rom: File) = library.getBoolean("fav.${rom.name}", false)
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
        loadTheme()
        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.decorView.setBackgroundColor(BG)
        tab = savedInstanceState?.getInt("tab") ?: 0
        section = savedInstanceState?.getInt("section") ?: 0
        val root = column().apply {
            background = AuroraDrawable(BG, ACCENT).also { if (ANIMATE) drift = it.animateDrift() }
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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab", tab)
        outState.putInt("section", section)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        show(tab)
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun navBar(): View {
        val names = listOf("Home", "Settings", "About")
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
        if (!animated || !ANIMATE) {
            indicator.translationX = x
            return
        }
        indicator.animate().translationX(x).scaleX(1.18f).scaleY(0.9f).setDuration(190).withEndAction {
            indicator.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(3f)).setDuration(260).start()
        }.start()
    }

    private fun show(index: Int) {
        tab = index
        list = null
        content.removeAllViews()
        when (index) {
            0 -> home()
            1 -> settingsPage()
            else -> about()
        }
        content.enter()
    }

    private fun home() {
        val bar = LinearLayout(this).apply { isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(EditText(this).apply {
            hint = "Search games"
            setText(query)
            textSize = 15f
            isSingleLine = true
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            minHeight = 0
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
        var all = roms.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (setting("sort") == "Name") all = all.sortedBy { it.name.lowercase() }
        val pad = dp(if (setting("cards") == "Compact") 10 else 16)
        if (all.isEmpty()) return target.addView(emptyCard())
        val games = all.filter { title(it).contains(query, true) }.sortedByDescending { favourite(it) }
        if (games.isEmpty()) target.addView(label("No matching games", 15f, MUTED))
        games.forEachIndexed { i, rom ->
            val card = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = pill(CARD, 20)
                setPadding(pad, pad, pad, pad)
                addView(label(title(rom).take(1).uppercase(), 22f, ACCENT).apply {
                    gravity = Gravity.CENTER
                    background = pill(BG, 14)
                }, LinearLayout.LayoutParams(dp(52), dp(52)))
                addView(column().apply {
                    addView(label(title(rom), 16f, LIGHT))
                    addView(label((if (favourite(rom)) "Favourite  |  " else "") + "GBA  |  %.1f MB  |  %s".format(rom.length() / 1048576f, played(rom)), 12f, MUTED))
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
                addView(label("Play", 13f, ACCENT))
                tap(20) {
                    rom.setLastModified(System.currentTimeMillis())
                    startActivity(Intent(context, GameActivity::class.java).putExtra("rom", rom.name))
                    @Suppress("DEPRECATION")
                    overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }
                setOnLongClickListener { options(rom); true }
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
        addView(label("Import a .gba or .zip file to start playing.", 14f, MUTED).apply { gravity = Gravity.CENTER })
        addView(label("+  Import game", 15f, BG).apply {
            background = rounded(LIGHT)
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

    private fun settingsPage() {
        content.addView(label("Settings", 22f, LIGHT).apply { setPadding(dp(4), 0, 0, dp(12)) })

        // Category chips
        val chips = LinearLayout(this)
        val strip = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        }
        SECTIONS.forEachIndexed { i, (name, _) ->
            val selected = i == section
            val chip = label(name, 13f, if (selected) BG else LIGHT).apply {
                background = if (selected) rounded(ACCENT) else pill(CARD)
                setPadding(dp(16), dp(9), dp(16), dp(9))
                tap { if (section != i) { section = i; scrollY = 0; chipX = strip.scrollX; show(1) } }
            }
            chips.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
        }
        content.addView(strip, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        strip.post { strip.scrollTo(chipX, 0) }

        val page = column()
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(page)
        }
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })

        val group = column().apply { background = pill(CARD, 20) }
        SECTIONS[section].second.forEachIndexed { i, opt ->
            if (i > 0) group.addView(View(this).apply { setBackgroundColor(LINE) },
                LinearLayout.LayoutParams(-1, 1).apply { marginStart = dp(18); marginEnd = dp(18) })
            val row = settingRow(opt) { scrollY = scroll.scrollY; chipX = strip.scrollX; show(1) }
            group.addView(row)
        }
        page.addView(group)
        page.addView(label("Game settings apply the next time you open a game.", 12f, MUTED).apply {
            setPadding(dp(8), dp(12), dp(8), dp(18))
        })
        page.addView(label("Reset all settings", 14f, MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
            tap {
                AlertDialog.Builder(context).setTitle("Reset all settings?")
                    .setPositiveButton("Reset") { _, _ -> prefs().edit().clear().apply(); recreate() }
                    .setNegativeButton("Cancel", null).show()
            }
        })
        scroll.post { scroll.scrollTo(0, scrollY) }
    }

    private fun settingRow(opt: Opt, changed: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(68)
        setPadding(dp(18), dp(12), dp(14), dp(12))
        addView(column().apply {
            addView(label(opt.title, 15f, LIGHT))
            if (opt.note.isNotEmpty()) addView(label(opt.note, 12f, MUTED).apply { setPadding(0, dp(2), 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })

        fun save(value: String) {
            prefs().edit().putString(opt.key, value).apply()
            if (opt.key in listOf("accent", "black", "animations")) recreate()
        }
        val value = setting(opt.key)
        if (opt.choices.size == 2 && "On" in opt.choices) {
            val toggle = Switch(context).apply {
                isChecked = value == "On"
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                thumbTintList = ColorStateList(states, intArrayOf(ACCENT, MUTED))
                trackTintList = ColorStateList(states, intArrayOf(ACCENT, MUTED))
                setOnCheckedChangeListener { _, checked -> save(if (checked) "On" else "Off") }
            }
            addView(toggle)
            tap(20) { toggle.toggle() }
        } else {
            addView(label(value, 13f, ACCENT).apply {
                background = pill(CARD, 12)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                maxWidth = dp(130)
            })
            tap(20) {
                AlertDialog.Builder(context).setTitle(opt.title)
                    .setSingleChoiceItems(opt.choices.toTypedArray(), opt.choices.indexOf(value)) { dialog, i ->
                        save(opt.choices[i])
                        dialog.dismiss()
                        changed()
                    }.show()
            }
        }
    }

    private fun about() {
        card("Lumière", "Version $version")
        card("Emulation", "mGBA core, via LibretroDroid (GPL-3.0)")
    }

    private fun played(rom: File): String {
        val minutes = library.getLong("time.${rom.name}", 0) / 60
        return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m played" else "${minutes}m played"
    }

    private fun options(rom: File) {
        val fav = favourite(rom)
        val items = arrayOf(if (fav) "Remove from favourites" else "Add to favourites", "Rename", "Remove game")
        AlertDialog.Builder(this).setTitle(title(rom)).setItems(items) { _, i ->
            when (i) {
                0 -> { library.edit().putBoolean("fav.${rom.name}", !fav).apply(); refresh() }
                1 -> rename(rom)
                else -> confirmRemove(rom)
            }
        }.show()
    }

    // Only the shown title changes, so saves stay linked to the file
    private fun rename(rom: File) {
        val input = EditText(this).apply { setText(title(rom)) }
        AlertDialog.Builder(this).setTitle("Rename").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty()) library.edit().putString("title.${rom.name}", value).apply()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
        runCatching {
            contentResolver.openInputStream(uri)!!.use { input ->
                if (name.endsWith(".gba", true)) {
                    File(roms, File(name).name).outputStream().use { input.copyTo(it) }
                } else {
                    require(name.endsWith(".zip", true))
                    val zip = ZipInputStream(input)
                    var entry = zip.nextEntry
                    while (entry != null && !entry.name.endsWith(".gba", true)) entry = zip.nextEntry
                    // File(..).name drops any folder path stored inside the zip
                    File(roms, File(entry!!.name).name).outputStream().use { zip.copyTo(it) }
                }
            }
        }.onFailure { Toast.makeText(this, "Pick a .gba file or a .zip containing one", Toast.LENGTH_LONG).show() }
        refresh()
    }
}
