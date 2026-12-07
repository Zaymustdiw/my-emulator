package com.zay.emulator

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.res.Configuration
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

    private val scroll = ScrollView(activity).apply { isVerticalScrollBarEnabled = false }
    /** In landscape the preview, tabs and exit button sit in their own column. */
    private var side: LinearLayout? = null
    private var wide = false

    init {
        visibility = View.GONE
        isClickable = true
        setBackgroundColor(Color.argb(248, Color.red(BG), Color.green(BG), Color.blue(BG)))
        heading.maxLines = 2
        back.apply {
            background = activity.pill(CARD)
            setPadding(dp(18), dp(9), dp(18), dp(9))
            tap { goBack() }
        }
        scroll.addView(body)
        build()
    }

    private fun detach(view: View) = (view.parent as? android.view.ViewGroup)?.removeView(view)

    private fun build() {
        wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        removeAllViews()
        listOf(heading, back, scroll).forEach { detach(it) }
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(heading.apply { textSize = if (wide) 16f else 20f }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(back)
        if (wide) {
            val panel = LinearLayout(context).apply { setPadding(dp(16), dp(10), dp(16), dp(10)) }
            val left = column()
            left.addView(top, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            val extras = column()
            side = extras
            left.addView(ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                addView(extras)
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            panel.addView(left, LinearLayout.LayoutParams(dp(290), -1))
            panel.addView(scroll, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(16) })
            addView(panel, LayoutParams(-1, -1))
        } else {
            side = null
            val panel = column().apply { setPadding(dp(20), dp(24), dp(20), dp(20)) }
            panel.addView(top, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
            panel.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(panel, LayoutParams(minOf(dp(520), resources.displayMetrics.widthPixels), -1, Gravity.CENTER_HORIZONTAL))
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if ((newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) == wide) return
        build()
        if (visibility == View.VISIBLE) main()
    }

    private fun dp(v: Int) = context.dp(v)
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private var tab = "Quick"
    private val scanner = RamScanner()
    private var scanMode = "Equals"
    private var scanValue = ""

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

    private fun add(view: View, gap: Int = 8) = body.addView(view, LinearLayout.LayoutParams(-1, view.layoutParams?.height ?: -2).apply { bottomMargin = dp(gap) })

    private fun main() {
        page(activity.gameTitle, true)
        val extras = side
        extras?.removeAllViews()
        fun top(view: View, gap: Int) = (extras ?: body).addView(view,
            LinearLayout.LayoutParams(-1, view.layoutParams?.height ?: -2).apply { bottomMargin = dp(gap) })
        activity.frame?.let { shot ->
            top(ImageView(context).apply {
                setImageBitmap(shot)
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = context.pill(CARD, 18)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                layoutParams = LinearLayout.LayoutParams(-1, dp(if (wide) 130 else 120))
            }, 10)
        }
        top(tabs(), 12)
        when (tab) {
            "Saves" -> savesTab()
            "Cheats" -> cheatList()
            "Memory" -> memoryTab()
            "Settings" -> {
                heading("Sound")
                add(context.choiceRow(listOf("Sound on", "Muted"), if (activity.soundOn) "Sound on" else "Muted") {
                    if ((it == "Sound on") != activity.soundOn) activity.toggleSound()
                    main()
                }, 12)
                val library = context.getSharedPreferences("library", 0)
                val own = library.getBoolean("own.${Profile.game}", false)
                add(context.label("These settings and the button layout apply to", 12f, MUTED))
                add(context.choiceRow(listOf("All games", "This game only"), if (own) "This game only" else "All games") {
                    Profile.setOwn(context, it == "This game only")
                    activity.settingChanged("profile")
                    main()
                })
                wide("Controller mapping") { Gamepad.configure(context) }
                add(SettingsView(context) { activity.settingChanged(it) })
            }
            else -> quickTab()
        }
        val exit = wide("Exit to library") {
            if (context.on("confirmExit")) ask("Exit game?", "", "Exit") { activity.finish() } else activity.finish()
        }
        if (extras != null) {
            body.removeView(exit)
            extras.addView(exit, LinearLayout.LayoutParams(-1, -2))
        }
    }

    /** Five equal icon tabs, so nothing runs off the screen. */
    private fun tabs() = LinearLayout(context).apply {
        val icons = listOf("Quick" to R.drawable.ic_quick, "Saves" to R.drawable.ic_save, "Cheats" to R.drawable.ic_cheats,
            "Memory" to R.drawable.ic_memory, "Settings" to R.drawable.ic_settings)
        icons.filter { !((activity.ds || activity.psp) && it.first == "Memory") && !(activity.psp && it.first == "Cheats") }.forEach { (title, icon) ->
            val selected = title == tab
            addView(View(context).apply {
                background = if (selected) context.rounded(ACCENT) else context.pill(CARD, 16)
                contentDescription = title
                foreground = context.getDrawable(icon)!!.mutate().apply { setTint(if (selected) BG else LIGHT) }
                foregroundGravity = Gravity.CENTER
                setOnClickListener { tab = title; main() }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
    }

    private fun heading(text: String) = add(context.label(text.uppercase(), 11f, MUTED).apply {
        letterSpacing = 0.14f
        setPadding(dp(4), dp(8), 0, 0)
    })

    private fun quickTab() {
        section("Game", listOfNotNull(
            tile("Resume", "") { close() },
            tile("Restart", "") { ask("Restart the game?", "Unsaved progress is lost.", "Restart") { activity.restart(); close() } },
            tile("Reset game", "Erase everything") {
                ask("Reset this game?", "This permanently removes ALL progress for this game: its save data, quick save, auto save and every save slot. The game starts again from the very beginning.\n\nA backup copy of the save is kept in Files > Saves.", "Erase and reset") { activity.wipeGame() }
            }.takeIf { !activity.psp },
            tile("Screenshot", "Save picture") { activity.screenshot() },
            tile("Rewind", if (activity.rewindEnabled()) "${activity.rewindCount}s kept" else "Turn on") {
                if (activity.rewindEnabled()) { activity.rewind(5); close() }
                else { context.prefs().edit().putString("rewind", "On").apply(); activity.settingChanged("rewind"); main() }
            },
            tile("Sound", if (activity.soundOn) "On" else "Off") { activity.toggleSound(); main() },
            tile("Edit layout", "Move buttons") { close(); activity.editLayout() },
        ))
        heading("Speed")
        add(context.choiceRow(listOf("1x") + SPEEDS, speedName(activity.speed)) {
            activity.applySpeed(speedOf(it))
        })
        wide("Custom speed") {
            val input = field("Times normal speed, 1 to $MAX_SPEED", "").apply { inputType = InputType.TYPE_CLASS_NUMBER }
            AlertDialog.Builder(context).setTitle("Custom speed").setView(input)
                .setPositiveButton("Apply") { _, _ ->
                    input.text.toString().toIntOrNull()?.let { activity.applySpeed(it.coerceIn(1, MAX_SPEED)); main() }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        heading("Screen filter")
        add(context.choiceRow(FILTERS, context.setting("filter")) {
            context.prefs().edit().putString("filter", it).apply()
            activity.applyFilter()
        })
        if (activity.ds) {
            val wideNow = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val key = if (wideNow) "dsLandscape" else "dsPortrait"
            heading(if (wideNow) "DS screens (landscape)" else "DS screens (portrait)")
            add(context.choiceRow(DS_LAYOUTS, context.setting(key)) {
                context.prefs().edit().putString(key, it).apply()
                activity.applyScreens()
            })
            heading("Big screen size")
            add(context.choiceRow(listOf("Medium", "Large"), context.setting("dsBigSize")) {
                context.prefs().edit().putString("dsBigSize", it).apply()
                activity.applyScreens()
            })
            heading("Gap between screens")
            add(context.choiceRow(listOf("None", "Small", "Medium", "Large"), context.setting("dsGap")) {
                context.prefs().edit().putString("dsGap", it).apply()
                activity.applyScreens()
            })
        }
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            heading("Screen size (landscape)")
            add(context.choiceRow(listOf("50%", "60%", "70%", "80%", "90%", "100%"), context.setting("landSize")) {
                context.prefs().edit().putString("landSize", it).apply()
                activity.settingChanged("landSize")
            })
        }
        heading("Screen size (portrait)")
        add(context.choiceRow(listOf("70%", "85%", "100%", "115%", "130%", "150%"), context.setting("screenScale")) {
            context.prefs().edit().putString("screenScale", it).apply()
            activity.settingChanged("screenScale")
        })
    }

    private fun savesTab() {
        if (!activity.psp) wide("Use my own .sav file…") { activity.pickSave() }
        heading("Tap a slot to load it, or use Save to write it")
        val entries = listOf("Quick save" to activity.file("quick"), "Auto save" to activity.file("auto")) +
            (1..6).map { "Slot $it" to activity.slot(it) }
        entries.forEach { (title, file) -> add(slotRow(title, file)) }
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

    private fun ask(title: String, message: String, yes: String, action: () -> Unit) {
        AlertDialog.Builder(context).setTitle(title).setMessage(message.ifEmpty { null })
            .setPositiveButton(yes) { _, _ -> action() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun slotRow(title: String, file: File) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = context.pill(CARD, 18)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        val picture = File(file.path + ".png")
        addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.BLACK)
            if (file.exists() && picture.exists()) setImageBitmap(BitmapFactory.decodeFile(picture.path))
        }, LinearLayout.LayoutParams(dp(84), dp(56)))
        addView(column().apply {
            addView(context.label(title, 15f, LIGHT))
            val stamp = if (file.exists()) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(file.lastModified())) else "Empty"
            addView(context.label(stamp, 12f, MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(14) })
        addView(context.label("Save", 13f, ACCENT).apply {
            background = context.pill(CARD, 12)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            tap(12) {
                if (file.exists()) ask("Overwrite $title?", "", "Overwrite") { activity.saveState(file); main() }
                else { activity.saveState(file); main() }
            }
        })
        tap(18) {
            if (file.exists()) {
                if (context.on("confirmLoad")) ask("Load $title?", "Your current progress is replaced.", "Load") { activity.loadState(file); close() }
                else { activity.loadState(file); close() }
            }
            else Toast.makeText(context, "That slot is empty", Toast.LENGTH_SHORT).show()
        }
    }

    private fun wide(title: String, onClick: () -> Unit) = context.label(title, 14f, LIGHT).apply {
        gravity = Gravity.CENTER
        background = context.pill(CARD)
        setPadding(0, dp(14), 0, dp(14))
        tap(onClick = onClick)
        body.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(12) })
    }

    private fun cheatList() {
        val list = activity.cheats.load()
        fun store() {
            activity.cheats.save(list)
            activity.applyCheats()
        }
        wide("Find cheats online") { findCheats() }
        wide("Add cheat") { editCheat(list, null) }
        if (list.isEmpty()) add(context.label("No cheats yet. CodeBreaker and GameShark codes are supported.", 13f, MUTED))
        list.groupBy { it.folder }.forEach { (folder, cheats) ->
            heading(folder)
            cheats.forEach { cheat ->
                val row = LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = context.pill(CARD, 18)
                    setPadding(dp(16), dp(12), dp(12), dp(12))
                }
                row.addView(column().apply {
                    addView(context.label(cheat.title, 15f, LIGHT))
                    val kind = if (cheat.type != CheatStore.TYPES[0]) cheat.type
                        else if (':' in cheat.source) "Raw Address" else CheatStore.format(cheat.code) ?: "Unrecognised format"
                    addView(context.label(kind, 11f, MUTED))
                    setOnClickListener { editCheat(list, cheat) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(themedSwitch(context, cheat.enabled) { cheat.enabled = it; store() })
                add(row)
            }
        }
        if (list.isNotEmpty()) {
            wide("Turn all off") { list.forEach { it.enabled = false }; store(); main() }
            add(context.label("Tap a cheat's name to edit or delete it. Some effects stay until you restart.", 12f, MUTED))
        }
    }

    private fun findCheats() {
        Toast.makeText(context, "Looking for cheats…", Toast.LENGTH_SHORT).show()
        Thread {
            val name = GameInfo.get(context, activity.romName)?.name
            val result = runCatching { CheatLibrary.files(context, activity.romName) }
            // If the list is unavailable, the usual file names are tried directly
            val direct = if (result.isFailure && name != null) CheatLibrary.direct(activity.romName, name) else null
            activity.runOnUiThread {
                when {
                    direct != null -> pickCheats(direct)
                    result.isSuccess -> chooseCheatFile(result.getOrThrow(), name)
                    else -> Toast.makeText(context, "Could not load the cheat library: ${result.exceptionOrNull()?.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun chooseCheatFile(files: List<String>, name: String?) {
        val (exact, similar) = if (name != null) CheatLibrary.candidates(files, name) else emptyList<String>() to emptyList()
        if (exact.size == 1) return loadCheats(exact[0])
        val options = exact + similar
        if (options.isEmpty()) return searchCheats(files, "No cheats were found under this game name. Search for it by name instead.")
        offerFiles(files, options, "Pick the version that matches your game")
    }

    private fun offerFiles(files: List<String>, options: List<String>, title: String) {
        AlertDialog.Builder(context).setTitle(title)
            .setItems(options.map { CheatLibrary.baseName(it) }.toTypedArray()) { _, i -> loadCheats(options[i]) }
            .setNeutralButton("Search by name") { _, _ -> searchCheats(files, "") }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun searchCheats(files: List<String>, note: String) {
        val input = field("Game name, for example: pokemon emerald", activity.romName.substringBeforeLast('.').replace(Regex("[_.]"), " "))
        AlertDialog.Builder(context).setTitle("Search cheats").setMessage(note.ifEmpty { null }).setView(input)
            .setPositiveButton("Search") { _, _ ->
                val found = CheatLibrary.search(files, input.text.toString())
                if (found.isEmpty()) searchCheats(files, "Nothing matched. Try fewer words.")
                else offerFiles(files, found, "${found.size} found")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadCheats(file: String) {
        Toast.makeText(context, "Downloading cheats…", Toast.LENGTH_SHORT).show()
        Thread {
            val result = runCatching { CheatLibrary.download(activity.romName, file) }
            activity.runOnUiThread {
                result.onSuccess { pickCheats(it) }
                    .onFailure { Toast.makeText(context, "Download failed: ${it.message ?: it.javaClass.simpleName}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun pickCheats(found: List<LibraryCheat>) {
        val have = activity.cheats.load().map { it.code }.toSet()
        val fresh = found.filter { it.code !in have }
        if (found.isEmpty()) return Toast.makeText(context, "That file has no cheats this game can use", Toast.LENGTH_LONG).show()
        if (fresh.isEmpty()) return Toast.makeText(context, "All of these cheats are already in your list", Toast.LENGTH_LONG).show()
        val picked = HashSet<LibraryCheat>()
        var shown = fresh
        val rows = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(position: Int) = shown[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convert: View?, parent: android.view.ViewGroup): View {
                val row = (convert as? CheckedTextView) ?: CheckedTextView(context).apply {
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    checkMarkDrawable = android.graphics.drawable.ColorDrawable(0)
                }
                row.text = shown[position].title
                row.isChecked = shown[position] in picked
                row.setTextColor(if (row.isChecked) ACCENT else LIGHT)
                return row
            }
        }
        val list = ListView(context).apply {
            adapter = rows
            setOnItemClickListener { _, _, i, _ -> val c = shown[i]; if (!picked.add(c)) picked.remove(c); rows.notifyDataSetChanged() }
        }
        val filter = field("Filter these cheats", "").apply {
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    val q = s.toString().trim()
                    shown = if (q.isEmpty()) fresh else fresh.filter { it.title.contains(q, true) }
                    rows.notifyDataSetChanged()
                }
            })
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(filter, LinearLayout.LayoutParams(-1, -2))
            addView(list, LinearLayout.LayoutParams(-1, dp(340)))
        }
        val dialog = AlertDialog.Builder(context).setTitle("${fresh.size} cheats found")
            .setMessage("Tick the ones you want. They are added switched off, so turn them on one at a time to see which work with your game.")
            .setView(box)
            .setPositiveButton("Add selected") { _, _ ->
                if (picked.isEmpty()) return@setPositiveButton
                val all = activity.cheats.load()
                fresh.filter { it in picked }.forEach { all.add(Cheat(it.title, it.code, false, "Cheat library")) }
                activity.cheats.save(all)
                activity.applyCheats()
                Toast.makeText(context, "Added ${picked.size} cheats, switched off", Toast.LENGTH_LONG).show()
                main()
            }
            .setNeutralButton("Select shown", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            if (shown.all { it in picked }) picked.removeAll(shown.toSet()) else picked.addAll(shown)
            rows.notifyDataSetChanged()
        }
    }

    private fun field(hintText: String, value: String) = EditText(context).apply {
        hint = hintText
        setText(value)
        textSize = 15f
    }

    private fun editCheat(list: MutableList<Cheat>, cheat: Cheat?) {
        val title = field("Cheat name", cheat?.title.orEmpty())
        val folder = field("Folder", cheat?.folder ?: "General")
        val code = field("Hex cheat lines", cheat?.source?.ifEmpty { null }
            ?: cheat?.code?.replace("+", "\n").orEmpty()).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            minLines = 3
        }
        var type = cheat?.type ?: CheatStore.TYPES[0]
        val help = context.label("", 12f, MUTED)
        val buttons = mutableListOf<TextView>()
        fun choose(value: String) {
            type = value
            buttons.forEach {
                val on = it.text == value
                it.setTextColor(if (on) BG else LIGHT)
                it.background = if (on) context.rounded(ACCENT) else context.pill(CARD, 14)
            }
            help.text = when (CheatStore.TYPES.indexOf(value)) {
                1 -> "Example: 82025838 0063"
                2 -> "Two groups of 8 digits per line"
                3 -> "Example: 02025838:63 (2, 4 or 8 value digits)"
                else -> "Works out the format from what you type"
            }
        }
        fun formatButton(value: String) = context.label(value, 12f).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            tap(14) { choose(value) }
            buttons.add(this)
        }
        val formats = column().apply {
            addView(context.label("CODE FORMAT", 11f, MUTED).apply { setPadding(0, dp(12), 0, dp(8)) })
            CheatStore.TYPES.chunked(2).forEach { pair ->
                val row = LinearLayout(context)
                pair.forEach {
                    row.addView(formatButton(it), LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                }
                addView(row)
            }
            addView(help.apply { setPadding(0, dp(6), 0, dp(6)) })
        }
        choose(type)
        val form = column().apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(title)
            addView(folder)
            addView(formats)
            addView(code)
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(if (cheat == null) "Add cheat" else "Edit cheat")
            .setView(ScrollView(context).apply { addView(form) })
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
        fun store() {
            activity.cheats.save(list)
            activity.applyCheats()
            main()
        }
        if (cheat != null) dialog.setNeutralButton("Delete") { _, _ -> list.remove(cheat); store() }
        val shown = dialog.show()
        // Stay open when the code is not valid so nothing typed is lost
        shown.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val raw = code.text.toString()
            val value = CheatStore.convert(raw, type)
            if (value == null) {
                code.error = "These lines do not match the chosen format"
                return@setOnClickListener
            }
            val named = title.text.toString().trim().ifEmpty { "Cheat ${list.size + 1}" }
            val group = folder.text.toString().trim().ifEmpty { "General" }
            if (cheat == null) list.add(Cheat(named, value, true, group, raw.trim(), type))
            else {
                cheat.title = named
                cheat.code = value
                cheat.folder = group
                cheat.source = raw.trim()
                cheat.type = type
            }
            shown.dismiss()
            store()
        }
    }

    private fun memoryTab() {
        add(context.label("Find a number such as money or HP, then freeze it. Scan, change it in the game, " +
            "come back and scan again until few results remain. Make a save state first: a wrong address can crash the game.",
            12f, MUTED))
        heading("Value size")
        val sizes = listOf("8-bit", "16-bit", "32-bit")
        val widths = listOf(1, 2, 4)
        add(context.choiceRow(sizes, sizes[widths.indexOf(scanner.width)]) {
            scanner.width = widths[sizes.indexOf(it)]
            scanner.reset()
            main()
        })
        heading("Search for")
        add(context.choiceRow(listOf("Equals", "Increased", "Decreased", "Changed", "Same"), scanMode) { scanMode = it })
        val input = field("Value (for Equals)", scanValue).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        add(input)
        val found = scanner.matches
        wide(if (found == null) "First scan" else "Next scan (${found.size} results)") {
            scanValue = input.text.toString()
            val target = scanValue.toLongOrNull()
            if (scanMode == "Equals" && target == null) input.error = "Enter a number"
            else activity.readState { state ->
                scanner.scan(state, scanMode, target ?: 0)
                main()
            }
        }
        if (found == null) return
        wide("Start over") { scanner.reset(); main() }
        if (found.size > 40) return add(context.label("Showing results once 40 or fewer remain.", 12f, MUTED))
        found.forEach { address ->
            add(context.label("%08X".format(address) + "    tap to freeze", 14f, LIGHT).apply {
                background = context.pill(CARD, 14)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                tap(14) { freeze(address) }
            })
        }
    }

    private fun freeze(address: Int) {
        val input = field("Value to keep", "").apply { inputType = InputType.TYPE_CLASS_NUMBER }
        AlertDialog.Builder(context).setTitle("Freeze %08X".format(address)).setView(input)
            .setPositiveButton("Add cheat") { _, _ ->
                val value = input.text.toString().toLongOrNull() ?: return@setPositiveButton
                val list = activity.cheats.load()
                list.add(Cheat("Freeze %08X".format(address), scanner.freezeCode(address, value), true, "Memory"))
                activity.cheats.save(list)
                activity.applyCheats()
                Toast.makeText(context, "Added to Cheats", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
