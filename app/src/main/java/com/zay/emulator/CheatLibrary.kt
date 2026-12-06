package com.zay.emulator

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** One cheat from the library. */
class LibraryCheat(val title: String, val code: String)

/**
 * Finds ready-made cheats in the libretro cheat database on GitHub. Only the game's name is used to look them up.
 * Nothing is switched on automatically, because a code for another version of a game can crash it.
 */
object CheatLibrary {
    private const val BASE = "https://raw.githubusercontent.com/libretro/libretro-database/master/cht"
    private const val INDEX = "https://api.github.com/repos/libretro/libretro-database/git/trees/master:cht/"
    private val SUFFIX = Regex("\\s*\\((code ?breaker|gameshark|diff)\\)$", RegexOption.IGNORE_CASE)

    fun system(rom: String) = if (Games.isDs(rom)) "Nintendo - Nintendo DS" else "Nintendo - Game Boy Advance"

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    /** Letters and digits only. Unlike key this keeps the region and version tags, because cheats differ between them. */
    private fun key(text: String) = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase().replace(Regex("[^a-z0-9]"), "")

    /** The game's name as the files are named, without the .cht and the code-device note. */
    fun baseName(file: String) = file.removeSuffix(".cht").replace(SUFFIX, "")

    /** Files for exactly this game, then (as a second list) the same title in other regions or versions. */
    fun candidates(files: List<String>, name: String): Pair<List<String>, List<String>> {
        val wanted = key(name)
        val exact = files.filter { key(baseName(it)) == wanted }
        val title = key(name.substringBefore(" ("))
        val similar = files.filter { it !in exact && key(baseName(it).substringBefore(" (")) == title }
        return exact to similar.sortedBy { it.length }.take(20)
    }

    /** Files whose name holds every word of [query]. */
    fun search(files: List<String>, query: String): List<String> {
        val words = query.split(Regex("[^A-Za-z0-9]+")).map { key(it) }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return files.filter { file -> val plain = key(file.removeSuffix(".cht")); words.all { it in plain } }
            .sortedBy { it.length }.take(30)
    }

    /** Reads the cheat entries of a .cht file. Entries without a code, or in a format the game cannot take, are left out. */
    fun parse(text: String): List<LibraryCheat> {
        val titles = HashMap<Int, String>()
        val codes = HashMap<Int, String>()
        val line = Regex("^cheat(\\d+)_(desc|code)\\s*=\\s*\"(.*)\"\\s*$")
        text.lineSequence().forEach {
            val match = line.matchEntire(it.trim()) ?: return@forEach
            val index = match.groupValues[1].toInt()
            if (match.groupValues[2] == "desc") titles[index] = match.groupValues[3] else codes[index] = match.groupValues[3]
        }
        return codes.keys.sorted().mapNotNull { i ->
            val code = CheatStore.normalise(codes.getValue(i).replace(Regex("\\s+"), "+"))
            if (code.isEmpty() || CheatStore.format(code) == null) null
            else LibraryCheat(titles[i]?.ifBlank { null } ?: "Cheat ${i + 1}", code)
        }
    }

    /** The list of cheat files for a system, kept for a month. Throws when offline and nothing is stored. */
    fun files(context: Context, rom: String): List<String> {
        val system = system(rom)
        val cache = File(context.cacheDir, "cht-index-${system.substringAfterLast(' ')}.txt")
        if (cache.exists() && System.currentTimeMillis() - cache.lastModified() < 30L * 86_400_000) return cache.readLines()
        return runCatching {
            val tree = JSONObject(GameInfo.download(INDEX + encode(system)).decodeToString()).getJSONArray("tree")
            val names = (0 until tree.length()).map { tree.getJSONObject(it).getString("path") }.filter { it.endsWith(".cht") }
            check(names.isNotEmpty()) { "Empty list" }
            cache.writeText(names.joinToString("\n"))
            names
        }.getOrElse { if (cache.exists()) cache.readLines() else throw it }
    }

    fun download(rom: String, file: String): List<LibraryCheat> =
        parse(GameInfo.download("$BASE/${encode(system(rom))}/${encode(file)}").decodeToString())
}
