package com.zay.emulator

import android.content.Context
import java.io.File

class Trophy(val id: String, val title: String, val detail: String, val stat: String, val goal: Long)

/** Lumière's own trophies, earned by using the app. Progress is kept on the device. */
object Trophies {
    val ALL = listOf(
        Trophy("first", "First light", "Play a game", "sessions", 1),
        Trophy("regular", "Regular", "Start 25 play sessions", "sessions", 25),
        Trophy("devoted", "Devoted", "Start 100 play sessions", "sessions", 100),
        Trophy("hour", "One hour in", "Play for 1 hour in total", "minutes", 60),
        Trophy("ten", "Long haul", "Play for 10 hours in total", "minutes", 600),
        Trophy("fifty", "Marathon", "Play for 50 hours in total", "minutes", 3000),
        Trophy("shelf", "Shelf started", "Have 3 games in your library", "games", 3),
        Trophy("collector", "Collector", "Have 10 games in your library", "games", 10),
        Trophy("saver", "Safe keeping", "Save a state", "saves", 1),
        Trophy("hoarder", "Checkpoint keeper", "Save 50 states", "saves", 50),
        Trophy("again", "Second chance", "Load a state", "loads", 1),
        Trophy("fast", "Quickened", "Use fast forward", "fast", 1),
        Trophy("rewind", "Turn back time", "Use rewind", "rewinds", 1),
        Trophy("shot", "Snapshot", "Take a screenshot", "shots", 1),
        Trophy("cheat", "Bending rules", "Turn on a cheat", "cheats", 1),
    )

    private fun stats(context: Context) = context.getSharedPreferences("stats", Context.MODE_PRIVATE)

    fun count(context: Context, stat: String) {
        stats(context).edit().putLong(stat, stats(context).getLong(stat, 0) + 1).apply()
    }

    fun value(context: Context, stat: String): Long = when (stat) {
        "minutes" -> context.getSharedPreferences("library", Context.MODE_PRIVATE).all
            .filterKeys { it.startsWith("time.") }.values.sumOf { (it as? Long) ?: 0L } / 60
        "games" -> File(context.filesDir, "roms").list()?.size?.toLong() ?: 0L
        else -> stats(context).getLong(stat, 0)
    }

    fun unlocked(context: Context, trophy: Trophy) = stats(context).getBoolean("got.${trophy.id}", false)

    /** Records newly earned trophies and returns them. Once earned, a trophy stays. */
    fun check(context: Context): List<Trophy> {
        val earned = ALL.filter { !unlocked(context, it) && value(context, it.stat) >= it.goal }
        val edit = stats(context).edit()
        earned.forEach { edit.putBoolean("got.${it.id}", true) }
        edit.apply()
        return earned
    }
}
