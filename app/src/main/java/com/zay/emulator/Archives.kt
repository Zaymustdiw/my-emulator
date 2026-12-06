package com.zay.emulator

import android.content.Context
import android.os.Build
import com.github.junrar.Archive
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Archive and backup work. All of it should run off the UI thread. */
object Archives {
    // "backup" holds a folder permission that only makes sense on this install
    private fun preferenceNames(context: Context) = File(context.applicationInfo.dataDir, "shared_prefs").listFiles()
        .orEmpty().map { it.name.removeSuffix(".xml") }
        .filter { it.substringBefore('.') in listOf("settings", "cheats", "library", "layout", "savekeys", "gamepad", "stats", "meta") }
    private const val PREFS_ENTRY = "lumiere-preferences.json"

    fun isArchive(file: File) = file.extension.lowercase() in listOf("zip", "7z", "rar")

    // Refuses entries such as "../x" that would land outside the target folder
    private fun target(folder: File, name: String): File {
        val out = File(folder, name.replace('\\', '/'))
        require(out.canonicalPath.startsWith(folder.canonicalPath + File.separator)) { "Unsafe path in archive" }
        return out
    }

    private fun write(out: File, copy: (OutputStream) -> Unit) {
        out.parentFile?.mkdirs()
        out.outputStream().use(copy)
    }

    private fun sevenZip(archive: File): SevenZFile {
        require(Build.VERSION.SDK_INT >= 26) { "7z needs Android 8 or newer" }
        return SevenZFile(archive)
    }

    fun list(archive: File): List<String> = when (archive.extension.lowercase()) {
        "zip" -> ZipFile(archive).use { zip -> zip.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList() }
        "7z" -> sevenZip(archive).use { z -> z.entries.filter { !it.isDirectory }.map { it.name } }
        else -> Archive(archive).use { rar -> rar.fileHeaders.filter { !it.isDirectory }.map { it.fileName } }
    }

    fun extract(archive: File, folder: File, wanted: Set<String>) {
        folder.mkdirs()
        when (archive.extension.lowercase()) {
            "zip" -> ZipFile(archive).use { zip ->
                wanted.forEach { name ->
                    val entry = zip.getEntry(name)
                    write(target(folder, name)) { out -> zip.getInputStream(entry).use { it.copyTo(out) } }
                }
            }
            "7z" -> sevenZip(archive).use { z ->
                var entry = z.nextEntry
                val buffer = ByteArray(65536)
                while (entry != null) {
                    if (entry.name in wanted) write(target(folder, entry.name)) { out ->
                        while (true) {
                            val count = z.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                        }
                    }
                    entry = z.nextEntry
                }
            }
            else -> Archive(archive).use { rar ->
                rar.fileHeaders.filter { it.fileName in wanted }.forEach { header ->
                    write(target(folder, header.fileName)) { rar.extractFile(header, it) }
                }
            }
        }
    }

    private fun add(zip: ZipOutputStream, file: File, name: String) {
        if (file.isDirectory) file.listFiles()?.forEach { add(zip, it, "$name/${it.name}") }
        else {
            zip.putNextEntry(ZipEntry(name))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }

    fun compress(files: List<File>, out: File) {
        ZipOutputStream(out.outputStream()).use { zip -> files.forEach { add(zip, it, it.name) } }
    }

    /** Games, saves, states, cheats and settings in one zip. */
    fun backup(context: Context, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            context.filesDir.listFiles()?.forEach { add(zip, it, "files/${it.name}") }
            val all = JSONObject()
            preferenceNames(context).forEach { name ->
                val values = JSONArray()
                context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                    values.put(JSONObject().put("k", key).put("t", value!!.javaClass.simpleName).put("v", value))
                }
                all.put(name, values)
            }
            zip.putNextEntry(ZipEntry(PREFS_ENTRY))
            zip.write(all.toString().toByteArray())
            zip.closeEntry()
        }
    }

    /** Returns how many files were restored. Existing files with the same name are replaced. */
    fun restore(context: Context, input: InputStream): Int {
        var count = 0
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == PREFS_ENTRY) {
                    val all = JSONObject(zip.readBytes().decodeToString())
                    all.keys().asSequence().toList().filter { '/' !in it }.forEach { name ->
                        val values = all.optJSONArray(name) ?: return@forEach
                        val edit = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
                        for (i in 0 until values.length()) {
                            val o = values.getJSONObject(i)
                            val key = o.getString("k")
                            when (o.getString("t")) {
                                "Boolean" -> edit.putBoolean(key, o.getBoolean("v"))
                                "Long" -> edit.putLong(key, o.getLong("v"))
                                "Float" -> edit.putFloat(key, o.getDouble("v").toFloat())
                                "Integer" -> edit.putInt(key, o.getInt("v"))
                                else -> edit.putString(key, o.getString("v"))
                            }
                        }
                        edit.commit()
                    }
                } else if (entry.name.startsWith("files/") && !entry.isDirectory) {
                    write(target(context.filesDir, entry.name.removePrefix("files/"))) { zip.copyTo(it) }
                    count++
                }
            }
        }
        require(count > 0) { "This is not a Lumière backup" }
        return count
    }
}
