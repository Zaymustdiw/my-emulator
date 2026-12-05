package com.zay.emulator

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Cheat(var title: String, var code: String, var enabled: Boolean, var folder: String = "General",
            var source: String = "", var type: String = "Auto-Detect")

/** Cheats are stored per game. */
class CheatStore(context: Context, private val game: String) {
    private val prefs = context.getSharedPreferences("cheats", Context.MODE_PRIVATE)

    fun load(): MutableList<Cheat> {
        val json = prefs.getString("list.$game", null)
        if (json == null) {
            // Carry over the single cheat saved by earlier versions
            val old = prefs.getString(game, "").orEmpty()
            return if (old.isEmpty()) mutableListOf() else mutableListOf(Cheat("My cheat", old, true))
        }
        return runCatching {
            val array = JSONArray(json)
            MutableList(array.length()) {
                val o = array.getJSONObject(it)
                Cheat(o.getString("title"), o.getString("code"), o.getBoolean("on"), o.optString("folder", "General"),
                    o.optString("source"), o.optString("type", "Auto-Detect"))
            }
        }.getOrDefault(mutableListOf())
    }

    fun save(cheats: List<Cheat>) {
        val array = JSONArray()
        cheats.forEach { array.put(JSONObject().put("title", it.title).put("code", it.code).put("on", it.enabled).put("folder", it.folder).put("source", it.source).put("type", it.type)) }
        prefs.edit().putString("list.$game", array.toString()).apply()
    }

    companion object {
        /** Returns the code type, or null when the lines are not a supported format. */
        fun format(code: String): String? {
            val lines = code.lines().map { it.replace("+", " ").trim() }.filter { it.isNotEmpty() }
            val parts = lines.joinToString(" ").split(Regex("\\s+"))
            if (lines.isEmpty() || parts.size % 2 != 0) return null
            val pairs = parts.chunked(2)
            val hex = Regex("[0-9A-Fa-f]+")
            if (pairs.any { !hex.matches(it[0]) || !hex.matches(it[1]) || it[0].length != 8 }) return null
            return when {
                pairs.all { it[1].length == 4 } -> "CodeBreaker"
                pairs.all { it[1].length == 8 } -> "GameShark / Action Replay"
                else -> null
            }
        }

        val TYPES = listOf("Auto-Detect", "CodeBreaker / Raw 16", "GameShark / AR Raw", "Raw Address (ADDR:VAL)")

        /** Turns typed lines into the form the core accepts, or null if they do not match [type]. */
        fun convert(text: String, type: String): String? {
            val raw = type == TYPES[3] || (type == TYPES[0] && ':' in text)
            if (raw) return fromAddresses(text)
            val found = format(text) ?: return null
            if (type == TYPES[1] && found != "CodeBreaker") return null
            if (type == TYPES[2] && found == "CodeBreaker") return null
            return normalise(text)
        }

        // The core cannot read ADDR:VAL itself, so write each line as CodeBreaker memory writes
        private fun fromAddresses(text: String): String? {
            val pattern = Regex("(0[0-9A-Fa-f]{7}):([0-9A-Fa-f]{2}|[0-9A-Fa-f]{4}|[0-9A-Fa-f]{8})")
            val out = mutableListOf<String>()
            for (line in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
                val match = pattern.matchEntire(line) ?: return null
                val address = match.groupValues[1].toInt(16)
                val value = match.groupValues[2]
                when (value.length) {
                    2 -> out.add("3%07X+00%s".format(address, value))
                    4 -> if (address % 2 != 0) return null else out.add("8%07X+%s".format(address, value))
                    else -> if (address % 2 != 0) return null else {
                        out.add("8%07X+%s".format(address, value.substring(4)))
                        out.add("8%07X+%s".format(address + 2, value.substring(0, 4)))
                    }
                }
            }
            return out.takeIf { it.isNotEmpty() }?.joinToString("+")?.uppercase()
        }

        /** The core expects one string with the lines joined by "+". */
        fun normalise(code: String) = code.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("+")
    }
}
