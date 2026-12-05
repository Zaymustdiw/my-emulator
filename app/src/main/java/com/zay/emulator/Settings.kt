package com.zay.emulator

import android.content.Context

/** One setting. [default] applies until the user picks another choice. */
class Opt(val key: String, val title: String, val choices: List<String>, val default: String = choices[0], val note: String = "")

private val ON_OFF = listOf("On", "Off")
private val OFF_ON = listOf("Off", "On")

val SECTIONS: List<Pair<String, List<Opt>>> = listOf(
    "Display" to listOf(
        Opt("filter", "Screen filter", listOf("Default", "Sharp", "LCD", "CRT")),
        Opt("orientation", "Orientation", listOf("Auto", "Portrait", "Landscape")),
        Opt("screenSize", "Game screen size (portrait only)", listOf("Small", "Medium", "Large"), "Medium"),
        Opt("align", "Picture position", listOf("Center", "Top", "Bottom")),
        Opt("colors", "GBA colour correction", OFF_ON),
        Opt("blend", "Frame blending", OFF_ON, note = "Reduces flicker in some games"),
        Opt("fullscreen", "Hide system bars", OFF_ON),
        Opt("awake", "Keep screen on", ON_OFF),
    ),
    "Audio" to listOf(
        Opt("sound", "Game sound", ON_OFF),
        Opt("lowLatency", "Low latency audio", ON_OFF),
        Opt("lowPass", "Soften audio", OFF_ON),
        Opt("ffMute", "Mute while fast forwarding", OFF_ON),
    ),
    "Controls" to listOf(
        Opt("haptics", "Vibration", ON_OFF),
        Opt("hapticStrength", "Vibration strength", listOf("Light", "Strong")),
        Opt("glass", "Glass tint", listOf("Clear", "Accent", "Ice", "Smoke")),
        Opt("turbo", "Turbo A and B buttons", OFF_ON),
        Opt("quick", "Quick save and load buttons", ON_OFF),
        Opt("opacity", "Button opacity", listOf("100%", "75%", "50%", "25%")),
        Opt("padSize", "Button size", listOf("Small", "Normal", "Large"), "Normal"),
        Opt("padColor", "Pressed button colour", listOf("Accent", "White", "Red", "Blue", "Green")),
        Opt("swapAB", "Swap A and B", OFF_ON),
        Opt("mirror", "Left-handed layout", OFF_ON),
        Opt("shoulders", "Show L and R", ON_OFF),
        Opt("diagonals", "D-pad diagonals", ON_OFF),
        Opt("deadZone", "D-pad dead zone", listOf("Small", "Medium", "Large"), "Medium"),
        Opt("labels", "Button labels", ON_OFF),
    ),
    "Gameplay" to listOf(
        Opt("ffSpeed", "Fast forward speed", listOf("2x", "3x", "4x", "6x", "8x")),
        Opt("autoSave", "Auto save state on exit", OFF_ON, note = "Uses its own slot"),
        Opt("autoLoad", "Resume from auto save", OFF_ON),
        Opt("confirmExit", "Confirm before exit", OFF_ON),
        Opt("skipBios", "Skip boot logo", ON_OFF),
    ),
    "Performance" to listOf(
        Opt("frameskip", "Frame skip", listOf("0", "1", "2", "3")),
        Opt("duplicates", "Skip duplicate frames", OFF_ON),
        Opt("idle", "Idle loop optimisation", listOf("Remove Known", "Detect and Remove", "Don't Remove")),
    ),
    "Appearance" to listOf(
        Opt("accent", "Accent colour", listOf("Aqua", "Violet", "Coral", "Rose", "Sky")),
        Opt("black", "Pure black background", OFF_ON),
        Opt("animations", "Menu animations", ON_OFF),
        Opt("sort", "Sort games by", listOf("Recently played", "Name")),
        Opt("cards", "Game card size", listOf("Comfortable", "Compact")),
    ),
)

private val ALL = SECTIONS.flatMap { it.second }.associateBy { it.key }

fun Context.prefs() = getSharedPreferences("settings", Context.MODE_PRIVATE)

fun Context.setting(key: String): String {
    val opt = ALL.getValue(key)
    // Version 3 stored vibration as a true/false value
    val stored = prefs().all[key]
    if (stored is Boolean) return if (stored) "On" else "Off"
    return (stored as? String)?.takeIf { it in opt.choices } ?: opt.default
}

fun Context.on(key: String) = setting(key) == "On"
