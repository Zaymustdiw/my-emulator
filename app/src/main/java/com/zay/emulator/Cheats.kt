package com.zay.emulator

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Cheat(var title: String, var code: String, var enabled: Boolean, var folder: String = "General")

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
                Cheat(o.getString("title"), o.getString("code"), o.getBoolean("on"), o.optString("folder", "General"))
            }
        }.getOrDefault(mutableListOf())
    }

    fun save(cheats: List<Cheat>) {
        val array = JSONArray()
        cheats.forEach { array.put(JSONObject().put("title", it.title).put("code", it.code).put("on", it.enabled).put("folder", it.folder)) }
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

        /** The core expects one string with the lines joined by "+". */
        fun normalise(code: String) = code.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("+")
    }
}
