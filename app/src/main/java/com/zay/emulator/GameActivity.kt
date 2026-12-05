package com.zay.emulator

import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.View
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import com.swordfish.libretrodroid.ViewportAlignment
import java.io.File

class GameActivity : ComponentActivity() {
    private lateinit var game: GLRetroView
    private lateinit var pad: GamePad
    private lateinit var name: String
    private var startEditing = {}
    private var cancelEditing = {}
    private val prefs by lazy { getSharedPreferences("cheats", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        name = intent.getStringExtra("rom") ?: return finish()
        loadTheme()
        requestedOrientation = when (setting("orientation")) {
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }

        val data = GLRetroViewData(this).apply {
            coreFilePath = "${applicationInfo.nativeLibraryDir}/libmgba.so"
            gameFilePath = File(filesDir, "roms/$name").absolutePath
            saveRAMState = file("srm").takeIf { it.exists() }?.readBytes()
            shader = when (setting("filter")) {
                "Sharp" -> ShaderConfig.Sharp; "LCD" -> ShaderConfig.LCD; "CRT" -> ShaderConfig.CRT
                else -> ShaderConfig.Default
            }
            viewportAlignment = when (setting("align")) {
                "Top" -> ViewportAlignment.TOP; "Bottom" -> ViewportAlignment.BOTTOM
                else -> ViewportAlignment.CENTER
            }
            preferLowLatencyAudio = on("lowLatency")
            skipDuplicateFrames = on("duplicates")
            variables = arrayOf(
                Variable("mgba_skip_bios", if (on("skipBios")) "ON" else "OFF"),
                Variable("mgba_frameskip", setting("frameskip")),
                Variable("mgba_color_correction", if (on("colors")) "GBA" else "OFF"),
                Variable("mgba_interframe_blending", if (on("blend")) "mix" else "OFF"),
                Variable("mgba_audio_low_pass_filter", if (on("lowPass")) "enabled" else "disabled"),
                Variable("mgba_idle_optimization", setting("idle")),
            )
        }
        game = GLRetroView(this, data)
        lifecycle.addObserver(game)
        game.keepScreenOn = on("awake")
        game.audioEnabled = on("sound")
        pad = GamePad(this) { action, key -> game.sendKeyEvent(action, key) }

        val bar = LinearLayout(this)
        fun tool(text: String, onClick: (TextView) -> Unit) = label(text, 15f).apply {
            gravity = Gravity.CENTER
            background = pill(CARD, 14)
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { onClick(this) }
            bar.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
        }
        tool("Menu") { menu() }
        tool("Speed 1x") {
            game.frameSpeed = if (game.frameSpeed == 1) setting("ffSpeed").dropLast(1).toInt() else 1
            game.audioEnabled = on("sound") && !(on("ffMute") && game.frameSpeed > 1)
            it.text = "Speed ${game.frameSpeed}x"
        }

        if (on("quick")) {
            tool("Quick save") {
                runCatching { file("quick").writeBytes(game.serializeState()) }
                    .fold({ toast("Saved") }, { toast("Save failed") })
            }
            tool("Quick load") {
                val q = file("quick")
                if (!q.exists()) toast("No quick save yet")
                else toast(if (game.unserializeState(q.readBytes())) "Loaded" else "Load failed")
            }
        }

        val editBar = LinearLayout(this).apply { visibility = View.GONE }
        fun editTool(text: String, onClick: () -> Unit) = editBar.addView(label(text, 15f).apply {
            gravity = Gravity.CENTER
            background = pill(if (text == "Save layout") ACCENT else CARD, 14)
            setPadding(0, dp(10), 0, dp(10))
            tap(14, onClick)
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
        fun finishEditing(message: String) {
            pad.editing = false
            editBar.visibility = View.GONE
            bar.visibility = View.VISIBLE
            toast(message)
            play()
        }
        editTool("Save layout") { finishEditing("Layout saved") }
        editTool("Reset") { pad.resetLayout() }
        editTool("Cancel") { pad.cancelEdit(); finishEditing("Changes discarded") }
        startEditing = {
            bar.visibility = View.GONE
            editBar.visibility = View.VISIBLE
            pad.editing = true
        }
        cancelEditing = { pad.cancelEdit(); finishEditing("Changes discarded") }
        val bars = FrameLayout(this).apply { addView(bar); addView(editBar) }

        // The game view is only resized on rotation, never moved, so the running game is not interrupted
        val root = FrameLayout(this).apply {
            background = AuroraDrawable(BG, ACCENT)
            addView(game, FrameLayout.LayoutParams(-1, -1))
            addView(pad, FrameLayout.LayoutParams(-1, -1))
            addView(bars, FrameLayout.LayoutParams(-1, -2))
        }
        root.addOnLayoutChangeListener { _, l, t, r, btm, _, _, _, _ -> root.post { arrange(r - l, btm - t, bars) } }
        setContentView(root)

        // Cheats can only be applied once the game is running
        var applied = false
        game.postDelayed({
            if (!applied && !isDestroyed) {
                applied = true
                val auto = file("auto")
                if (on("autoLoad") && auto.exists()) runCatching { game.unserializeState(auto.readBytes()) }
                applyCheat()
            }
        }, 1500)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (pad.editing) cancelEditing() else menu()
            }
        })
    }

    private fun arrange(w: Int, h: Int, bars: View) {
        if (w == 0 || h == 0) return
        val wide = w > h
        fun place(view: View, width: Int, height: Int, top: Int, gravity: Int) {
            val p = view.layoutParams as FrameLayout.LayoutParams
            if (p.width == width && p.height == height && p.topMargin == top && p.gravity == gravity) return
            p.width = width
            p.height = height
            p.topMargin = top
            p.gravity = gravity
            view.layoutParams = p
        }
        val top = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        if (wide) {
            place(game, w, h, 0, top)
            place(pad, w, h, 0, top)
            place(bars, minOf(dp(380), w), -2, 0, top)
        } else {
            val share = when (setting("screenSize")) { "Small" -> 0.75f; "Large" -> 1.4f; else -> 1f }
            val barHeight = dp(56)
            val gameHeight = ((h - barHeight) * share / (share + 1.1f)).toInt()
            place(game, w, gameHeight, 0, top)
            place(bars, w, barHeight, gameHeight, top)
            place(pad, w, h - gameHeight - barHeight, gameHeight + barHeight, top)
        }
        systemBars(wide)
    }

    private fun systemBars(wide: Boolean) {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (wide || on("fullscreen"))
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        else View.SYSTEM_UI_FLAG_VISIBLE
    }

    // System bars come back after dialogs, so hide them again
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::game.isInitialized) {
            systemBars(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::pad.isInitialized) pad.release()
    }

    private fun file(ext: String) = File(filesDir, "$name.$ext")
    // Slot 1 keeps the file name used by the first version
    private fun slot(n: Int) = file(if (n == 1) "state" else "state$n")
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun menu() {
        pad.release()
        game.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        val items = arrayOf("Resume", "Save state", "Load state", "Cheat code", "Restart game", "Exit to library",
            "Edit button layout", "Reset button layout")
        AlertDialog.Builder(this).setTitle(name.substringBeforeLast('.'))
            .setItems(items) { _, i ->
                when (i) {
                    1 -> slots(true)
                    2 -> slots(false)
                    3 -> cheat()
                    4 -> game.reset()
                    5 -> if (on("confirmExit")) confirmExit() else finish()
                }
                if (i == 6) startEditing()
                if (i == 7) pad.resetLayout()
                if (i == 0 || i == 4 || i == 7) play()
            }
            .setOnCancelListener { play() }
            .show()
    }

    private fun confirmExit() {
        AlertDialog.Builder(this).setTitle("Exit game?")
            .setPositiveButton("Exit") { _, _ -> finish() }
            .setNegativeButton("Stay") { _, _ -> play() }
            .setOnCancelListener { play() }
            .show()
    }

    private fun play() {
        game.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }

    private fun slots(saving: Boolean) {
        val items = Array(3) { "Slot ${it + 1}" + if (slot(it + 1).exists()) "  -  used" else "  -  empty" }
        AlertDialog.Builder(this).setTitle(if (saving) "Save to" else "Load from")
            .setItems(items) { _, i ->
                val target = slot(i + 1)
                if (saving) {
                    runCatching { target.writeBytes(game.serializeState()) }
                        .fold({ toast("State saved") }, { toast("Save failed") })
                } else if (target.exists()) {
                    toast(if (game.unserializeState(target.readBytes())) "State loaded" else "Load failed")
                } else toast("That slot is empty")
                play()
            }
            .setOnCancelListener { play() }
            .show()
    }

    private fun cheat() {
        val input = EditText(this).apply {
            hint = "Cheat code (join lines with +)"
            setText(prefs.getString(name, ""))
        }
        AlertDialog.Builder(this).setTitle("Cheat code").setView(input)
            .setPositiveButton("Enable") { _, _ ->
                prefs.edit().putString(name, input.text.toString().trim()).apply()
                applyCheat()
                play()
            }
            .setNegativeButton("Turn off") { _, _ ->
                prefs.edit().remove(name).apply()
                game.setCheat(0, false, "")
                play()
            }
            .setOnCancelListener { play() }
            .show()
    }

    private fun applyCheat() {
        val code = prefs.getString(name, "").orEmpty()
        if (code.isNotEmpty() && !isDestroyed) game.setCheat(0, true, code)
    }

    private var startedAt = 0L

    override fun onResume() {
        super.onResume()
        startedAt = SystemClock.elapsedRealtime()
    }

    override fun onPause() {
        if (::game.isInitialized && startedAt > 0) {
            val times = getSharedPreferences("library", MODE_PRIVATE)
            val total = times.getLong("time.$name", 0) + (SystemClock.elapsedRealtime() - startedAt) / 1000
            times.edit().putLong("time.$name", total).apply()
        }
        if (::game.isInitialized) {
            pad.release()
            if (on("autoSave")) runCatching { file("auto").writeBytes(game.serializeState()) }
            runCatching { game.serializeSRAM().let { if (it.isNotEmpty()) file("srm").writeBytes(it) } }
        }
        super.onPause()
    }
}
