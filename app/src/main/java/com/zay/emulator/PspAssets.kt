package com.zay.emulator

import android.content.Context
import java.io.File
import java.util.zip.ZipInputStream

/** The PSP core needs a folder of support files (fonts, compatibility data). They ship inside the app and are unpacked once. */
object PspAssets {
    private fun folder(context: Context) = File(context.filesDir, "PPSSPP")

    fun available(context: Context) = runCatching { context.assets.open("PPSSPP.zip").close(); true }.getOrDefault(false)

    /** Returns false when the support files are not part of this build. */
    fun ensure(context: Context): Boolean {
        val marker = File(folder(context), "compat.ini")
        if (marker.exists()) return true
        val stream = runCatching { context.assets.open("PPSSPP.zip") }.getOrNull() ?: return false
        val base = context.filesDir.canonicalPath
        runCatching {
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val name = entry.name.removePrefix("./")
                    val out = File(context.filesDir, if (name.startsWith("PPSSPP/")) name else "PPSSPP/$name")
                    // Never write outside the app folder
                    if (out.canonicalPath.startsWith(base)) {
                        if (entry.isDirectory) out.mkdirs()
                        else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
                    }
                    entry = zip.nextEntry
                }
            }
        }
        return marker.exists()
    }
}
