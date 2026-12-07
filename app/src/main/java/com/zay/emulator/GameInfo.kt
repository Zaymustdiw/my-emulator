package com.zay.emulator

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.zip.CRC32

/** Reads the libretro database text files. */
object Dat {
    private val CRC = Regex("\\bcrc ([0-9A-Fa-f]{8})")

    private fun quoted(line: String) = line.substringAfter('"').substringBeforeLast('"')

    /** Maps a ROM checksum to the value of [field] in the entry that lists it. */
    fun read(lines: Sequence<String>, field: String): Map<String, String> {
        val result = HashMap<String, String>()
        var value: String? = null
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("game (")) value = null
            else if (value == null && line.startsWith("$field \"")) value = quoted(line)
            else if (line.startsWith("rom (")) {
                val crc = CRC.find(line)?.groupValues?.get(1) ?: continue
                value?.let { result[crc.uppercase()] = it }
            }
        }
        return result
    }

    /** A title reduced to letters and digits, without region tags, so names can be compared. */
    fun plain(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), "")
        .lowercase()
        .replace(Regex("\\bversion\\b"), "")
        .replace(Regex("[^a-z0-9]"), "")
}

class Info(val name: String, val developer: String, val genre: String, val year: String, val about: String)

/** Looks up covers and details online. Only a game's name is sent, and the ROM never leaves the device. */
object GameInfo {
    private const val DATA = "https://raw.githubusercontent.com/libretro/libretro-database/master/metadat"
    private fun system(rom: String) = if (Games.isDs(rom)) "Nintendo - Nintendo DS" else "Nintendo - Game Boy Advance"

    private fun prefs(context: Context) = context.getSharedPreferences("meta", Context.MODE_PRIVATE)

    fun box(context: Context, rom: String) = File(context.filesDir, "$rom.box.png")

    fun tried(context: Context, rom: String) = prefs(context).contains(rom)

    fun get(context: Context, rom: String): Info? {
        val o = prefs(context).getString(rom, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        if (o.optString("name").isEmpty()) return null
        return Info(o.optString("name"), o.optString("developer"), o.optString("genre"), o.optString("year"), o.optString("about"))
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    fun download(address: String): ByteArray {
        val link = URL(address).openConnection() as HttpURLConnection
        link.connectTimeout = 10_000
        link.readTimeout = 20_000
        link.setRequestProperty("User-Agent", "Lumiere emulator (https://github.com/Zaymustdiw/my-emulator)")
        try {
            check(link.responseCode == 200) { "HTTP ${link.responseCode}" }
            return link.inputStream.use { it.readBytes() }
        } finally {
            link.disconnect()
        }
    }

    /** Database files are kept for a month. */
    private fun table(context: Context, rom: String, folder: String, field: String): Map<String, String> {
        val system = system(rom)
        val file = File(context.cacheDir, "$folder-${system.substringAfterLast(' ')}.dat")
        if (!file.exists() || System.currentTimeMillis() - file.lastModified() > 30L * 86_400_000) {
            val part = File(context.cacheDir, "$folder.part")
            part.writeBytes(download("$DATA/$folder/${encode(system)}.dat"))
            part.renameTo(file)
        }
        return file.useLines { Dat.read(it, field) }
    }

    private fun checksum(rom: File): String {
        val crc = CRC32()
        rom.inputStream().use {
            val buffer = ByteArray(65536)
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                crc.update(buffer, 0, read)
            }
        }
        return "%08X".format(crc.value)
    }

    private fun describe(title: String): String = runCatching {
        val search = JSONObject(download("https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&srlimit=3&srsearch=" +
            encode("$title video game")).decodeToString()).getJSONObject("query").getJSONArray("search")
        val wanted = Dat.plain(title)
        // Only an article with the same name is accepted, so a wrong game is not described
        val page = (0 until search.length()).map { search.getJSONObject(it).getString("title") }
            .firstOrNull { Dat.plain(it) == wanted } ?: return ""
        val summary = JSONObject(download("https://en.wikipedia.org/api/rest_v1/page/summary/" +
            encode(page.replace(' ', '_'))).decodeToString()).getString("extract")
        if (summary.contains("game", true)) summary else ""
    }.getOrDefault("")

    /**
     * Finds a game by checksum, or by [search] / file name. Returns false if nothing matched.
     * Throws when the network fails, so the game is tried again later.
     */
    @Synchronized
    fun fetch(context: Context, rom: File, title: String, search: String? = null): Boolean {
        // PSP discs are too large to check, and their covers are not in the database used here
        if (Games.isPsp(rom.name)) {
            if (search == null) prefs(context).edit().putString(rom.name, "{}").apply()
            return false
        }
        val names = table(context, rom.name, "no-intro", "name")
        var crc = if (search == null) checksum(rom).takeIf { it in names } else null
        if (crc == null) {
            val wanted = listOfNotNull(search, if (search == null) title else null).map { Dat.plain(it) }
            crc = names.entries.filter { Dat.plain(it.value) in wanted }
                .minByOrNull { (if ("USA" in it.value) "0" else "1") + it.value.length.toString().padStart(4, '0') + it.value }?.key
        }
        if (crc == null) {
            if (search == null) prefs(context).edit().putString(rom.name, "{}").apply()
            return false
        }
        val name = names.getValue(crc)
        fun detail(folder: String) = runCatching { table(context, rom.name, folder, folder)[crc] }.getOrNull().orEmpty()
        val short = name.substringBefore(" (").replace(" - ", " ").removeSuffix(" Version")
        val info = JSONObject().put("name", name).put("developer", detail("developer")).put("genre", detail("genre"))
            .put("year", detail("releaseyear")).put("about", describe(short))
        val file = encode(name.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")) + ".png"
        runCatching { download("https://thumbnails.libretro.com/${encode(system(rom.name))}/Named_Boxarts/$file") }
            .recoverCatching { download("https://raw.githubusercontent.com/libretro-thumbnails/${system(rom.name).replace(" ", "_")}/master/Named_Boxarts/$file") }
            .onSuccess { box(context, rom.name).writeBytes(it) }
        prefs(context).edit().putString(rom.name, info.toString()).apply()
        return true
    }
}
