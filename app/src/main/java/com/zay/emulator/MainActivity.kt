package com.zay.emulator

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.text.TextUtils
import android.graphics.drawable.GradientDrawable
import androidx.activity.OnBackPressedCallback
import android.content.res.ColorStateList
import android.graphics.Color
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import java.text.DateFormat
import java.util.zip.ZipInputStream

class MainActivity : ComponentActivity() {
    private val roms by lazy { File(filesDir, "roms").apply { mkdirs() } }
    private val library by lazy { getSharedPreferences("library", MODE_PRIVATE) }
    private fun title(rom: File) = library.getString("title.${rom.name}", null) ?: rom.nameWithoutExtension
    private fun favourite(rom: File) = library.getBoolean("fav.${rom.name}", false)
    private lateinit var content: LinearLayout
    private lateinit var indicator: View
    private val files = FilesPage(this)
    private var collection = "All"
    /** Set while "See all" is open: "recent" or "library". */
    private var expanded: String? = null
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        AutoBackup.setFolder(this, uri)
        Thread { AutoBackup.run(applicationContext); runOnUiThread { show(tab) } }.start()
    }
    private val gamePicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        GameFolder.setFolder(this, uri)
        show(tab)
        scanGames(true)
    }
    private var scanning = false

    /** Looks for new games in the chosen folder without holding up the screen. */
    private fun scanGames(report: Boolean) {
        if (scanning || GameFolder.folder(this) == null) return
        scanning = true
        Thread {
            val added = GameFolder.scan(applicationContext)
            runOnUiThread {
                scanning = false
                if (isDestroyed) return@runOnUiThread
                if (added == null) toast("Could not read the games folder. Choose it again in Settings.")
                else if (added > 0) toast(if (added == 1) "1 game added" else "$added games added")
                else if (report) toast("No new games found")
                if (added != null && added > 0) { refresh(); announce(); fetchMissing() }
            }
        }.start()
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun announce() {
        val earned = Trophies.check(this)
        if (earned.size == 1) toast("Trophy earned: ${earned[0].title}")
        else if (earned.size > 1) toast("${earned.size} trophies earned")
    }

    /** The first usable picture. All-black screenshots are skipped. */
    private fun picture(rom: File, resume: Boolean): Bitmap? = coversOf(rom, resume).filter { it.exists() }.firstNotNullOfOrNull { file ->
        val image = BitmapFactory.decodeFile(file.path) ?: return@firstNotNullOfOrNull null
        if (!file.name.endsWith(".cover.png")) return@firstNotNullOfOrNull image
        val dots = Bitmap.createScaledBitmap(image, 8, 8, true)
        val lit = (0 until 64).any {
            val c = dots.getPixel(it % 8, it / 8)
            maxOf(Color.red(c), Color.green(c), Color.blue(c)) > 24
        }
        if (lit) image else null
    }

    private fun thumbnail(rom: File, large: Boolean, resume: Boolean = false): View {
        picture(rom, resume)?.let { image ->
            return ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(image) }
        }
        val played = library.getLong("time.${rom.name}", 0) > 0 ||
            filesDir.list()?.any { it.startsWith("${rom.name}.state") || it == "${rom.name}.srm" || it == "${rom.name}.quick" } == true
        return column().apply {
            gravity = Gravity.CENTER
            background = pill(BG, 14)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_unplayed); setColorFilter(ACCENT) },
                LinearLayout.LayoutParams(dp(if (large) 32 else 20), dp(if (large) 32 else 20)))
            addView(label(if (played) "No preview yet" else "Yet to play or save", if (large) 11f else 8f, MUTED).apply {
                gravity = Gravity.CENTER
                if (large) setPadding(0, dp(8), 0, 0)
            }, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun trophiesPage() {
        list = null
        trophiesOpen.isEnabled = true
        content.removeAllViews()
        announce()
        val got = Trophies.ALL.count { Trophies.unlocked(this, it) }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(label("Trophies  $got/${Trophies.ALL.size}", 20f, LIGHT), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(label("Back", 14f, ACCENT).apply {
            background = pill(CARD)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            tap { show(0) }
        })
        content.addView(top)
        val rows = column()
        Trophies.ALL.sortedByDescending { Trophies.unlocked(this, it) }.forEach { trophy ->
            val done = Trophies.unlocked(this, trophy)
            val now = if (done) trophy.goal else minOf(Trophies.value(this, trophy.stat), trophy.goal)
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = pill(if (done) ACCENT else CARD, 20)
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }
            row.addView(ImageView(this).apply { setImageResource(R.drawable.ic_trophy); setColorFilter(if (done) ACCENT else MUTED) },
                LinearLayout.LayoutParams(dp(30), dp(30)))
            row.addView(column().apply {
                addView(label(trophy.title, 16f, if (done) LIGHT else MUTED))
                addView(label(trophy.detail, 12f, MUTED))
                addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000
                    progress = (now * 1000 / trophy.goal).toInt()
                    progressTintList = ColorStateList.valueOf(ACCENT)
                }, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(6) })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14); marginEnd = dp(12) })
            row.addView(label(if (done) "Earned" else "$now/${trophy.goal}", 12f, if (done) ACCENT else MUTED))
            rows.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        content.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(rows) },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12); bottomMargin = dp(12) })
        content.enter()
    }

    private val trophiesOpen = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = show(0)
    }

    private fun folderCard() = column().apply {
        val chosen = GameFolder.folder(context) != null
        background = pill(CARD, 20)
        setPadding(dp(18), dp(16), dp(18), dp(16))
        addView(label("Games folder", 16f, LIGHT))
        addView(label(if (chosen) "New games in your folder are added each time you open the app. Your files stay where they are; the app keeps its own copy."
            else "Choose the folder that holds your .gba, .nds or .zip games and they are added automatically.", 12f, MUTED))
        fun action(text: String, run: () -> Unit) = label(text, 13f, ACCENT).apply {
            background = pill(CARD)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            tap { run() }
        }
        val actions = FlowRow(context)
        actions.addView(action(if (chosen) "Change folder" else "Choose folder") { gamePicker.launch(null) })
        if (chosen) {
            actions.addView(action("Scan now") { GameFolder.forget(context); scanGames(true) })
            actions.addView(action("Stop watching") { GameFolder.setFolder(context, null); show(tab) })
        }
        addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }

    private var editor: ArtEditor? = null
    private val coverPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching {
            // Large photos are scaled down while loading
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 1024) }
            editor?.photo(contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }!!)
        }.onFailure { Toast.makeText(this, "Could not use that picture", Toast.LENGTH_SHORT).show() }
    }
    private fun art(rom: File) = File(filesDir, "${rom.name}.art.png")
    private fun thumbArt(rom: File) = File(filesDir, "${rom.name}.thumb.png")
    private fun shot(rom: File) = File(filesDir, "${rom.name}.cover.png")

    /** Library covers prefer box art; the continue card prefers where you left off. */
    private fun coversOf(rom: File, resume: Boolean) =
        if (resume) listOf(thumbArt(rom), shot(rom), art(rom), GameInfo.box(this, rom.name))
        else listOf(art(rom), GameInfo.box(this, rom.name), shot(rom))

    private fun editArt(rom: File, resume: Boolean) {
        val target = if (resume) thumbArt(rom) else art(rom)
        fun source(name: String, file: File): Pair<String, () -> Bitmap?> =
            name to { if (file.exists()) BitmapFactory.decodeFile(file.path) else null }
        editor = ArtEditor(this, if (resume) "Continue playing thumbnail" else "Library cover",
            listOf(source("Current", target), source("Box art", GameInfo.box(this, rom.name)), source("Screenshot", shot(rom)))
                .filter { it.second() != null },
            { coverPicker.launch(arrayOf("image/*")) },
            { image -> target.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }; refresh() },
            { target.delete(); refresh() }).also { it.show() }
    }
    private fun group(rom: File) = library.getString("group.${rom.name}", "").orEmpty()

    private fun play(rom: File) {
        rom.setLastModified(System.currentTimeMillis())
        library.edit().putString("last", rom.name).apply()
        startActivity(Intent(this, GameActivity::class.java).putExtra("rom", rom.name))
        @Suppress("DEPRECATION")
        when (setting("launchAnim")) {
            "Slide" -> overridePendingTransition(android.R.anim.slide_in_left, android.R.anim.slide_out_right)
            "None" -> overridePendingTransition(0, 0)
            else -> overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }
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
        smoothest()
        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.decorView.setBackgroundColor(BG)
        tab = savedInstanceState?.getInt("tab") ?: listOf("Home", "Files", "Settings").indexOf(setting("startTab"))
        onBackPressedDispatcher.addCallback(this, trophiesOpen)
        build()
    }

    private var wide = false
    private var aurora: AuroraDrawable? = null
    private var drifting: ValueAnimator? = null
    private val hover by lazy { HoverLight(resources.displayMetrics.density) }

    private fun moveBackground() {
        drifting?.cancel()
        drifting = if (ANIMATE && on("drift") && BACKDROP != "Plain") aurora?.animateDrift() else null
    }

    // Watching every touch here keeps the glow alive even when a list takes over the swipe
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        hover.touch(event.actionMasked, event.x, event.y)
        return super.dispatchTouchEvent(event)
    }

    override fun onPause() {
        drifting?.cancel()
        hover.clear()
        super.onPause()
    }

    /** Portrait stacks header, page and bottom bar. Landscape puts the header and navigation down the side. */
    private fun build() {
        wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val root = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            background = AuroraDrawable(BG, ACCENT).also { aurora = it }
            setPadding(dp(if (wide) 16 else 20), dp(if (wide) 10 else 20), dp(if (wide) 16 else 20), dp(if (wide) 10 else 14))
        }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val logo = if (wide) 36 else 48
        header.addView(ImageView(this).apply { setImageResource(R.drawable.logo); background = pill(CARD, 14) },
            LinearLayout.LayoutParams(dp(logo), dp(logo)))
        header.addView(label("Lumière", if (wide) 18f else 26f, LIGHT),
            LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(if (wide) 8 else 14) })
        if (on("versionBadge")) header.addView(label("$version", 12f, MUTED).apply {
            background = pill(BG)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })

        content = column()
        if (wide) {
            val rail = column()
            rail.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            rail.addView(ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                addView(navBar())
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            root.addView(rail, LinearLayout.LayoutParams(dp(180), -1))
            root.addView(content, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(16) })
        } else {
            root.addView(header)
            root.addView(View(this).apply { setBackgroundColor(LINE) },
                LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(16); bottomMargin = dp(16) })
            root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
            root.addView(navBar())
        }
        setContentView(root)
        moveBackground()
        header.enter()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if ((newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) == wide) return
        files.hide()
        build()
        show(tab)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab", tab)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        window.decorView.foreground = hover
        moveBackground()
        show(tab)
        scanGames(false)
        fetchMissing()
        announce()
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun navBar(): View {
        val names = listOf("Home", "Files", "Settings", "About")
        if (wide) return sideNav(names)
        val frame = FrameLayout(this).apply { background = pill(CARD, 32); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        indicator = View(this).apply { background = pill(LINE, 24) }
        frame.addView(indicator, FrameLayout.LayoutParams(0, dp(48)))
        val row = LinearLayout(this)
        names.forEachIndexed { i, name ->
            row.addView(label(name, 14f, LIGHT).apply {
                gravity = Gravity.CENTER
                tap { if (tab != i || trophiesOpen.isEnabled) { show(i); slide(true) } }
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

    private fun sideNav(names: List<String>): View {
        val rail = column()
        fun paint() = (0 until rail.childCount).forEach {
            rail.getChildAt(it).background = if (it == tab) pill(ACCENT, 16) else null
        }
        names.forEachIndexed { i, name ->
            rail.addView(label(name, 14f, LIGHT).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener { if (tab != i || trophiesOpen.isEnabled) { show(i); paint() } }
            }, LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(4) })
        }
        paint()
        return rail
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
        expanded = null
        trophiesOpen.isEnabled = false
        files.hide()
        content.removeAllViews()
        when (index) {
            0 -> home()
            1 -> files.show(content)
            2 -> settingsPage()
            else -> about()
        }
        content.enter()
    }

    private fun home() {
        val bar = LinearLayout(this).apply { isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL }
        if (on("searchBar")) bar.addView(EditText(this).apply {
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
        if (on("homeButtons")) bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_trophy)
            setColorFilter(LIGHT)
            contentDescription = "Trophies"
            background = pill(CARD)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            tap { trophiesPage() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(10) })
        if (on("homeButtons")) bar.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_stats)
            setColorFilter(LIGHT)
            contentDescription = "Statistics"
            background = pill(CARD)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            tap { statsPage() }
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
        when (setting("sort")) {
            "Name" -> all = all.sortedBy { it.name.lowercase() }
            "Most played" -> all = all.sortedByDescending { library.getLong("time.${it.name}", 0) }
        }
        val pad = dp(if (setting("cards") == "Compact") 10 else 16)
        if (all.isEmpty()) {
            target.addView(emptyCard())
            target.addView(folderCard(), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
            return
        }
        val groups = all.map { group(it) }.filter { it.isNotEmpty() }.distinct().sorted()
        if (collection != "All" && collection !in groups) collection = "All"
        val view = setting("libraryView")
        val matches = all.filter { title(it).contains(query, true) && (collection == "All" || group(it) == collection) }
        if (expanded == "recent") {
            target.addView(section("Recently Played", "Back") { open(null) })
            return grid(target, all.filter { library.getLong("time.${it.name}", 0) > 0 }.sortedByDescending { it.lastModified() })
        }
        // "Continue playing" sits above the library
        val last = all.firstOrNull { it.name == library.getString("last", null) }
        if (last != null && query.isEmpty() && expanded == null && on("continueCard")) {
            target.addView(section("Continue Playing", "See all") { open("recent") })
            target.addView(resumeCard(last), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })
        }
        val all2 = expanded == "library"
        target.addView(section("Your Library", if (all2) "Back" else if (view == "Shelf" && query.isEmpty()) "See all" else null) {
            open(if (all2) null else "library")
        })
        if (groups.isNotEmpty()) target.addView(choiceRow(listOf("All") + groups, collection) { collection = it; refresh() },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        val games = matches.sortedByDescending { favourite(it) }
        if (games.isEmpty()) target.addView(label("No matching games", 15f, MUTED))
        if (view == "Shelf" && !all2 && query.isEmpty()) return shelf(target, games)
        if (view != "List") return grid(target, games)
        games.forEachIndexed { i, rom ->
            val card = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = pill(CARD, 20)
                setPadding(pad, pad, pad, pad)
                addView(thumbnail(rom, false), LinearLayout.LayoutParams(dp(64), dp(52)))
                addView(column().apply {
                    addView(label(title(rom), 16f, LIGHT))
                    if (on("details")) addView(label((if (favourite(rom)) "Favourite  |  " else "") + "${Games.system(rom.name)}  |  %.1f MB  |  %s".format(rom.length() / 1048576f, played(rom)), 12f, MUTED))
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
                addView(label("Play", 13f, ACCENT))
                tap(20) { play(rom) }
                setOnLongClickListener { options(rom); true }
            }
            target.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
            card.enter(minOf(i, 8))
        }
    }

    private fun open(section: String?) {
        expanded = section
        trophiesOpen.isEnabled = section != null
        refresh()
    }

    /** Heading with an accent bar and an optional action on the right. */
    private fun section(name: String, action: String?, run: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, 0, dp(10))
        addView(View(context).apply { background = rounded(ACCENT) }, LinearLayout.LayoutParams(dp(4), dp(18)))
        addView(label(name, 18f, LIGHT), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        if (action != null) addView(label(if (action == "See all") "See all  \u2192" else action, 13f, MUTED).apply {
            setPadding(dp(10), dp(6), dp(4), dp(6))
            tap(14) { run() }
        })
    }

    /** Picture with rounded corners. */
    private fun cover(rom: File, large: Boolean, resume: Boolean = false) = FrameLayout(this).apply {
        background = rounded(BG)
        clipToOutline = true
        addView(thumbnail(rom, large, resume), FrameLayout.LayoutParams(-1, -1))
    }

    private fun icon(drawable: Int, color: Int) = ImageView(this).apply {
        setImageResource(drawable)
        setColorFilter(color)
    }

    private fun resumeCard(rom: File) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = pill(CARD, 24)
        setPadding(dp(10), dp(10), dp(12), dp(10))
        val art = cover(rom, false, true)
        art.addView(icon(R.drawable.ic_play, Color.WHITE).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(170, 0, 0, 0)) }
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(6), dp(6)) })
        addView(art, LinearLayout.LayoutParams(dp(if (wide) 140 else 116), dp(if (wide) 94 else 78)))
        addView(column().apply {
            addView(label(title(rom), 15f, LIGHT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(icon(R.drawable.ic_clock, MUTED), LinearLayout.LayoutParams(dp(13), dp(13)))
                addView(label(played(rom), 12f, MUTED).apply { setPadding(dp(5), 0, 0, 0) })
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            // Fills up over each hour of play
            addView(ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 60
                progress = (library.getLong("time.${rom.name}", 0) / 60 % 60).toInt()
                progressTintList = ColorStateList.valueOf(ACCENT)
            }, LinearLayout.LayoutParams(-1, dp(6)).apply { topMargin = dp(8) })
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12); marginEnd = dp(10) })
        addView(icon(R.drawable.ic_play, ACCENT).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(30, Color.red(ACCENT), Color.green(ACCENT), Color.blue(ACCENT)))
                setStroke(dp(1), Color.argb(110, Color.red(ACCENT), Color.green(ACCENT), Color.blue(ACCENT)))
            }
            setPadding(dp(11), dp(11), dp(11), dp(11))
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        contentDescription = "Continue ${title(rom)}"
        tap(24) { play(rom) }
        setOnLongClickListener { options(rom); true }
    }

    private fun tile(rom: File, height: Int) = column().apply {
        background = pill(CARD, 18)
        setPadding(dp(3), dp(3), dp(3), dp(8))
        addView(cover(rom, false), LinearLayout.LayoutParams(-1, height))
        addView(label((if (favourite(rom)) "\u2022 " else "") + title(rom), 12f, LIGHT).apply {
            setLines(2)
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(5), dp(6), dp(5), 0)
        })
        tap(18) { play(rom) }
        setOnLongClickListener { options(rom); true }
    }

    /** Width available to the library, used to size covers. */
    private fun libraryWidth() = resources.displayMetrics.widthPixels - dp(if (wide) 228 else 40)

    private fun perRow() = setting("columns").toIntOrNull() ?: if (wide) 5 else 4

    private fun shelf(target: LinearLayout, games: List<File>) {
        val count = perRow()
        val width = (libraryWidth() - dp(8) * (count - 1)) / count
        val row = LinearLayout(this)
        games.forEach {
            row.addView(tile(it, width - dp(6)), LinearLayout.LayoutParams(width, -2).apply { marginEnd = dp(8) })
        }
        target.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        })
    }

    private fun grid(target: LinearLayout, games: List<File>) {
        val columns = setting("columns").toIntOrNull() ?: if (wide) 5 else 3
        val height = (libraryWidth() - dp(8) * (columns - 1)) / columns - dp(6)
        games.chunked(columns).forEach { group ->
            val line = LinearLayout(this)
            for (i in 0 until columns) {
                val cell = group.getOrNull(i)?.let { tile(it, height) } ?: View(this)
                line.addView(cell, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) marginStart = dp(8) })
            }
            target.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
    }

    private fun emptyCard() = column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        background = pill(CARD, 28)
        setPadding(dp(24), dp(36), dp(24), dp(36))
        addView(ImageView(context).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(80), dp(80)))
        addView(label("No games yet", 20f, LIGHT).apply { setPadding(0, dp(20), 0, dp(8)) })
        addView(label("Import a .gba, .nds or .zip file to start playing.", 14f, MUTED).apply { gravity = Gravity.CENTER })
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
        val view = SettingsView(this) { key ->
            if (key == "theme") prefs().edit().putString("accent", "Theme").apply()
            if (key == "reset" || SECTIONS.filter { it.first in listOf("Appearance", "Touch effects", "Animations") }.any { s -> s.second.any { it.key == key } }) {
                loadTheme()
                window.statusBarColor = BG
                window.navigationBarColor = BG
                window.decorView.setBackgroundColor(BG)
                build()
                show(tab)
            }
        }
        val layouts = getSharedPreferences("layout", MODE_PRIVATE)
        val studio = column().apply {
            background = pill(CARD, 20)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            val moved = { prefix: String -> layouts.all.keys.filter { it.startsWith(prefix) }.map { it.dropLast(2) }.distinct().size }
            addView(label("Controller layout", 16f, LIGHT))
            addView(label("Moved controls: ${moved("p.")} portrait, ${moved("w.")} landscape. " +
                "To drag them, open a game and choose Menu, then Edit layout.", 12f, MUTED))
            addView(label("Restore default layout", 13f, ACCENT).apply {
                setPadding(0, dp(10), 0, 0)
                tap { layouts.edit().clear().apply(); show(2) }
            })
        }
        val page = column()
        page.addView(folderCard(), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        page.addView(studio, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        page.addView(view)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(page)
        }
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })
    }

    private fun about() {
        card("Automatic backup", if (AutoBackup.folder(this) == null) "Off. Tap to choose a folder. A backup is written after you play."
            else AutoBackup.status(this) + ". Tap to change the folder.").tap { folderPicker.launch(null) }
        if (AutoBackup.folder(this) != null) card("Turn automatic backup off", "Existing backup files are kept.")
            .tap { AutoBackup.setFolder(this, null); show(tab) }
        card("Lumière", "Version $version")
        card("Emulation", "mGBA for Game Boy Advance, melonDS and DeSmuME for Nintendo DS, via LibretroDroid (GPL)")
    }

    private fun played(rom: File): String {
        val minutes = library.getLong("time.${rom.name}", 0) / 60
        return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m played" else "${minutes}m played"
    }

    private fun options(rom: File) {
        val fav = favourite(rom)
        val items = arrayOf("Game info", if (fav) "Remove from favourites" else "Add to favourites", "Rename", "Collection",
            "Edit cover", "Edit thumbnail", "Remove game")
        AlertDialog.Builder(this).setTitle(title(rom)).setItems(items) { _, i ->
            when (i) {
                0 -> details(rom)
                1 -> { library.edit().putBoolean("fav.${rom.name}", !fav).apply(); refresh() }
                2 -> rename(rom)
                3 -> setGroup(rom)
                4 -> editArt(rom, false)
                5 -> editArt(rom, true)
                else -> confirmRemove(rom)
            }
        }.show()
    }

    private var looking = false

    /** Fetches missing covers and details one game at a time. Stops quietly when offline. */
    private fun fetchMissing() {
        if (looking || !on("autoInfo")) return
        val missing = roms.listFiles()?.filter { !GameInfo.tried(this, it.name) }.orEmpty()
        if (missing.isEmpty()) return
        looking = true
        val titles = missing.associateWith { title(it) }
        Thread {
            for (rom in missing) {
                if (isDestroyed) break
                val found = runCatching { GameInfo.fetch(applicationContext, rom, titles.getValue(rom)) }.getOrNull() ?: break
                if (found) runOnUiThread { if (!isDestroyed) refresh() }
            }
            looking = false
        }.start()
    }

    private fun lookUp(rom: File, search: String?) {
        toast("Looking it up")
        val name = title(rom)
        Thread {
            val result = runCatching { GameInfo.fetch(applicationContext, rom, name, search) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                when (result.getOrNull()) {
                    true -> { refresh(); details(rom) }
                    false -> toast("No match. Try the original game's exact name.")
                    else -> toast("Could not connect")
                }
            }
        }.start()
    }

    private fun details(rom: File) {
        val info = GameInfo.get(this, rom.name)
        val text = buildString {
            if (info == null) append("No details yet. Search online, or type the original game's name.\n\n")
            else {
                append(info.name).append("\n\n")
                listOf("Developer" to info.developer, "Genre" to info.genre, "Released" to info.year).forEach { (k, v) ->
                    append(k).append(": ").append(v.ifEmpty { "Unknown" }).append('\n')
                }
                append('\n').append(if (info.about.isEmpty()) "No description found." else info.about + "\n\nDescription: Wikipedia, CC BY-SA")
                append("\n\n")
            }
            append("Played: ").append(PlayLog.length(library.getLong("time.${rom.name}", 0)))
            append("\nFile: %.1f MB".format(rom.length() / 1048576f))
        }
        AlertDialog.Builder(this).setTitle(title(rom)).setMessage(text)
            .setPositiveButton("Close", null)
            .setNeutralButton("Search online") { _, _ -> lookUp(rom, null) }
            .setNegativeButton("Search by name") { _, _ ->
                val input = EditText(this).apply { setText(title(rom)) }
                AlertDialog.Builder(this).setTitle("Game name").setView(input)
                    .setPositiveButton("Search") { _, _ -> lookUp(rom, input.text.toString().trim()) }
                    .setNegativeButton("Cancel", null).show()
            }
            .show()
    }

    private fun statsPage() {
        list = null
        trophiesOpen.isEnabled = true
        content.removeAllViews()
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(label("Statistics", 20f, LIGHT), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(label("Back", 14f, ACCENT).apply {
            background = pill(CARD)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            tap { show(0) }
        })
        content.addView(top)
        val body = column()
        fun box(name: String) = column().apply {
            background = pill(CARD, 20)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(label(name, 15f, LIGHT).apply { setPadding(0, 0, 0, dp(8)) })
            body.addView(this, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
        fun bar(target: LinearLayout, name: String, seconds: Long, most: Long) {
            val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(label(name, 12f, MUTED).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(dp(96), -2))
            line.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progress = if (most > 0) (seconds * 1000 / most).toInt() else 0
                progressTintList = ColorStateList.valueOf(ACCENT)
            }, LinearLayout.LayoutParams(0, dp(10), 1f))
            line.addView(label(PlayLog.length(seconds), 12f, LIGHT).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(64), -2))
            target.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        fun nameOf(file: String) = library.getString("title.$file", null) ?: file.substringBeforeLast('.')
        val times = library.all.filterKeys { it.startsWith("time.") }
            .map { it.key.removePrefix("time.") to ((it.value as? Long) ?: 0L) }.filter { it.second > 0 }
        val total = box("Total played")
        total.addView(label(PlayLog.length(times.sumOf { it.second }), 30f, ACCENT))
        total.addView(label("${times.size} games played", 12f, MUTED))
        val most = box("Most played")
        val top5 = times.sortedByDescending { it.second }.take(5)
        if (top5.isEmpty()) most.addView(label("Nothing yet", 12f, MUTED))
        top5.forEach { bar(most, nameOf(it.first), it.second, top5[0].second) }
        val daily = box("Last 7 days")
        val week = PlayLog.days(this, 7)
        week.forEach { bar(daily, SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(it.first)), it.second, week.maxOf { d -> d.second }) }
        val weekly = box("Last 4 weeks")
        val weeks = PlayLog.days(this, 28).chunked(7).map { it.first().first to it.sumOf { d -> d.second } }
        weeks.forEach { bar(weekly, "From " + SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(it.first)), it.second, weeks.maxOf { w -> w.second }) }
        val history = box("Launch history")
        val launches = PlayLog.history(this).take(30)
        if (launches.isEmpty()) history.addView(label("Games you start from now on appear here", 12f, MUTED))
        launches.forEach { (time, file) ->
            history.addView(label(nameOf(file), 13f, LIGHT))
            history.addView(label(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time)), 11f, MUTED)
                .apply { setPadding(0, 0, 0, dp(8)) })
        }
        content.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(body) },
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(12); bottomMargin = dp(12) })
        content.enter()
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

    private fun setGroup(rom: File) {
        val input = EditText(this).apply { hint = "Collection name, empty for none"; setText(group(rom)) }
        AlertDialog.Builder(this).setTitle("Collection").setView(input)
            .setPositiveButton("Save") { _, _ ->
                library.edit().putString("group.${rom.name}", input.text.toString().trim()).apply()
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
        var size = 0L
        val name = contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) {
                val column = it.getColumnIndex(OpenableColumns.SIZE)
                if (column >= 0 && !it.isNull(column)) size = it.getLong(column)
                it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } else null
        } ?: "game.gba"
        val dialog = AlertDialog.Builder(this).setTitle("Adding game").setMessage("Starting\u2026").setCancelable(false).show()
        // Disc images are large, so the copy runs in the background and shows its progress
        Thread {
            val result = runCatching {
                contentResolver.openInputStream(uri)!!.use { input ->
                    var title = File(name).name
                    var source: java.io.InputStream = input
                    if (!Games.isGame(name)) {
                        require(name.endsWith(".zip", true))
                        val zip = ZipInputStream(input)
                        var entry = zip.nextEntry
                        while (entry != null && !Games.isGame(entry.name)) entry = zip.nextEntry
                        // File(..).name drops any folder path stored inside the zip
                        title = File(entry!!.name).name
                        source = zip
                    }
                    val part = File(roms.parentFile, "import.part")
                    var copied = 0L
                    var shown = 0L
                    part.outputStream().use { out ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            val read = source.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            copied += read
                            val now = SystemClock.uptimeMillis()
                            if (now - shown > 300) {
                                shown = now
                                val text = if (size > 0) "${copied shr 20} of ${size shr 20} MB" else "${copied shr 20} MB"
                                runOnUiThread { dialog.setMessage("Copying $title\n$text") }
                            }
                        }
                    }
                    val target = File(roms, title)
                    target.delete()
                    check(part.renameTo(target)) { "Could not save the game" }
                }
            }
            runOnUiThread {
                dialog.dismiss()
                result.onFailure { Toast.makeText(this, "Pick a .gba, .nds, .iso, .cso or .pbp file, or a .zip containing one", Toast.LENGTH_LONG).show() }
                refresh()
                fetchMissing()
            }
        }.start()
    }
}
