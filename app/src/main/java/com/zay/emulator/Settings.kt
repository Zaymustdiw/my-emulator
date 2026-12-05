package com.zay.emulator

import android.content.Context

/** One setting. [default] applies until the user picks another choice. */
class Opt(val key: String, val title: String, val choices: List<String>, val default: String = choices[0], val note: String = "")

private val ON_OFF = listOf("On", "Off")
private val OFF_ON = listOf("Off", "On")

val SECTIONS: List<Pair<String, List<Opt>>> = listOf(
    "Display" to listOf(
        Opt("filter", "Screen filter", listOf("Default", "Sharp", "LCD", "CRT"), note = "How the picture is drawn"),
        Opt("orientation", "Orientation", listOf("Auto", "Portrait", "Landscape"), note = "Rotate with the phone or lock it"),
        Opt("screenSize", "Game screen size (portrait only)", listOf("Small", "Medium", "Large"), "Medium", note = "Space given to the picture"),
        Opt("align", "Picture position", listOf("Center", "Top", "Bottom"), note = "Where the picture sits"),
        Opt("colors", "GBA colour correction", OFF_ON, note = "Colours closer to the original screen"),
        Opt("blend", "Frame blending", OFF_ON, note = "Reduces flicker in some games"),
        Opt("fullscreen", "Hide system bars", OFF_ON, note = "Hide status and navigation bars"),
        Opt("awake", "Keep screen on", ON_OFF, note = "Stop the display sleeping"),
    ),
    "Audio" to listOf(
        Opt("sound", "Game sound", ON_OFF, note = "Play game audio"),
        Opt("lowLatency", "Low latency audio", ON_OFF, note = "Less delay between action and sound"),
        Opt("lowPass", "Soften audio", OFF_ON, note = "Filter harsh high notes"),
        Opt("ffMute", "Mute while fast forwarding", OFF_ON, note = "Silence while speeding up"),
    ),
    "Controls" to listOf(
        Opt("haptics", "Vibration", ON_OFF, note = "Buzz on press"),
        Opt("hapticStrength", "Vibration strength", listOf("Light", "Strong"), note = "How firm the buzz feels"),
        Opt("glass", "Glass tint", listOf("Clear", "Accent", "Ice", "Smoke"), note = "Colour of the controls"),
        Opt("turbo", "Turbo A and B buttons", OFF_ON, note = "Extra auto-repeat buttons"),
        Opt("quick", "Quick save and load buttons", ON_OFF, note = "One-tap save and load in game"),
        Opt("opacity", "Button opacity", listOf("100%", "75%", "50%", "25%"), note = "How solid the controls look"),
        Opt("padSize", "Button size", listOf("Small", "Normal", "Large"), "Normal", note = "Scale of all controls"),
        Opt("padColor", "Pressed button colour", listOf("Accent", "White", "Red", "Blue", "Green"), note = "Glow when pressed"),
        Opt("swapAB", "Swap A and B", OFF_ON, note = "Exchange their positions"),
        Opt("mirror", "Left-handed layout", OFF_ON, note = "Mirror the whole layout"),
        Opt("shoulders", "Show L and R", ON_OFF, note = "Show the shoulder buttons"),
        Opt("diagonals", "D-pad diagonals", ON_OFF, note = "Press two directions at once"),
        Opt("deadZone", "D-pad dead zone", listOf("Small", "Medium", "Large"), "Medium", note = "Inactive area at the centre"),
        Opt("labels", "Button labels", ON_OFF, note = "Letters on the buttons"),
    ),
    "Gameplay" to listOf(
        Opt("ffSpeed", "Fast forward speed", listOf("2x", "3x", "4x", "6x", "8x"), note = "Speed used by the speed button"),
        Opt("autoSave", "Auto save state on exit", OFF_ON, note = "Uses its own slot"),
        Opt("autoLoad", "Resume from auto save", OFF_ON, note = "Continue where you left off"),
        Opt("confirmExit", "Confirm before exit", OFF_ON, note = "Ask before leaving a game"),
        Opt("skipBios", "Skip boot logo", ON_OFF, note = "Go straight to the game"),
    ),
    "Performance" to listOf(
        Opt("frameskip", "Frame skip", listOf("0", "1", "2", "3"), note = "Higher helps slow phones"),
        Opt("duplicates", "Skip duplicate frames", OFF_ON, note = "Save power on still scenes"),
        Opt("idle", "Idle loop optimisation", listOf("Remove Known", "Detect and Remove", "Don't Remove"), note = "Reduce wasted processor work"),
    ),
    "Appearance" to listOf(
        Opt("accent", "Accent colour", listOf("Aqua", "Violet", "Coral", "Rose", "Sky"), note = "Highlight colour"),
        Opt("black", "Pure black background", OFF_ON, note = "Best on OLED screens"),
        Opt("animations", "Menu animations", ON_OFF, note = "Motion and light effects"),
        Opt("sort", "Sort games by", listOf("Recently played", "Name"), note = "Order of your library"),
        Opt("cards", "Game card size", listOf("Comfortable", "Compact"), note = "Spacing in the library"),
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
