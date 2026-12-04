package com.zay.emulator

import android.app.AlertDialog
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import java.io.File

class GameActivity : ComponentActivity() {
    private lateinit var game: GLRetroView
    private lateinit var pad: GamePad
    private lateinit var name: String
    private val prefs by lazy { getSharedPreferences("cheats", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        name = intent.getStringExtra("rom") ?: return finish()

        val data = GLRetroViewData(this).apply {
            coreFilePath = "${applicationInfo.nativeLibraryDir}/libmgba.so"
            gameFilePath = File(filesDir, "roms/$name").absolutePath
            saveRAMState = file("srm").takeIf { it.exists() }?.readBytes()
        }
        game = GLRetroView(this, data)
        lifecycle.addObserver(game)
        pad = GamePad(this) { action, key -> game.sendKeyEvent(action, key) }

        val bar = LinearLayout(this)
        fun tool(text: String, onClick: (TextView) -> Unit) = label(text, 15f).apply {
            gravity = Gravity.CENTER
            background = rounded(CARD)
            setPadding(0, dp(10), 0, dp(10))
            setOnClickListener { onClick(this) }
            bar.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
        }
        tool("☰ Menu") { menu() }
        tool("⏩ 1x") {
            game.frameSpeed = when (game.frameSpeed) { 1 -> 2; 2 -> 4; else -> 1 }
            it.text = "⏩ ${game.frameSpeed}x"
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            addView(game, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar)
            addView(pad, LinearLayout.LayoutParams(-1, 0, 1.1f))
        }
        setContentView(root)

        // Cheats can only be applied once the game is running
        var applied = false
        game.postDelayed({ if (!applied) { applied = true; applyCheat() } }, 1500)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = menu()
        })
    }

    private fun file(ext: String) = File(filesDir, "$name.$ext")
    // Slot 1 keeps the file name used by the first version
    private fun slot(n: Int) = file(if (n == 1) "state" else "state$n")
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun menu() {
        pad.release()
        game.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        val items = arrayOf("Resume", "Save state", "Load state", "Cheat code", "Restart game", "Exit to library")
        AlertDialog.Builder(this).setTitle(name.substringBeforeLast('.'))
            .setItems(items) { _, i ->
                when (i) {
                    1 -> slots(true)
                    2 -> slots(false)
                    3 -> cheat()
                    4 -> game.reset()
                    5 -> finish()
                }
                if (i == 0 || i == 4) play()
            }
            .setOnCancelListener { play() }
            .show()
    }

    private fun play() {
        game.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
    }

    private fun slots(saving: Boolean) {
        val items = Array(3) { "Slot ${it + 1}" + if (slot(it + 1).exists()) "  •  used" else "  •  empty" }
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

    override fun onPause() {
        if (::game.isInitialized) {
            pad.release()
            runCatching { game.serializeSRAM().let { if (it.isNotEmpty()) file("srm").writeBytes(it) } }
        }
        super.onPause()
    }
}
