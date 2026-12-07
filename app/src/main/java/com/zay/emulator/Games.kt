package com.zay.emulator

/** The kinds of game Lumiere can run. */
object Games {
    val EXTENSIONS = listOf("gba", "nds", "iso", "cso", "pbp")
    fun isGame(name: String) = EXTENSIONS.any { name.endsWith(".$it", true) }
    fun isDs(name: String) = name.endsWith(".nds", true)
    fun isPsp(name: String) = listOf("iso", "cso", "pbp").any { name.endsWith(".$it", true) }
    fun system(name: String) = if (isPsp(name)) "PSP" else if (isDs(name)) "DS" else "GBA"
}
