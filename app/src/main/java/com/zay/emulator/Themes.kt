package com.zay.emulator

import android.graphics.Color

/** A whole look: background, card, the second background glow and the accent that goes with it. */
class Theme(val base: String, val card: String, val second: String, val accent: String)

val THEMES = linkedMapOf(
    "Midnight" to Theme("#08131A", "#12242D", "#7A5CE0", "#5EE6D0"),
    "Ocean" to Theme("#061226", "#10233F", "#1FA2C4", "#58B8FF"),
    "Sunset" to Theme("#1A0C14", "#2E1824", "#E0568A", "#FF9F68"),
    "Forest" to Theme("#07150E", "#12281C", "#2E9E8F", "#7BDD8C"),
    "Sakura" to Theme("#180E17", "#2C1B2B", "#9B6BD8", "#FF9CC2"),
    "Nebula" to Theme("#0E0A1C", "#1D1636", "#D453C4", "#A58BFF"),
    "Crimson" to Theme("#160709", "#2A1115", "#8A2D5C", "#FF6470"),
    "Gold" to Theme("#12100A", "#242015", "#B4702F", "#F5C95C"),
    "Arctic" to Theme("#0D161C", "#1B2A33", "#5C8FD6", "#BFEAF5"),
    "Orchid" to Theme("#110C20", "#241B3A", "#7B3F98", "#FF9BE3"),
    "Mono" to Theme("#0C0C0D", "#1B1B1D", "#6E6E78", "#E8E8EC"),
)

val ACCENTS = linkedMapOf(
    "Aqua" to "#5EE6D0", "Violet" to "#A58BFF", "Coral" to "#FF8C7A", "Rose" to "#F285B5", "Sky" to "#6CBDF5",
    "Lime" to "#B6E35A", "Amber" to "#FFB648", "Red" to "#FF5D5D", "White" to "#F2F4F8",
)

var SECOND = Color.parseColor("#7A5CE0")
var CORNER = 1f
var GLASS = 0.75f
var TEXT_SCALE = 1f
var FONT = "Default"
var BACKDROP = "Aurora"
var GLOW = "Accent"
var GLOW_SIZE = 1f
var GLOW_TRAIL = true
