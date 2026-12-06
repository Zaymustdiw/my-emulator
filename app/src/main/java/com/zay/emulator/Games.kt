package com.zay.emulator

/** The kinds of game Lumiere can run. */
object Games {
    val EXTENSIONS = listOf("gba", "nds")
    fun isGame(name: String) = EXTENSIONS.any { name.endsWith(".$it", true) }
    fun isDs(name: String) = name.endsWith(".nds", true)
    fun system(name: String) = if (isDs(name)) "DS" else "GBA"
}
