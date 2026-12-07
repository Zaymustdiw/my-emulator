package com.zay.emulator

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** A folder the user keeps games in. New .gba, .nds and .zip files in it are added to the library. */
object GameFolder {
    private fun prefs(context: Context) = context.getSharedPreferences("gamefolder", Context.MODE_PRIVATE)

    fun folder(context: Context): Uri? = prefs(context).getString("folder", null)?.let(Uri::parse)

    fun setFolder(context: Context, uri: Uri?) {
        prefs(context).edit().clear().putString("folder", uri?.toString()).apply()
    }

    /** Lets removed games be picked up again on the next scan. */
    fun forget(context: Context) = prefs(context).edit().remove("seen").apply()

    /** Returns how many games were added, or null if the folder could not be read. */
    @Synchronized
    fun scan(context: Context): Int? {
        val tree = folder(context) ?: return 0
        val roms = File(context.filesDir, "roms").apply { mkdirs() }
        // Files already handled are remembered, so a removed game stays removed
        val seen = prefs(context).getStringSet("seen", emptySet())!!.toMutableSet()
        var added = 0
        fun walk(id: String, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
            val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
            context.contentResolver.query(children, columns, null, null, null)!!.use {
                while (it.moveToNext()) {
                    val child = it.getString(0)
                    val name = it.getString(1) ?: continue
                    if (it.getString(2) == Document.MIME_TYPE_DIR) {
                        if (depth < 3) runCatching { walk(child, depth + 1) }
                        continue
                    }
                    if (!Games.isGame(name) && !name.endsWith(".zip", true)) continue
                    // Disc images over the size of a PSP disc belong to other consoles, so they are not copied in
                    if (Games.isPsp(name) && it.getLong(3) > 1_900_000_000L) continue
                    val mark = "$child:${it.getLong(3)}"
                    if (mark in seen) continue
                    runCatching {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, child)
                        context.contentResolver.openInputStream(uri)!!.use { input ->
                            if (add(roms, name, input)) added++
                        }
                        seen.add(mark)
                    }
                }
            }
        }
        val ok = runCatching { walk(DocumentsContract.getTreeDocumentId(tree), 0) }.isSuccess
        prefs(context).edit().putStringSet("seen", seen).apply()
        return if (ok) added else null
    }

    /** Copies one game in. An existing game is never overwritten, so its saves stay matched. */
    private fun add(roms: File, name: String, input: InputStream): Boolean {
        var source = input
        var title = File(name).name
        if (name.endsWith(".zip", true)) {
            val zip = ZipInputStream(input)
            var entry = zip.nextEntry
            while (entry != null && !Games.isGame(entry.name)) entry = zip.nextEntry
            if (entry == null) return false
            title = File(entry.name).name
            source = zip
        }
        val ext = title.substringAfterLast('.').lowercase()
        val target = File(roms, title.dropLast(ext.length) + ext)
        if (target.exists()) return false
        val part = File(roms.parentFile, "import.part")
        part.outputStream().use { source.copyTo(it) }
        return part.renameTo(target)
    }
}
