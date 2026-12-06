package com.zay.emulator

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Replacing a game's save with another one, for example a finished save downloaded from the internet.
 * Every change keeps a copy of what it replaces, so nothing is lost by trying a save.
 */
object SaveFiles {
    private const val FOOTER = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:"
    private val GBA_SIZES = setOf(512, 8192, 32768, 65536, 131072)
    private val SAVE_EXTENSIONS = listOf("sav", "srm", "dsv", "sa1", "sa2", "fla", "eep")
    const val LIMIT = 8 * 1024 * 1024
    private const val KEEP = 15

    fun file(root: File, game: String) = File(root, "$game.srm")

    private fun folder(root: File, game: String) = File(root, "savebackups/$game")

    /** Reads a save from a file or a .zip that holds one. */
    fun read(name: String, input: InputStream): Pair<String, ByteArray> {
        if (!name.endsWith(".zip", true)) return name to limited(input)
        ZipInputStream(input).use { zip ->
            var first: Pair<String, ByteArray>? = null
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val entryName = File(entry.name).name
                val data = limited(zip)
                if (entryName.substringAfterLast('.', "").lowercase() in SAVE_EXTENSIONS) return entryName to data
                if (first == null) first = entryName to data
            }
            return first ?: throw IllegalArgumentException("The zip is empty")
        }
    }

    private fun limited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(65536)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            require(out.size() <= LIMIT) { "That file is too big to be a save" }
        }
        return out.toByteArray()
    }

    /** DeSmuME's .dsv files add a text footer to the real save, which has to come off. */
    fun raw(data: ByteArray): ByteArray {
        val marker = FOOTER.toByteArray(Charsets.ISO_8859_1)
        for (start in data.size - marker.size downTo maxOf(0, data.size - 400)) {
            if (marker.indices.all { data[start + it] == marker[it] }) return data.copyOf(start)
        }
        return data
    }

    private fun readable(size: Int) = if (size >= 1024) "${size / 1024} KB" else "$size B"

    /** A warning when the size is not one the game type normally uses, otherwise null. */
    fun sizeNote(size: Int, ds: Boolean): String? {
        if (size == 0) return "The file is empty."
        return if (ds) {
            if (size < 512 || size > LIMIT || size and (size - 1) != 0)
                "A DS save is normally a power of two between 512 B and 8 MB. This one is ${readable(size)}."
            else null
        } else if (size !in GBA_SIZES) "A GBA save is normally 512 B, 8 KB, 32 KB, 64 KB or 128 KB. This one is ${readable(size)}." else null
    }

    /** Backups of a game's save, newest first. The name of each is the time it was taken. */
    fun backups(root: File, game: String): List<File> =
        folder(root, game).listFiles { f -> f.extension == "srm" }.orEmpty().sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0L }

    fun snapshot(root: File, game: String, now: Long = System.currentTimeMillis()): File? {
        val current = file(root, game)
        if (!current.exists()) return null
        val dir = folder(root, game).apply { mkdirs() }
        val copy = File(dir, "$now.srm")
        current.copyTo(copy, overwrite = true)
        backups(root, game).drop(KEEP).forEach {
            it.delete()
            File(dir, it.nameWithoutExtension + ".auto").delete()
        }
        return copy
    }

    /**
     * The game's automatic resume state holds the old progress and would be loaded over the new save,
     * so it is put aside too.
     */
    private fun retireAuto(root: File, game: String, now: Long) {
        val auto = File(root, "$game.auto")
        if (!auto.exists()) return
        folder(root, game).mkdirs()
        if (!auto.renameTo(File(folder(root, game), "$now.auto"))) auto.delete()
    }

    fun apply(root: File, game: String, data: ByteArray, now: Long = System.currentTimeMillis()) {
        snapshot(root, game, now)
        retireAuto(root, game, now)
        val target = file(root, game)
        val part = File(root, "$game.srm.part")
        part.writeBytes(data)
        if (!part.renameTo(target)) {
            target.delete()
            check(part.renameTo(target)) { "Could not write the save" }
        }
    }

    fun clear(root: File, game: String, now: Long = System.currentTimeMillis()) {
        snapshot(root, game, now)
        retireAuto(root, game, now)
        file(root, game).delete()
    }

    fun restore(root: File, game: String, backup: File, now: Long = System.currentTimeMillis()) =
        apply(root, game, backup.readBytes(), now)
}
