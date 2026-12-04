package com.zay.emulator

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import java.io.File

class MainActivity : ComponentActivity() {
    private var game: GLRetroView? = null
    private var gameName = ""

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) start(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(Button(this).apply {
            text = "Open GBA game (.gba)"
            setOnClickListener { picker.launch(arrayOf("*/*")) }
        })
    }

    private fun start(uri: Uri) {
        val name = contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        } ?: "game.gba"
        if (!name.endsWith(".gba", true)) return toast("Pick an unzipped .gba file")
        gameName = File(name).name

        val rom = File(cacheDir, gameName)
        contentResolver.openInputStream(uri)!!.use { input -> rom.outputStream().use { input.copyTo(it) } }

        val data = GLRetroViewData(this).apply {
            coreFilePath = "${applicationInfo.nativeLibraryDir}/libmgba.so"
            gameFilePath = rom.absolutePath
            saveRAMState = file("srm").takeIf { it.exists() }?.readBytes()
        }
        val view = GLRetroView(this, data)
        game = view
        lifecycle.addObserver(view)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(controls())
        setContentView(root)
    }

    private fun file(ext: String) = File(filesDir, "$gameName.$ext")
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun row(vararg buttons: Button) = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        buttons.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun key(label: String, vararg codes: Int) = Button(this).apply {
        text = label
        setOnTouchListener { _, e ->
            val action = when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> KeyEvent.ACTION_DOWN
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> KeyEvent.ACTION_UP
                else -> null
            }
            if (action != null) codes.forEach { game?.sendKeyEvent(action, it) }
            true
        }
    }

    private fun gap() = Button(this).apply { visibility = android.view.View.INVISIBLE }

    private fun controls() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        isMotionEventSplittingEnabled = true
        addView(row(button("Save") { save() }, button("Load") { load() },
            button("Speed 1x") {}.also { b ->
                b.setOnClickListener {
                    val g = game ?: return@setOnClickListener
                    g.frameSpeed = if (g.frameSpeed == 1) 2 else if (g.frameSpeed == 2) 4 else 1
                    b.text = "Speed ${g.frameSpeed}x"
                }
            },
            button("Cheat") { cheat() }))
        addView(row(key("L", KeyEvent.KEYCODE_BUTTON_L1), gap(), gap(), key("R", KeyEvent.KEYCODE_BUTTON_R1)))
        addView(row(gap(), key("▲", KeyEvent.KEYCODE_DPAD_UP), gap(), gap(), gap(), gap()))
        addView(row(key("◀", KeyEvent.KEYCODE_DPAD_LEFT), gap(), key("▶", KeyEvent.KEYCODE_DPAD_RIGHT),
            gap(), key("B", KeyEvent.KEYCODE_BUTTON_B), key("A", KeyEvent.KEYCODE_BUTTON_A)))
        addView(row(gap(), key("▼", KeyEvent.KEYCODE_DPAD_DOWN), gap(), gap(), gap(), gap()))
        addView(row(key("SELECT", KeyEvent.KEYCODE_BUTTON_SELECT), key("START", KeyEvent.KEYCODE_BUTTON_START)))
    }

    private fun save() = runCatching { file("state").writeBytes(game!!.serializeState()) }
        .fold({ toast("State saved") }, { toast("Save failed") })

    private fun load() {
        val state = file("state")
        if (!state.exists()) return toast("No saved state yet")
        toast(if (game?.unserializeState(state.readBytes()) == true) "State loaded" else "Load failed")
    }

    private fun cheat() {
        val input = EditText(this).apply { hint = "Cheat code (join lines with +)" }
        AlertDialog.Builder(this).setTitle("Cheat").setView(input)
            .setPositiveButton("Enable") { _, _ ->
                val code = input.text.toString().trim()
                if (code.isNotEmpty()) game?.setCheat(0, true, code)
            }
            .setNegativeButton("Off") { _, _ -> game?.setCheat(0, false, "") }
            .show()
    }

    // Keep the in-game battery save when leaving the app
    override fun onPause() {
        runCatching { game?.serializeSRAM()?.let { if (it.isNotEmpty()) file("srm").writeBytes(it) } }
        super.onPause()
    }
}
