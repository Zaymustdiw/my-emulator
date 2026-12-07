package com.zay.emulator

import android.graphics.Color
import android.view.WindowManager
import android.content.Intent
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
import androidx.activity.result.contract.ActivityResultContracts
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import com.swordfish.libretrodroid.ViewportAlignment
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import com.swordfish.libretrodroid.LibretroDroid
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.File

class GameActivity : ComponentActivity() {
    private lateinit var game: GLRetroView
    private lateinit var pad: GamePad
    private lateinit var name: String
    private var startEditing = {}
    private var cancelEditing = {}
    private lateinit var overlay: GameMenu
    private lateinit var speedButton: TextView
    var frame: Bitmap? = null
        private set
    private val history = ArrayDeque<ByteArray>()
    private val timer = Handler(Looper.getMainLooper())
    private var seconds = 0
    private var frames = 0
    private lateinit var fpsLabel: TextView
    private lateinit var root: FrameLayout
    private lateinit var bars: FrameLayout
    private var rewindButton: TextView? = null
    val rewindCount get() = history.size
    val cheats by lazy { CheatStore(this, name) }
    /** DS states are big, so DS only rewinds when asked for it separately. */
    fun rewindEnabled() = on("rewind") && !psp && (!ds || on("dsRewind"))
    val ds by lazy { Games.isDs(name) }
    val psp by lazy { Games.isPsp(name) }
    private var lastWide: Boolean? = null
    private var touching = false

    /** The DS core is picked by the setting, falling back to whichever one is installed. */
    private fun corePath(): String? {
        val dir = applicationInfo.nativeLibraryDir
        if (psp) return "$dir/libppsspp.so".takeIf { File(it).exists() }
        if (!ds) return "$dir/libmgba.so"
        val order = if (setting("dsCore") == "DeSmuME") listOf("libdesmume.so", "libmelonds.so") else listOf("libmelonds.so", "libdesmume.so")
        return order.map { "$dir/$it" }.firstOrNull { File(it).exists() }
    }
    private val desmume get() = corePath()?.endsWith("libdesmume.so") == true

    private fun newPad() = GamePad(this, ds, psp) { action, key -> game.sendKeyEvent(action, key) }.also {
        if (ds) it.touchThrough = ::screenTouch
        if (psp) it.analog = { x, y -> game.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, x, y) }
    }

    /** Moves a touch from the controls layer onto the game picture, where the DS bottom screen is. */
    private fun screenTouch(e: MotionEvent) {
        e.offsetLocation((pad.left - game.left).toFloat(), (pad.top - game.top).toFloat())
        val inside = e.x >= 0 && e.y >= 0 && e.x <= game.width && e.y <= game.height
        if (e.actionMasked == MotionEvent.ACTION_DOWN) touching = inside
        if (touching) game.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP) touching = false
    }
    val gameTitle: String by lazy {
        getSharedPreferences("library", MODE_PRIVATE).getString("title.$name", null) ?: name.substringBeforeLast('.')
    }
    var speed = 1
        private set
    var soundOn = true
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        name = intent.getStringExtra("rom") ?: return finish()
        if (savedInstanceState == null) {
            Trophies.count(this, "sessions")
            PlayLog.launched(this, name)
        }
        // A reset that was interrupted (the app was closed before it finished) is completed first
        if (getSharedPreferences("wipe", MODE_PRIVATE).getBoolean(name, false)) {
            eraseProgress()
            getSharedPreferences("wipe", MODE_PRIVATE).edit().remove(name).apply()
        }
        Profile.game = name
        loadTheme()
        applyOrientation()

        val core = corePath()
        if (core == null) {
            Toast.makeText(this, if (psp) "This build has no PSP core" else "This build has no DS core", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        if (psp && !PspAssets.ensure(this)) {
            Toast.makeText(this, "The PSP support files are missing from this build", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val data = GLRetroViewData(this).apply {
            coreFilePath = core
            gameFilePath = File(filesDir, "roms/$name").absolutePath
            saveRAMState = file("srm").takeIf { it.exists() }?.readBytes()
            shader = filter()
            viewportAlignment = when (setting("align")) {
                "Top" -> ViewportAlignment.TOP; "Bottom" -> ViewportAlignment.BOTTOM
                else -> ViewportAlignment.CENTER
            }
            // Tight audio timing crackles when a DS game is struggling, so the faster modes use a larger buffer
            preferLowLatencyAudio = on("lowLatency") && !psp && !(ds && setting("dsSpeed") != "Balanced")
            skipDuplicateFrames = on("duplicates")
            variables = coreVariables()
        }
        game = GLRetroView(this, data)
        lifecycle.addObserver(game)
        game.keepScreenOn = on("awake")
        // The emulator runs on the drawing thread, so give that thread the highest display priority
        game.queueEvent { runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) } }
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            getSystemService(android.app.GameManager::class.java)
                ?.setGameState(android.app.GameState(false, android.app.GameState.MODE_GAMEPLAY_UNINTERRUPTIBLE))
        }
        // Keeps the CPU from throttling during long DS sessions (ignored by phones without support)
        if (ds || psp) runCatching { window.setSustainedPerformanceMode(true) }
        // Keeps the picture evenly paced on phones with 90 Hz or adaptive screens
        runCatching { matchGameRefresh() }
        soundOn = on("sound") && !on("startMuted")
        game.audioEnabled = soundOn
        applyBrightness()
        pad = newPad()

        val bar = LinearLayout(this)
        // Icon buttons; the name is kept for screen readers and long press
        fun tool(icon: Int, name: String, onClick: (TextView) -> Unit) = label("", 15f).apply {
            gravity = Gravity.CENTER
            background = pill(CARD, 14)
            foreground = getDrawable(icon)
            foregroundGravity = Gravity.CENTER
            contentDescription = name
            if (Build.VERSION.SDK_INT >= 26) tooltipText = name
            setOnClickListener { onClick(this) }
            bar.addView(this, LinearLayout.LayoutParams(0, dp(when (setting("toolbarSize")) { "Small" -> 36; "Large" -> 54; else -> 44 }), 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
        }
        tool(R.drawable.ic_menu, "Menu") { menu() }
        val fast = tool(R.drawable.ic_speed, "Speed") { applySpeed(if (speed == 1) speedOf(setting("ffSpeed")) else 1) }
        fast.setOnTouchListener { _, e ->
            // In Hold mode the speed lasts only while the button is pressed
            if (setting("ffMode") != "Hold") return@setOnTouchListener false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> applySpeed(speedOf(setting("ffSpeed")))
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> applySpeed(1)
            }
            true
        }
        speedButton = bar.getChildAt(1) as TextView

        if (on("quick")) {
            tool(R.drawable.ic_save, "Quick save") {
                capture { saveState(file("quick")) }
            }
            tool(R.drawable.ic_load, "Quick load") {
                val q = file("quick")
                if (q.exists()) loadState(q) else toast("No quick save yet")
            }
        }

        rewindButton = tool(R.drawable.ic_rewind, "Rewind") { rewind(setting("rewindStep").dropLast(1).toInt()) }.apply { visibility = if (rewindEnabled()) View.VISIBLE else View.GONE }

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
        bars = FrameLayout(this).apply { addView(bar); addView(editBar) }

        // The game view is only resized on rotation, never moved, so the running game is not interrupted
        root = FrameLayout(this).apply {
            background = AuroraDrawable(BG, ACCENT)
            addView(game, FrameLayout.LayoutParams(-1, -1))
            addView(pad, FrameLayout.LayoutParams(-1, -1))
            addView(bars, FrameLayout.LayoutParams(-1, -2))
        }
        fpsLabel = label("", 12f, ACCENT).apply { setPadding(dp(10), dp(6), dp(10), dp(6)) }
        root.addView(fpsLabel, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        styleFps()
        lifecycleScope.launch {
            game.getGLRetroEvents().collect { if (it is GLRetroView.GLRetroEvents.FrameRendered) frames++ }
        }
        overlay = GameMenu(this)
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        root.addOnLayoutChangeListener { _, l, t, r, btm, _, _, _, _ -> root.post { arrange(r - l, btm - t, bars) } }
        setContentView(root)

        // Cheats can only be applied once the game is running
        var applied = false
        game.postDelayed({
            if (!applied && !isDestroyed) {
                applied = true
                val auto = file("auto")
                if (on("autoLoad") && auto.exists()) runCatching { game.unserializeState(auto.readBytes()) }
                applyCheats()
            }
        }, 1500)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    overlay.visibility == View.VISIBLE -> overlay.goBack()
                    pad.editing -> cancelEditing()
                    else -> menu()
                }
            }
        })
    }

    private val running get() = ::overlay.isInitialized && overlay.visibility != View.VISIBLE && !pad.editing

    /** Runs once a second: frame counter, rewind history and timed auto save. */
    private val tick = object : Runnable {
        override fun run() {
            fpsLabel.text = if (on("fps")) "$frames FPS" else ""
            frames = 0
            if (running) {
                seconds++
                // A picture now and then, so the library has a preview even if the menu is never opened
                if (on("coverArt") && seconds % (if (ds || psp) 300 else 60) == 15) capture {}
                val sleep = setting("sleepTimer").substringBefore(' ').toIntOrNull()
                if (sleep != null && seconds == sleep * 60) {
                    toast("Sleep timer finished")
                    finish()
                }
                val nap = setting("breakReminder").substringBefore(' ').toIntOrNull()
                if (nap != null && seconds > 0 && seconds % (nap * 60) == 0) toast("You have played for ${seconds / 60} minutes. Time for a stretch?")
                val every = setting("autoEvery").substringBefore(' ').toIntOrNull()
                if (rewindEnabled()) readState { state ->
                    history.addLast(state)
                    // A DS state is large, so only a few are kept
                    val keep = setting("rewindSeconds").dropLast(1).toInt().let { if (ds) minOf(it, 5) else it }
                    while (history.size > keep) history.removeFirst()
                }
                if (every != null && seconds % (every * 60) == 0) readState { runCatching { file("auto").writeBytes(it) } }
            }
            timer.postDelayed(this, 1000)
        }
    }

    /** Reads the state on the emulation thread and hands it back on the UI thread. */
    fun readState(use: (ByteArray) -> Unit) {
        game.queueEvent {
            val state = runCatching { LibretroDroid.serializeState() }.getOrNull() ?: return@queueEvent
            runOnUiThread { if (!isDestroyed) use(state) }
        }
    }

    fun rewind(steps: Int) {
        if (history.isEmpty()) return toast("Nothing to rewind yet")
        var state = history.removeLast()
        repeat(steps - 1) { if (history.isNotEmpty()) state = history.removeLast() }
        game.unserializeState(state)
        Trophies.count(this, "rewinds")
    }

    /** Applies a setting changed from the in-game menu. */
    private fun styleFps() {
        fpsLabel.background = if (on("fpsBackdrop")) pill(Color.argb(150, 0, 0, 0), 12) else null
        fpsLabel.textSize = when (setting("fpsSize")) { "Small" -> 10f; "Large" -> 17f; else -> 12f }
        (fpsLabel.layoutParams as? FrameLayout.LayoutParams)?.gravity = Gravity.TOP or when (setting("fpsPosition")) {
            "Top centre" -> Gravity.CENTER_HORIZONTAL; "Top right" -> Gravity.END; else -> Gravity.START
        }
        fpsLabel.requestLayout()
    }

    private fun applyBrightness() {
        val level = setting("brightness").removeSuffix("%").toIntOrNull()
        window.attributes = window.attributes.apply {
            screenBrightness = if (level == null) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else level / 100f
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        when (setting("launchAnim")) {
            "Slide" -> overridePendingTransition(android.R.anim.slide_in_left, android.R.anim.slide_out_right)
            "None" -> overridePendingTransition(0, 0)
            else -> overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    fun settingChanged(key: String) {
        game.keepScreenOn = on("awake")
        applyBrightness()
        styleFps()
        if (key == "sound") soundOn = on("sound")
        game.audioEnabled = soundOn && !(on("ffMute") && speed > 1)
        applyFilter()
        game.updateVariables(*coreVariables())
        if (!rewindEnabled()) history.clear()
        rewindButton?.visibility = if (rewindEnabled()) View.VISIBLE else View.GONE
        loadTheme()
        overlay.setBackgroundColor(Color.argb(248, Color.red(BG), Color.green(BG), Color.blue(BG)))
        // The pad reads its options when created, so swap in a fresh one
        val index = root.indexOfChild(pad)
        val params = pad.layoutParams
        root.removeView(pad)
        pad = newPad()
        root.addView(pad, index, params)
        if (key == "orientation") applyOrientation()
        arrange(root.width, root.height, bars)
        root.requestLayout()
    }

    private fun applyOrientation() {
        requestedOrientation = when (setting("orientation")) {
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }

    private fun screenVariables(wide: Boolean): List<Variable> {
        val choice = setting(if (wide) "dsLandscape" else "dsPortrait")
        val gap = when (setting("dsGap")) { "Small" -> 6; "Medium" -> 12; "Large" -> 24; else -> 0 }.toString()
        val large = setting("dsBigSize") == "Large"
        return if (desmume) listOf(
            Variable("desmume_screens_layout", when (choice) {
                "Side by side" -> "left/right"; "Big top" -> "hybrid/top"; "Big bottom" -> "hybrid/bottom"
                "Top only" -> "top only"; "Bottom only" -> "bottom only"; else -> "top/bottom"
            }),
            Variable("desmume_screens_gap", gap),
            Variable("desmume_hybrid_layout_ratio", if (large) "3:1" else "2:1"),
            Variable("desmume_hybrid_showboth_screens", "disabled"),
        ) else listOf(
            Variable("melonds_screen_layout", when (choice) {
                "Side by side" -> "Left/Right"; "Big top" -> "Hybrid Top"; "Big bottom" -> "Hybrid Bottom"
                "Top only" -> "Top Only"; "Bottom only" -> "Bottom Only"; else -> "Top/Bottom"
            }),
            Variable("melonds_screen_gap", gap),
            Variable("melonds_hybrid_ratio", if (large) "3" else "2"),
        )
    }

    /** How tall the picture is compared with its width in each DS layout. */
    private fun screenShape(wide: Boolean) = when (setting(if (wide) "dsLandscape" else "dsPortrait")) {
        "Side by side" -> 0.4f; "Big top", "Big bottom" -> 0.6f; "Top only", "Bottom only" -> 0.75f; else -> 1.5f
    }

    /** Applies a screen layout change straight away. */
    fun applyScreens() {
        game.updateVariables(*coreVariables())
        arrange(root.width, root.height, bars)
    }

    private fun pspVariables(): Array<Variable> {
        val size = mapOf("1x" to "480x272", "2x" to "960x544", "3x" to "1440x816", "4x" to "1920x1088")
        val mode = setting("pspSpeed")
        val fast = mode != "Balanced"
        val fastest = mode == "Fastest"
        return arrayOf(
            // The app draws with OpenGL ES, so the core must too
            Variable("ppsspp_backend", "opengl"),
            Variable("ppsspp_internal_resolution", size[setting("pspResolution")] ?: "480x272"),
            Variable("ppsspp_cpu_core", setting("pspCpu")),
            Variable("ppsspp_frameskip", setting("pspFrameskip").let { if (it == "0") "disabled" else it }),
            Variable("ppsspp_auto_frameskip", if (on("pspAutoSkip") || fast) "enabled" else "disabled"),
            Variable("ppsspp_skip_buffer_effects", if (on("pspSkipEffects") || fastest) "enabled" else "disabled"),
            Variable("ppsspp_texture_filtering", setting("pspTexture")),
            Variable("ppsspp_button_preference", setting("pspConfirm")),
            Variable("ppsspp_fast_memory", "enabled"),
            Variable("ppsspp_io_timing_method", "Fast"),
            // 16x anisotropic filtering is the core's default and is very heavy on a phone GPU
            Variable("ppsspp_texture_anisotropic_filtering", if (fast) "disabled" else "4x"),
            Variable("ppsspp_depth_raster", when (mode) { "Fastest" -> "off"; "Fast" -> "low"; else -> "default" }),
            Variable("ppsspp_lower_resolution_for_effects", when (mode) { "Fastest" -> "Aggressive"; "Fast" -> "Balanced"; else -> "disabled" }),
            // Letting the GPU work one frame ahead evens out frame times
            Variable("ppsspp_inflight_frames", if (fast) "Up to 2" else "Up to 1"),
            Variable("ppsspp_texture_scaling_level", "disabled"),
        )
    }

    private fun coreVariables(wide: Boolean = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE): Array<Variable> {
        if (psp) return pspVariables()
        if (!ds) return gbaVariables()
        val mode = setting("dsSpeed")
        val fast = mode != "Balanced"
        val skip = maxOf(setting("frameskip").toInt(), if (mode == "Fastest") 1 else 0).toString()
        val engine = if (desmume) listOf(
            // Bus-level timing is very accurate and very slow, so it is the first thing to turn off
            Variable("desmume_advanced_timing", if (fast) "disabled" else "enabled"),
            Variable("desmume_cpu_mode", if (fast) "jit" else "interpreter"),
            Variable("desmume_num_cores", when (mode) { "Fastest" -> "3"; "Fast" -> "2"; else -> "1" }),
            Variable("desmume_pointer_type", "touch"),
            Variable("desmume_frameskip", skip),
        ) else listOf(
            Variable("melonds_touch_mode", "Touch"),
            Variable("melonds_opengl_renderer", if (on("dsGpu")) "enabled" else "disabled"),
            Variable("melonds_audio_interpolation", "None"),
            Variable("melonds_boot_directly", "enabled"),
            Variable("melonds_threaded_renderer", if (on("dsThreaded")) "enabled" else "disabled"),
            Variable("melonds_jit_enable", if (on("dsJit")) "enabled" else "disabled"),
            Variable("melonds_jit_fast_memory", "enabled"),
            Variable("melonds_jit_branch_optimisations", "enabled"),
            Variable("melonds_jit_literal_optimisations", "enabled"),
        )
        return (screenVariables(wide) + engine).toTypedArray()
    }

    private fun gbaVariables() = arrayOf(
        Variable("mgba_skip_bios", if (on("skipBios")) "ON" else "OFF"),
        Variable("mgba_frameskip", setting("frameskip")),
        Variable("mgba_color_correction", if (on("colors")) "GBA" else "OFF"),
        Variable("mgba_interframe_blending", if (on("blend")) "mix" else "OFF"),
        Variable("mgba_audio_low_pass_filter", if (on("lowPass")) "enabled" else "disabled"),
        Variable("mgba_idle_optimization", setting("idle")),
    )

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
        // The core lays its two screens out again when the phone is turned
        if (ds && lastWide != null && lastWide != wide) game.updateVariables(*coreVariables(wide))
        lastWide = wide
        if (!wide && (ds || psp)) {
            val barHeight = dp(56)
            val share = setting("screenScale").dropLast(1).toInt() / 100f
            // The picture is only as tall as the chosen layout needs (a PSP picture is 480 x 272)
            val gameHeight = minOf((w * (if (psp) 272f / 480f else screenShape(false))).toInt(), ((h - barHeight) * 0.62f * share.coerceIn(0.7f, 1.15f)).toInt())
            place(game, w, gameHeight, 0, top)
            place(bars, w, barHeight, gameHeight, top)
            place(pad, w, h - gameHeight - barHeight, gameHeight + barHeight, top)
        } else if (wide) {
            // A smaller picture leaves the controls beside it instead of on top of it
            val size = (setting("landSize").dropLast(1).toInt() / 100f).coerceIn(0.4f, 1f)
            val gw = (w * size).toInt()
            val gh = (h * size).toInt()
            place(game, gw, gh, (h - gh) / 2, top)
            place(pad, w, h, 0, top)
            place(bars, minOf(dp(380), w), -2, 0, top)
        } else {
            val share = setting("screenScale").dropLast(1).toInt() / 100f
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

    fun file(ext: String) = File(filesDir, "$name.$ext")
    // Slot 1 keeps the file name used by the first version
    fun slot(n: Int) = file(if (n == 1) "state" else "state$n")
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun menu() {
        pad.release()
        // Grab the picture for save previews before pausing
        capture {
            if (!isDestroyed) {
                game.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                overlay.open()
            }
        }
    }

    private fun capture(then: () -> Unit) {
        if (game.width <= 0 || game.height <= 0) return then()
        val bitmap = Bitmap.createBitmap(game.width, game.height, Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(game, bitmap, { result ->
                frame = if (result == PixelCopy.SUCCESS) bitmap else null
                then()
            }, Handler(Looper.getMainLooper()))
        }.onFailure { then() }
    }

    fun play() {
        game.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }

    fun saveState(target: File) {
        runCatching { target.writeBytes(game.serializeState()) }.onFailure { return toast("Save failed") }
        val picture = File(target.path + ".png")
        val shot = frame
        if (shot == null) picture.delete()
        else runCatching {
            val small = Bitmap.createScaledBitmap(shot, 240, maxOf(1, 240 * shot.height / shot.width), true)
            picture.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        Trophies.count(this, "saves")
        toast("State saved")
    }

    fun loadState(source: File) {
        val ok = runCatching { game.unserializeState(source.readBytes()) }.getOrDefault(false)
        if (ok) Trophies.count(this, "loads")
        toast(if (ok) "State loaded" else "Load failed")
    }

    fun screenshot() {
        val shot = frame ?: return toast("Could not capture the screen")
        val jpeg = setting("shotFormat") == "JPEG"
        val title = "Lumiere_${System.currentTimeMillis()}." + if (jpeg) "jpg" else "png"
        val format = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, title)
                    put(MediaStore.Images.Media.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Lumiere")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                contentResolver.openOutputStream(uri)!!.use { shot.compress(format, 100, it) }
            } else {
                File(getExternalFilesDir(null), title).outputStream().use { shot.compress(format, 100, it) }
            }
        }.fold({ Trophies.count(this, "shots"); toast("Screenshot saved") }, { toast("Screenshot failed") })
    }

    fun applySpeed(value: Int) {
        if (value > 1 && speed == 1) Trophies.count(this, "fast")
        speed = value
        game.frameSpeed = value
        game.audioEnabled = soundOn && !(on("ffMute") && value > 1)
        // Show the number only while the game is sped up
        speedButton.text = if (value > 1) speedName(value) else ""
        speedButton.foreground = if (value > 1) null else getDrawable(R.drawable.ic_speed)
    }

    fun toggleSound() {
        soundOn = !soundOn
        prefs().edit().putString("sound", if (soundOn) "On" else "Off").apply()
        game.audioEnabled = soundOn && !(on("ffMute") && speed > 1)
    }

    private fun filter() = when (setting("filter")) {
        "Sharp" -> ShaderConfig.Sharp; "LCD" -> ShaderConfig.LCD; "CRT" -> ShaderConfig.CRT
        "Smooth upscale" -> ShaderConfig.CUT(); "Upscale plus" -> ShaderConfig.CUT2()
        else -> ShaderConfig.Default
    }

    fun applyFilter() {
        game.shader = filter()
    }

    /** Clears every cheat in the core, then sets the enabled ones again. */
    fun applyCheats() {
        if (isDestroyed) return
        val enabled = cheats.load().filter { it.enabled }
        if (enabled.isNotEmpty()) Trophies.count(this, "cheats")
        game.queueEvent {
            runCatching {
                LibretroDroid.resetCheat()
                enabled.forEachIndexed { i, cheat -> LibretroDroid.setCheat(i, true, cheat.code) }
            }
        }
    }

    /** The file name of the game, used to look it up online. */
    val romName: String get() = name

    private var wiping = false
    private var incoming: ByteArray? = null

    private val savePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        Thread {
            val result = runCatching {
                val label = uri.lastPathSegment?.substringAfterLast('/') ?: "save.sav"
                contentResolver.openInputStream(uri)!!.use { SaveFiles.read(label, it) }
            }
            runOnUiThread {
                result.onSuccess { (label, bytes) -> confirmImport(label, SaveFiles.raw(bytes)) }
                    .onFailure { Toast.makeText(this, "Failed: ${it.message ?: it.javaClass.simpleName}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    /** Lets the player pick their own .sav (or a .zip holding one) to replace this game's save. */
    fun pickSave() = savePicker.launch(arrayOf("*/*"))

    private fun confirmImport(label: String, data: ByteArray) {
        if (data.isEmpty()) return Toast.makeText(this, "The file is empty", Toast.LENGTH_LONG).show()
        val note = SaveFiles.sizeNote(data.size, ds)
        val message = buildString {
            append("Overwrite the current game with your save?\n\nFile: $label (${data.size / 1024} KB)\n\n")
            append("The current save, quick save, auto save and all slots are replaced, and the game restarts from the new save. ")
            append("The old save is backed up in Files > Saves.\n\nUse a save made for the same game and version.")
            note?.let { append("\n\n").append(it) }
        }
        android.app.AlertDialog.Builder(this).setTitle("Overwrite with this save?").setMessage(message)
            .setPositiveButton(if (note != null) "Use anyway" else "Overwrite") { _, _ ->
                incoming = data
                wipeGame()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Removes every file that holds this game's progress, including the ones the emulator core keeps itself. */
    private fun eraseProgress() {
        runCatching { SaveFiles.clear(filesDir, name) }
        (listOf("srm", "quick", "auto") + (1..6).map { slot(it).name.removePrefix("$name.") }).forEach { file(it).delete() }
        val base = name.substringBeforeLast('.')
        // The DS cores write their own save next to the game name (.sav, .dsv), which would bring the old progress back
        filesDir.walkTopDown().maxDepth(2).filter {
            it.isFile && it.extension.lowercase() in listOf("sav", "dsv", "srm", "sa1", "fla") &&
                (it.nameWithoutExtension == base || it.nameWithoutExtension == name)
        }.forEach { it.delete() }
    }

    /** Starts the game from nothing: save data, quick save, auto save and all slots are removed (the save is backed up first). */
    fun wipeGame() {
        wiping = true
        timer.removeCallbacks(tick)
        getSharedPreferences("wipe", MODE_PRIVATE).edit().putBoolean(name, true).apply()
        history.clear()
        // Erasing and relaunching happen in onDestroy, after the core has stopped and can no longer rewrite its save
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (Build.VERSION.SDK_INT >= 33) runCatching {
            getSystemService(android.app.GameManager::class.java)
                ?.setGameState(android.app.GameState(false, android.app.GameState.MODE_NONE))
        }
        if (wiping) {
            eraseProgress()
            incoming?.let { data ->
                runCatching { SaveFiles.apply(filesDir, name, data) }
                // The DS cores read the save from a file next to the game, so they get a copy there as well
                if (ds) runCatching { File(filesDir, name.substringBeforeLast('.') + ".sav").writeBytes(data) }
            }
            getSharedPreferences("wipe", MODE_PRIVATE).edit().remove(name).apply()
            startActivity(Intent(intent))
        }
    }

    fun restart() {
        game.reset()
        applyCheats()
    }

    fun editLayout() = startEditing()
    fun resetLayout() = pad.resetLayout()

    private var startedAt = 0L

    override fun onResume() {
        super.onResume()
        Profile.game = name
        startedAt = SystemClock.elapsedRealtime()
        timer.removeCallbacks(tick)
        timer.postDelayed(tick, 2000)
    }

    /** Applies the user's controller mapping before the game sees the key. */
    private val hover by lazy { HoverLight(resources.displayMetrics.density) }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (::overlay.isInitialized && overlay.visibility == View.VISIBLE) {
            window.decorView.foreground = hover
            hover.touch(event.actionMasked, event.x, event.y)
        } else if (event.actionMasked == MotionEvent.ACTION_DOWN) hover.clear()
        val handled = super.dispatchTouchEvent(event)
        // Closing the menu must not leave light behind over the game
        if (::overlay.isInitialized && overlay.visibility != View.VISIBLE) hover.clear()
        return handled
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val mapped = Gamepad.mapped(this, event.keyCode)
        if (mapped != null && ::overlay.isInitialized && overlay.visibility != View.VISIBLE) {
            if (event.repeatCount == 0) game.sendKeyEvent(event.action, mapped)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        timer.removeCallbacks(tick)
        // The latest picture becomes the game's card art in the library
        frame?.takeIf { on("coverArt") }?.let { shot -> runCatching { file("cover.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 90, it) } } }
        if (::game.isInitialized && startedAt > 0) {
            val times = getSharedPreferences("library", MODE_PRIVATE)
            val total = times.getLong("time.$name", 0) + (SystemClock.elapsedRealtime() - startedAt) / 1000
            times.edit().putLong("time.$name", total).apply()
            PlayLog.played(this, (SystemClock.elapsedRealtime() - startedAt) / 1000)
            startedAt = 0
        }
        if (::game.isInitialized) {
            pad.release()
            if (!wiping && on("autoSave")) runCatching { file("auto").writeBytes(game.serializeState()) }
            if (!wiping) runCatching { game.serializeSRAM().let { if (it.isNotEmpty()) file("srm").writeBytes(it) } }
        }
        val app = applicationContext
        Profile.game = null
        // Back up at most once every ten minutes of leaving a game
        val now = System.currentTimeMillis()
        val last = getSharedPreferences("backup", MODE_PRIVATE).getLong("at", 0)
        if (AutoBackup.folder(app) != null && now - last > 600_000) {
            getSharedPreferences("backup", MODE_PRIVATE).edit().putLong("at", now).apply()
            Thread { AutoBackup.run(app) }.start()
        }
        super.onPause()
    }
}
