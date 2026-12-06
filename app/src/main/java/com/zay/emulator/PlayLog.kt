package com.zay.emulator

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** When games were played, kept on the device for the statistics page. */
object PlayLog {
    private const val KEEP = 200

    private fun prefs(context: Context) = context.getSharedPreferences("stats", Context.MODE_PRIVATE)

    fun key(time: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))

    /** Splits a session at midnight, so each day gets its own share in seconds. */
    fun split(end: Long, seconds: Long): Map<String, Long> {
        val result = LinkedHashMap<String, Long>()
        var to = end
        var left = seconds
        while (left > 0) {
            val midnight = Calendar.getInstance().apply {
                timeInMillis = to - 1
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val part = minOf(left, maxOf(1L, (to - midnight) / 1000))
            result[key(midnight)] = (result[key(midnight)] ?: 0L) + part
            left -= part
            to = midnight
        }
        return result
    }

    fun launched(context: Context, rom: String) {
        val lines = listOf("${System.currentTimeMillis()}|$rom") + history(context).map { "${it.first}|${it.second}" }
        prefs(context).edit().putString("launches", lines.take(KEEP).joinToString("\n")).apply()
    }

    /** Newest first. */
    fun history(context: Context): List<Pair<Long, String>> =
        prefs(context).getString("launches", "")!!.lines().mapNotNull {
            val time = it.substringBefore('|').toLongOrNull() ?: return@mapNotNull null
            time to it.substringAfter('|')
        }

    fun played(context: Context, seconds: Long) {
        val edit = prefs(context).edit()
        split(System.currentTimeMillis(), seconds).forEach { (day, part) ->
            edit.putLong("day.$day", prefs(context).getLong("day.$day", 0) + part)
        }
        edit.apply()
    }

    /** Seconds for each of the last [count] days, oldest first. */
    fun days(context: Context, count: Int): List<Pair<Long, Long>> = (count - 1 downTo 0).map { back ->
        val time = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 12); add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis
        time to prefs(context).getLong("day.${key(time)}", 0)
    }

    fun length(seconds: Long): String {
        val minutes = seconds / 60
        return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
    }
}
