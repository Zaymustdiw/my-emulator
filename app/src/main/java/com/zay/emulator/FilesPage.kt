package com.zay.emulator

import android.app.AlertDialog
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.text.DateFormat
import java.util.Date

/** The file manager for everything the app stores. Create it before the activity starts. */
class FilesPage(private val activity: ComponentActivity) {
    private val root: File by lazy { activity.filesDir }
    private var current: File? = null
    private var folder: File
        get() = current ?: root
        set(value) { current = value }
    private var sort = "Name"
    private val selected = linkedSetOf<File>()
    private var clipboard = listOf<File>()
    private var cutting = false
    private var exporting: File? = null
    private var savTarget: File? = null
    private var host: LinearLayout? = null

    private val importer = activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val into = folder
        work("Imported ${uris.size} file(s)") { uris.forEach { copyIn(it, free(File(into, nameOf(it)))) } }
    }
    private val exporter = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = exporting
        if (uri != null && source != null) work("Exported") { copyOut(source, uri) }
    }
    private val backer = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) work("Backup saved") { activity.contentResolver.openOutputStream(uri)!!.use { Archives.backup(activity, it) } }
    }
    private val restorer = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Backup restored", { activity.recreate() }) {
            activity.contentResolver.openInputStream(uri)!!.use { Archives.restore(activity, it) }
        }
    }
    private val savPicker = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val game = savTarget
        if (uri != null && game != null) loadThenConfirm(game) {
            activity.contentResolver.openInputStream(uri)!!.use { SaveFiles.read(nameOf(uri), it) }
        }
    }
    private var mode = "Files"

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (selected.isNotEmpty()) selected.clear() else folder = folder.parentFile ?: root
            draw()
        }
    }

    init {
        activity.onBackPressedDispatcher.addCallback(back)
    }

    fun show(into: LinearLayout) {
        host = into
        draw()
    }

    fun hide() {
        host = null
        selected.clear()
        back.isEnabled = false
    }

    private fun dp(v: Int) = activity.dp(v)
    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    private fun work(done: String, after: () -> Unit = {}, job: () -> Unit) {
        toast("Working...")
        Thread {
            val error = runCatching(job).exceptionOrNull()
            activity.runOnUiThread {
                if (activity.isDestroyed) return@runOnUiThread
                toast(if (error == null) done else "Failed: ${error.message ?: error.javaClass.simpleName}")
                if (error == null) after()
                draw()
            }
        }.start()
    }

    private fun nameOf(uri: Uri): String = File(activity.contentResolver.query(uri, null, null, null, null)?.use {
        if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
    } ?: "file").name

    private fun copyIn(uri: Uri, out: File) {
        activity.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } }
    }

    private fun copyOut(source: File, uri: Uri) {
        activity.contentResolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
    }

    /** A name that does not overwrite anything. */
    private fun free(wanted: File): File {
        var candidate = wanted
        var n = 2
        while (candidate.exists()) {
            val ext = if (wanted.extension.isEmpty()) "" else ".${wanted.extension}"
            candidate = File(wanted.parentFile, "${wanted.name.removeSuffix(ext)} ($n)$ext")
            n++
        }
        return candidate
    }

    private fun size(file: File): Long = if (file.isDirectory) file.listFiles()?.sumOf { size(it) } ?: 0 else file.length()

    private fun readable(bytes: Long) = when {
        bytes >= 1 shl 20 -> "%.1f MB".format(bytes / 1048576f)
        bytes >= 1 shl 10 -> "%.1f KB".format(bytes / 1024f)
        else -> "$bytes B"
    }

    private fun button(text: String, action: () -> Unit) = activity.label(text, 13f, LIGHT).apply {
        gravity = Gravity.CENTER
        background = activity.pill(CARD, 14)
        setPadding(dp(14), dp(11), dp(14), dp(11))
        tap(14, action)
    }

    private fun strip(buttons: List<View>) = FlowRow(activity).apply { buttons.forEach { addView(it) } }

    private fun draw() {
        val into = host ?: return
        if (!folder.isDirectory) folder = root
        selected.removeAll { !it.exists() }
        back.isEnabled = mode == "Files" && (selected.isNotEmpty() || folder != root)
        into.removeAllViews()
        fun add(view: View) = into.addView(view, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val path = folder.path.removePrefix(root.path).ifEmpty { "/" }
        add(activity.label("Files  $path", 18f, LIGHT))
        add(activity.label("${readable(size(root))} used by Lumière", 12f, MUTED))
        add(strip(listOf("Files", "Saves").map { m ->
            button(m) { mode = m; draw() }.apply { if (m == mode) { background = activity.rounded(ACCENT); setTextColor(BG) } }
        }))
        if (mode == "Saves") return drawSaves(into)

        val tools = mutableListOf<View>()
        if (selected.isEmpty()) {
            if (folder != root) tools.add(button("Up") { folder = folder.parentFile ?: root; draw() })
            tools.add(button("Import") { importer.launch(arrayOf("*/*")) })
            tools.add(button("New folder") {
                ask("New folder", "") { name -> File(folder, name).mkdirs(); draw() }
            })
            if (clipboard.isNotEmpty()) tools.add(button("Paste ${clipboard.size}") { paste() })
            tools.add(button("Sort: $sort") {
                sort = when (sort) { "Name" -> "Newest"; "Newest" -> "Largest"; else -> "Name" }
                draw()
            })
            tools.add(button("Back up all") { backer.launch("Lumiere-backup.zip") })
            tools.add(button("Restore") {
                confirm("Restore a backup? Files with the same name are replaced.") { restorer.launch(arrayOf("*/*")) }
            })
        } else {
            val chosen = selected.toList()
            tools.add(button("Cancel") { selected.clear(); draw() })
            tools.add(button("Select all") { selected.addAll(folder.listFiles().orEmpty()); draw() })
            tools.add(button("Copy") { clipboard = chosen; cutting = false; selected.clear(); draw() })
            tools.add(button("Move") { clipboard = chosen; cutting = true; selected.clear(); draw() })
            tools.add(button("Zip") {
                val out = free(File(folder, "${chosen.first().nameWithoutExtension}.zip"))
                selected.clear()
                work("Created ${out.name}") { Archives.compress(chosen, out) }
            })
            tools.add(button("Delete") {
                confirm("Delete ${chosen.size} item(s)? This cannot be undone.") {
                    chosen.forEach { it.deleteRecursively() }
                    selected.clear()
                    draw()
                }
            })
        }
        add(strip(tools))

        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val files = folder.listFiles().orEmpty().sortedWith(
            compareByDescending<File> { it.isDirectory }.then(
                when (sort) {
                    "Newest" -> compareByDescending { it.lastModified() }
                    "Largest" -> compareByDescending { it.length() }
                    else -> compareBy { it.name.lowercase() }
                }
            )
        )
        if (files.isEmpty()) list.addView(activity.label("This folder is empty", 14f, MUTED))
        files.forEach { file -> list.addView(row(file), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }) }
        into.addView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })
    }

    private fun titleOf(game: File) =
        activity.getSharedPreferences("library", 0).getString("title.${game.name}", null) ?: game.nameWithoutExtension

    private fun games() = File(root, "roms").listFiles().orEmpty().filter { isGame(it) }.sortedBy { titleOf(it).lowercase() }

    private fun drawSaves(into: LinearLayout) {
        into.addView(activity.label("To use a finished save, download the save file for the same game and version, " +
            "then tap the game and choose Use a save file. Your current save is backed up first.", 12f, MUTED),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val all = games()
        if (all.isEmpty()) list.addView(activity.label("Add a game to your library first", 14f, MUTED))
        all.forEach { list.addView(saveRow(it), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }) }
        into.addView(ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(list)
        }, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(12) })
    }

    private fun saveRow(game: File) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = activity.pill(CARD, 16)
        setPadding(dp(14), dp(11), dp(10), dp(11))
        val save = SaveFiles.file(root, game.name)
        val backups = SaveFiles.backups(root, game.name).size
        addView(activity.label(Games.system(game.name), 11f, ACCENT), LinearLayout.LayoutParams(dp(46), -2))
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(activity.label(titleOf(game), 14f, LIGHT))
            val detail = if (save.exists()) "Save ${readable(save.length())}  |  " +
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(save.lastModified())) else "No save yet"
            addView(activity.label(detail + if (backups > 0) "  |  $backups backup(s)" else "", 11f, MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(activity.label("Manage", 12f, ACCENT).apply { setPadding(dp(10), dp(8), dp(6), dp(8)) })
        tap(16) { saveOptions(game) }
    }

    private fun saveOptions(game: File) {
        val save = SaveFiles.file(root, game.name)
        val backups = SaveFiles.backups(root, game.name)
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        actions.add("Use a save file" to { savTarget = game; savPicker.launch(arrayOf("*/*")) })
        actions.add("Download a save from a link" to { askLink(game) })
        if (save.exists()) actions.add("Export this save" to { exporting = save; exporter.launch(titleOf(game) + ".sav") })
        if (save.exists()) actions.add("Back up this save now" to { work("Backed up") { SaveFiles.snapshot(root, game.name) } })
        if (backups.isNotEmpty()) actions.add("Restore a backup (${backups.size})" to { pickBackup(game, backups) })
        if (save.exists() && !Games.isDs(game.name)) actions.add("Edit values" to { SaveEditor(activity, save) { draw() }.show() })
        if (save.exists()) actions.add("Delete this save" to {
            confirm("Delete the save for ${titleOf(game)}? A backup is kept, so you can restore it.") {
                work("Deleted. A backup was kept") { SaveFiles.clear(root, game.name) }
            }
        })
        AlertDialog.Builder(activity).setTitle(titleOf(game))
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .show()
    }

    private fun askLink(game: File) {
        val input = EditText(activity).apply { hint = "https://..."; setSingleLine() }
        AlertDialog.Builder(activity).setTitle("Link to a save file").setView(input)
            .setMessage("Paste a direct link to a .sav file or a .zip that holds one.")
            .setPositiveButton("Download") { _, _ ->
                val link = input.text.toString().trim()
                if (link.isNotEmpty()) loadThenConfirm(game) { download(link) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun download(link: String): Pair<String, ByteArray> {
        val url = java.net.URL(link)
        require(url.protocol == "https" || url.protocol == "http") { "Use an http or https link" }
        val connection = url.openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            check(connection.responseCode == 200) { "The server answered ${connection.responseCode}" }
            val name = url.path.substringAfterLast('/').ifEmpty { "save.sav" }
            return connection.inputStream.use { SaveFiles.read(name, it) }
        } finally {
            connection.disconnect()
        }
    }

    private fun pickBackup(game: File, backups: List<File>) {
        val labels = backups.map {
            val time = it.nameWithoutExtension.toLongOrNull() ?: it.lastModified()
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time)) + "  |  " + readable(it.length())
        }
        AlertDialog.Builder(activity).setTitle("Restore which backup?")
            .setItems(labels.toTypedArray()) { _, i ->
                confirm("Replace the current save with this backup? The current one is backed up first.") {
                    work("Backup restored") { SaveFiles.restore(root, game.name, backups[i]) }
                }
            }
            .show()
    }

    /** Reads the save away from the screen thread, then asks before replacing anything. */
    private fun loadThenConfirm(game: File, produce: () -> Pair<String, ByteArray>) {
        toast("Loading the save...")
        Thread {
            val result = runCatching(produce)
            activity.runOnUiThread {
                if (activity.isDestroyed) return@runOnUiThread
                result.onSuccess { (label, bytes) -> confirmApply(game, label, bytes) }
                    .onFailure { toast("Failed: ${it.message ?: it.javaClass.simpleName}") }
            }
        }.start()
    }

    private fun confirmApply(game: File, label: String, bytes: ByteArray) {
        val data = SaveFiles.raw(bytes)
        val note = SaveFiles.sizeNote(data.size, Games.isDs(game.name))
        val current = SaveFiles.file(root, game.name)
        val message = buildString {
            append("Replace the save for ${titleOf(game)}?\n\nNew save: $label, ${readable(data.size.toLong())}")
            if (current.exists()) {
                append("\nCurrent save: ${readable(current.length())}. It is backed up first and can be restored here.")
                if (current.length() != data.size.toLong()) append("\n\nThe size differs from your current save, so the game may not accept it.")
            }
            note?.let { append("\n\n").append(it) }
            append("\n\nThe game continues from this save the next time you open it. Use a save made for the same game and version.")
        }
        AlertDialog.Builder(activity).setTitle("Use this save?").setMessage(message)
            .setPositiveButton(if (note != null) "Use anyway" else "Replace") { _, _ ->
                if (data.isEmpty()) return@setPositiveButton toast("The file is empty")
                work("Save replaced. Open the game to continue from it") { SaveFiles.apply(root, game.name, data) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun row(file: File) = LinearLayout(activity).apply {
        gravity = Gravity.CENTER_VERTICAL
        val chosen = file in selected
        background = activity.pill(if (chosen) ACCENT else CARD, 16)
        setPadding(dp(14), dp(11), dp(10), dp(11))
        val kind = if (file.isDirectory) "DIR" else file.extension.uppercase().take(4).ifEmpty { "FILE" }
        addView(activity.label(kind, 11f, ACCENT), LinearLayout.LayoutParams(dp(46), -2))
        addView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            addView(activity.label(file.name, 14f, LIGHT))
            val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(file.lastModified()))
            addView(activity.label("${readable(size(file))}  |  $date", 11f, MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(activity.label(if (chosen) "Selected" else "More", 12f, ACCENT).apply {
            setPadding(dp(10), dp(8), dp(6), dp(8))
            setOnClickListener { options(file) }
        })
        fun toggle() {
            if (!selected.remove(file)) selected.add(file)
            draw()
        }
        tap(16) {
            when {
                selected.isNotEmpty() -> toggle()
                file.isDirectory -> { folder = file; draw() }
                Archives.isArchive(file) -> openArchive(file)
                else -> options(file)
            }
        }
        setOnLongClickListener { toggle(); true }
    }

    private fun isGame(file: File) = Games.isGame(file.name)

    private fun options(file: File) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (Archives.isArchive(file)) actions.add("Extract" to { openArchive(file) })
        if (isGame(file) && file.parentFile?.name != "roms") actions.add("Add to library" to {
            work("Added to library") {
                val roms = File(root, "roms").apply { mkdirs() }
                file.copyTo(free(File(roms, file.name)))
            }
        })
        if (isGame(file)) actions.add("Use a save file for this game" to { savTarget = file; savPicker.launch(arrayOf("*/*")) })
        if (file.extension.lowercase() in listOf("srm", "sav")) {
            actions.add("Edit values" to { SaveEditor(activity, file) { draw() }.show() })
        }
        if (file.isFile && file.extension.lowercase() in listOf("srm", "sav", "dsv")) actions.add("Use as a game's save" to {
            val all = games()
            if (all.isEmpty()) toast("Add a game to your library first")
            else AlertDialog.Builder(activity).setTitle("Which game?")
                .setItems(all.map { titleOf(it) }.toTypedArray()) { _, i -> loadThenConfirm(all[i]) { file.name to file.readBytes() } }
                .show()
        })
        if (isGame(file) && File(root, "${file.name}.srm").exists()) {
            actions.add("Edit this game's save" to { SaveEditor(activity, File(root, "${file.name}.srm")) { draw() }.show() })
        }
        if (file.extension.lowercase() in listOf("ips", "ups", "bps")) actions.add("Patch a game with this" to { patch(file) })
        if (file.extension == "srm") actions.add("Export as .sav" to {
            exporting = file
            exporter.launch(file.name.removeSuffix(".srm").substringBeforeLast('.') + ".sav")
        })
        if (file.isFile) actions.add("Export a copy" to { exporting = file; exporter.launch(file.name) })
        actions.add("Rename" to { rename(file) })
        actions.add("Select" to { selected.add(file); draw() })
        actions.add("Delete" to { confirm("Delete ${file.name}? This cannot be undone.") { file.deleteRecursively(); draw() } })
        AlertDialog.Builder(activity).setTitle(file.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .show()
    }

    private fun patch(patchFile: File) {
        val roms = File(root, "roms")
        val games = roms.listFiles().orEmpty().filter { isGame(it) }
        if (games.isEmpty()) return toast("Add the base game to your library first")
        AlertDialog.Builder(activity).setTitle("Choose the base game")
            .setItems(games.map { it.name }.toTypedArray()) { _, i ->
                val out = free(File(roms, "${patchFile.nameWithoutExtension}.${games[i].extension}"))
                work("Created ${out.name}. The original game is unchanged") {
                    out.writeBytes(Patcher.apply(games[i].readBytes(), patchFile.readBytes()))
                }
            }
            .show()
    }

    private fun openArchive(archive: File) {
        var names = listOf<String>()
        work("Choose what to extract", {
            if (names.isEmpty()) return@work toast("The archive is empty")
            val picked = BooleanArray(names.size) { true }
            AlertDialog.Builder(activity).setTitle(archive.name)
                .setMultiChoiceItems(names.toTypedArray(), picked) { _, i, on -> picked[i] = on }
                .setPositiveButton("Extract") { _, _ ->
                    val wanted = names.filterIndexed { i, _ -> picked[i] }.toSet()
                    val into = free(File(archive.parentFile, archive.nameWithoutExtension))
                    work("Extracted to ${into.name}") { Archives.extract(archive, into, wanted) }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }) { names = Archives.list(archive) }
    }

    // A game's saves are named after it, so they are renamed along with it
    private fun rename(file: File) = ask("Rename", file.name) { name ->
        val target = File(file.parentFile, name)
        if (target.exists()) return@ask toast("That name is already used")
        val game = file.parentFile?.name == "roms" && isGame(file)
        if (game && !name.endsWith("." + file.extension, true)) return@ask toast("Keep the .${file.extension} ending")
        val old = file.name
        if (!file.renameTo(target)) return@ask toast("Rename failed")
        if (game) {
            root.listFiles()?.filter { it.isFile && it.name.startsWith("$old.") }?.forEach {
                it.renameTo(File(root, name + it.name.removePrefix(old)))
            }
            moveGameData(old, name)
        }
        draw()
    }

    private fun moveGameData(old: String, new: String) {
        val library = activity.getSharedPreferences("library", 0)
        val edit = library.edit()
        listOf("title.", "fav.", "time.").forEach { prefix ->
            when (val value = library.all["$prefix$old"]) {
                is String -> edit.putString("$prefix$new", value)
                is Boolean -> edit.putBoolean("$prefix$new", value)
                is Long -> edit.putLong("$prefix$new", value)
            }
            edit.remove("$prefix$old")
        }
        edit.apply()
        val cheats = activity.getSharedPreferences("cheats", 0)
        val move = cheats.edit()
        cheats.getString("list.$old", null)?.let { move.putString("list.$new", it).remove("list.$old") }
        cheats.getString(old, null)?.let { move.putString(new, it).remove(old) }
        move.apply()
    }

    private fun paste() {
        val into = folder
        val sources = clipboard
        val move = cutting
        clipboard = listOf()
        work(if (move) "Moved" else "Copied") {
            sources.forEach { source ->
                require(!(into.canonicalPath + "/").startsWith(source.canonicalPath + "/")) { "Cannot put a folder inside itself" }
                if (move && source.parentFile == into) return@forEach
                val target = free(File(into, source.name))
                require(source.copyRecursively(target)) { "Copy failed" }
                if (move) source.deleteRecursively()
            }
        }
    }

    private fun ask(title: String, current: String, use: (String) -> Unit) {
        val input = EditText(activity).apply { setText(current) }
        AlertDialog.Builder(activity).setTitle(title).setView(input)
            .setPositiveButton("OK") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty() && '/' !in name && name != "." && name != "..") use(name)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirm(message: String, yes: () -> Unit) {
        AlertDialog.Builder(activity).setMessage(message)
            .setPositiveButton("Yes") { _, _ -> yes() }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
