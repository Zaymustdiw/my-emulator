package com.zay.emulator

import android.content.Context

/** One setting. [default] applies until the user picks another choice. */
class Opt(val key: String, val title: String, val choices: List<String>, val default: String = choices[0], val note: String = "", val slider: Boolean = false)

val SPEEDS = listOf("2x", "3x", "4x", "6x", "8x", "12x", "16x", "Max")
/** "Max" asks for far more frames than a phone can make, so it runs as fast as the phone allows. */
const val MAX_SPEED = 64
fun speedOf(text: String) = text.removeSuffix("x").toIntOrNull() ?: MAX_SPEED
fun speedName(value: Int) = if (value >= MAX_SPEED) "Max" else "${value}x"
val DS_LAYOUTS = listOf("Side by side", "Stacked", "Big top", "Big bottom", "Top only", "Bottom only")
val COMBOS = listOf("Off", "A+B", "L+A", "R+A", "L+R", "Soft reset")
val FILTERS = listOf("Default", "Sharp", "LCD", "CRT", "Smooth upscale", "Upscale plus")

private val ON_OFF = listOf("On", "Off")
private val OFF_ON = listOf("Off", "On")

val SECTIONS: List<Pair<String, List<Opt>>> = listOf(
    "Display" to listOf(
        Opt("filter", "Screen filter", FILTERS, note = "How the picture is drawn"),
        Opt("orientation", "Orientation", listOf("Auto", "Portrait", "Landscape"), note = "Rotate with the phone or lock it"),
        Opt("screenScale", "Screen size (portrait)", listOf("70%", "85%", "100%", "115%", "130%", "150%"), "100%",
            note = "Space given to the picture", slider = true),
        Opt("landSize", "Screen size (landscape)", listOf("50%", "60%", "70%", "80%", "90%", "100%"), "100%",
            note = "Smaller leaves room for the controls beside the picture", slider = true),
        Opt("fps", "Show frame rate", OFF_ON, note = "Counter in the corner while playing"),
        Opt("fpsPosition", "Frame rate position", listOf("Top left", "Top centre", "Top right"), note = "Where the counter sits"),
        Opt("fpsBackdrop", "Frame rate backdrop", OFF_ON, note = "A dark pill behind the counter so it is easier to read"),
        Opt("toolbarSize", "Top buttons size", listOf("Small", "Normal", "Large"), "Normal", note = "Menu, speed and save buttons above the game. Applies the next time a game opens"),
        Opt("fpsSize", "Frame rate size", listOf("Small", "Normal", "Large"), "Normal", note = "Size of the counter"),
        Opt("brightness", "Game brightness", listOf("Auto", "25%", "50%", "75%", "100%"), note = "Screen brightness while playing. Auto follows the phone"),
        Opt("shotFormat", "Screenshot format", listOf("PNG", "JPEG"), note = "PNG is sharper, JPEG is smaller"),
        Opt("coverArt", "Update cover from gameplay", ON_OFF, note = "Off keeps the cover you set"),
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
        Opt("dpadStyle", "Direction pad style", listOf("Cross", "Disk", "Joystick"), note = "Cross, round disk, or a joystick that appears under your thumb"),
        Opt("autoHide", "Hide direction pad when idle", ON_OFF, note = "Fades out after 3 seconds untouched. Other buttons stay"),
        Opt("finish", "Button finish", listOf("Glass", "Matte", "Outline"), note = "Material of the controls"),
        Opt("combo1", "Combo button 1", COMBOS, note = "Presses several buttons together"),
        Opt("combo2", "Combo button 2", COMBOS, note = "A second combo button"),
        Opt("swapAB", "Swap A and B", OFF_ON, note = "Exchange their positions"),
        Opt("mirror", "Left-handed layout", OFF_ON, note = "Mirror the whole layout"),
        Opt("shoulders", "Show L and R", ON_OFF, note = "Show the shoulder buttons"),
        Opt("diagonals", "D-pad diagonals", ON_OFF, note = "Press two directions at once"),
        Opt("deadZone", "D-pad dead zone", listOf("Small", "Medium", "Large"), "Medium", note = "Inactive area at the centre"),
        Opt("labels", "Button labels", ON_OFF, note = "Letters on the buttons"),
    ),
    "Gameplay" to listOf(
        Opt("ffSpeed", "Fast forward speed", SPEEDS, note = "Speed used by the speed button"),
        Opt("rewind", "Rewind", OFF_ON, note = "Keeps recent moments in memory and adds a Rewind button"),
        Opt("rewindSeconds", "Rewind history", listOf("10s", "20s", "30s", "45s", "60s"), "20s",
            note = "Longer history uses more memory", slider = true),
        Opt("autoEvery", "Timed auto save", listOf("Off", "1 min", "3 min", "5 min"), note = "Writes to the auto save slot"),
        Opt("ffMode", "Speed button", listOf("Tap", "Hold"), note = "Hold speeds up only while pressed"),
        Opt("autoSave", "Auto save state on exit", OFF_ON, note = "Uses its own slot"),
        Opt("autoLoad", "Resume from auto save", OFF_ON, note = "Continue where you left off"),
        Opt("confirmExit", "Confirm before exit", OFF_ON, note = "Ask before leaving a game"),
        Opt("confirmLoad", "Confirm before loading a state", OFF_ON, note = "Ask before a save slot replaces your progress"),
        Opt("rewindStep", "Rewind step", listOf("1s", "3s", "5s", "10s"), "3s", note = "How far each tap of the Rewind button goes back"),
        Opt("startMuted", "Start games muted", OFF_ON, note = "Turn the sound on from the menu when you want it"),
        Opt("sleepTimer", "Sleep timer", listOf("Off", "15 min", "30 min", "60 min", "90 min"), note = "Saves and leaves the game after this long"),
        Opt("breakReminder", "Break reminder", listOf("Off", "30 min", "60 min", "90 min"), note = "A gentle message while you play"),
        Opt("skipBios", "Skip boot logo", ON_OFF, note = "Go straight to the game"),
    ),
    "Performance" to listOf(
        Opt("frameskip", "Frame skip", listOf("0", "1", "2", "3"), note = "Higher helps slow phones"),
        Opt("duplicates", "Skip duplicate frames", OFF_ON, note = "Save power on still scenes"),
        Opt("idle", "Idle loop optimisation", listOf("Remove Known", "Detect and Remove", "Don't Remove"), note = "Reduce wasted processor work"),
    ),
    "DS" to listOf(
        Opt("dsSpeed", "Speed mode", listOf("Balanced", "Fast", "Fastest"), "Fast", note = "Fast turns off slow accuracy features. Fastest also skips some frames"),
        Opt("dsLandscape", "Landscape screens", DS_LAYOUTS, "Side by side", note = "Layout when the phone is turned. Big top or Big bottom make one screen larger"),
        Opt("dsPortrait", "Portrait screens", DS_LAYOUTS, "Stacked", note = "Layout when the phone is upright"),
        Opt("dsBigSize", "Big screen size", listOf("Medium", "Large"), "Large", note = "How much larger the big screen is in Big top and Big bottom"),
        Opt("dsGap", "Gap between screens", listOf("None", "Small", "Medium", "Large"), "None", note = "Space between the two screens"),
        Opt("dsCore", "DS core", listOf("melonDS", "DeSmuME"), note = "Try the other one if a game runs slowly"),
        Opt("dsRewind", "DS rewind", OFF_ON, note = "Off keeps DS smooth. Rewind must also be on in Gameplay"),
        Opt("dsGpu", "Graphics chip rendering", OFF_ON, note = "Experimental, melonDS only. Draws with the phone graphics chip, which can be much smoother. Turn off if the picture breaks. Applies the next time the game starts"),
        Opt("dsThreaded", "Threaded rendering", ON_OFF, note = "melonDS only. Faster on multi-core phones"),
        Opt("dsJit", "Fast CPU mode", ON_OFF, note = "melonDS only. Turn off if a game crashes"),
    ),
    "PSP" to listOf(
        Opt("pspSpeed", "Speed mode", listOf("Balanced", "Fast", "Fastest"), "Fast", note = "Fast lowers costly graphics extras. Fastest also skips frames when the game falls behind. Applies the next time the game starts"),
        Opt("pspStick", "Left control", listOf("Analog stick", "D-pad"), note = "Which one the left pad acts as. A small button on the controls switches it while you play"),
        Opt("pspResolution", "Rendering resolution", listOf("1x", "2x", "3x", "4x"), "1x", note = "Sharper picture, but needs a strong phone. Applies the next time the game starts"),
        Opt("pspCpu", "CPU mode", listOf("JIT", "IR JIT", "Interpreter"), note = "JIT is fastest. Try IR JIT if a game crashes. Applies the next time the game starts"),
        Opt("pspFrameskip", "Frame skip", listOf("0", "1", "2", "3"), note = "Higher helps slow phones"),
        Opt("pspAutoSkip", "Automatic frame skip", OFF_ON, note = "Skips frames only when the game falls behind"),
        Opt("pspSkipEffects", "Skip buffer effects", OFF_ON, note = "Faster, but some games may draw nothing"),
        Opt("pspTexture", "Texture filtering", listOf("Auto", "Nearest", "Linear"), note = "Smooth or blocky textures"),
        Opt("pspConfirm", "Confirm button", listOf("Cross", "Circle"), note = "Which button says yes in menus"),
    ),
    "Appearance" to listOf(
        Opt("theme", "App theme", THEMES.keys.toList(), note = "Background, cards and colours"),
        Opt("accent", "Accent colour", listOf("Theme") + ACCENTS.keys, note = "Theme keeps the matching colour"),
        Opt("black", "Pure black background", OFF_ON, note = "Best on OLED screens"),
        Opt("backdrop", "Background style", listOf("Aurora", "Gradient", "Orbs", "Plain"), note = "What sits behind the glass"),
        Opt("drift", "Moving background", OFF_ON, note = "Slow motion on the main screen, uses more battery"),
        Opt("glassLevel", "Glass strength", listOf("Subtle", "Normal", "Bold"), "Normal", note = "How visible the panels are"),
        Opt("corners", "Corner shape", listOf("Round", "Soft", "Sharp"), note = "Cards and buttons"),
        Opt("font", "Font", listOf("Default", "Light", "Condensed", "Serif", "Mono"), note = "Text style"),
        Opt("textSize", "Text size", listOf("Small", "Normal", "Large"), "Normal", note = "Size of menu text"),
        Opt("animations", "Menu animations", ON_OFF, note = "Motion and light effects"),
        Opt("searchBar", "Search bar", ON_OFF, note = "The search box on the home page"),
        Opt("homeButtons", "Trophy and stats buttons", ON_OFF, note = "The round buttons beside the search box"),
        Opt("versionBadge", "Version badge", ON_OFF, note = "The small version label next to the app name"),
    ),
    "Animations" to listOf(
        Opt("entrance", "Page entrance", listOf("Rise", "Fade", "Slide in", "Zoom", "Off"), note = "How pages and cards arrive"),
        Opt("animSpeed", "Animation speed", listOf("Slow", "Normal", "Fast"), "Normal", note = "Speed of menu motion"),
        Opt("launchAnim", "Game open and close", listOf("Fade", "Slide", "None"), note = "Transition when a game starts or you leave it"),
        Opt("pressScale", "Press effect", listOf("Off", "Grow a little", "Grow a lot", "Shrink"), "Grow a little", note = "How a button reacts when pressed"),
        Opt("bounce", "Release bounce", listOf("None", "Soft", "Springy", "Wobbly"), "Springy", note = "How a button settles after you let go"),
        Opt("pressLight", "Press light", ON_OFF, note = "Light that spreads over a button when pressed"),
        Opt("menuHaptics", "Menu vibration", OFF_ON, note = "A tiny tick when you tap in the menus"),
    ),
    "Touch effects" to listOf(
        Opt("glow", "Finger glow", listOf("Accent", "Theme", "Rainbow", "White", "Off"), note = "Follows your finger until you lift it"),
        Opt("glowSize", "Glow size", listOf("Small", "Normal", "Large"), "Normal", note = "Spread of the light"),
        Opt("glowTrail", "Glow trail", ON_OFF, note = "A fading tail while swiping"),
        Opt("trailLength", "Trail length", listOf("Short", "Normal", "Long"), "Normal", note = "How far the tail stretches"),
        Opt("glowBrightness", "Glow brightness", listOf("Soft", "Normal", "Bright"), "Normal", note = "How strong the light is"),
        Opt("glowPulse", "Glow pulse", ON_OFF, note = "A slow breathing while your finger rests"),
    ),
    "Library" to listOf(
        Opt("autoInfo", "Automatic game info", ON_OFF, note = "Looks up covers and details online"),
        Opt("sort", "Sort games by", listOf("Recently played", "Name", "Most played"), note = "Order of your library"),
        Opt("libraryView", "Library view", listOf("Shelf", "Grid", "List"), note = "Shelf is a row of covers"),
        Opt("columns", "Grid columns", listOf("Auto", "2", "3", "4", "5"), note = "Games per row"),
        Opt("cards", "Game card size", listOf("Comfortable", "Compact"), note = "Spacing in the library"),
        Opt("continueCard", "Continue playing card", ON_OFF, note = "Shortcut above the library"),
        Opt("details", "Game details", ON_OFF, note = "Size and play time in the list"),
        Opt("startTab", "Open app on", listOf("Home", "Files", "Settings"), note = "First page you see"),
    ),
)

private val ALL = SECTIONS.flatMap { it.second }.associateBy { it.key }

fun Context.prefs() = getSharedPreferences(Profile.name(this, "settings"), Context.MODE_PRIVATE)

fun Context.setting(key: String): String {
    val opt = ALL.getValue(key)
    // Version 3 stored vibration as a true/false value
    val stored = prefs().all[key]
    if (stored is Boolean) return if (stored) "On" else "Off"
    return (stored as? String)?.takeIf { it in opt.choices } ?: opt.default
}

fun Context.on(key: String) = setting(key) == "On"
