package com.zay.emulator

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Cheat(var title: String, var code: String, var enabled: Boolean)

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
                Cheat(o.getString("title"), o.getString("code"), o.getBoolean("on"))
            }
        }.getOrDefault(mutableListOf())
    }

    fun save(cheats: List<Cheat>) {
        val array = JSONArray()
        cheats.forEach { array.put(JSONObject().put("title", it.title).put("code", it.code).put("on", it.enabled)) }
        prefs.edit().putString("list.$game", array.toString()).apply()
    }

    companion object {
        /** The core expects one string with the lines joined by "+". */
        fun normalise(code: String) = code.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("+")
    }
}
