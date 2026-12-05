package com.zay.emulator

/**
 * Reads item names from a Generation 3 style game file. Each table entry is 44 bytes:
 * a 14 byte name followed by the entry's own number, which is how the table is located.
 */
object ItemNames {
    private const val ENTRY = 44

    private fun u16(b: ByteArray, at: Int) = (b[at].toInt() and 0xff) or ((b[at + 1].toInt() and 0xff) shl 8)

    private fun letter(code: Int): Char? = when (code) {
        0x00 -> ' '
        0x1B -> 'é'
        in 0xA1..0xAA -> '0' + (code - 0xA1)
        0xAB -> '!'
        0xAC -> '?'
        0xAD -> '.'
        0xAE -> '-'
        0xB4 -> '\''
        0xBA -> '/'
        in 0xBB..0xD4 -> 'A' + (code - 0xBB)
        in 0xD5..0xEE -> 'a' + (code - 0xD5)
        else -> null
    }

    private fun name(rom: ByteArray, at: Int): String {
        val out = StringBuilder()
        for (i in 0 until 14) {
            val code = rom[at + i].toInt() and 0xff
            if (code == 0xFF) break
            out.append(letter(code) ?: ' ')
        }
        return out.toString().trim()
    }

    fun read(rom: ByteArray): Map<Int, String> {
        // Look for entries 1 to 20 numbered in order, 44 bytes apart
        var at = 14
        val last = rom.size - ENTRY * 21
        while (at < last) {
            if (u16(rom, at) == 1 && (2..20).all { u16(rom, at + (it - 1) * ENTRY) == it }) {
                val first = at - 14
                val names = linkedMapOf<Int, String>()
                var id = 1
                var gap = 0
                while (id < 1200 && first + id * ENTRY <= rom.size && gap < 40) {
                    val entry = first + (id - 1) * ENTRY
                    // Unused slots do not carry their own number
                    if (u16(rom, entry + 14) == id) {
                        val value = name(rom, entry)
                        if (value.isNotEmpty() && !value.startsWith("?")) names[id] = value
                        gap = 0
                    } else gap++
                    id++
                }
                return names
            }
            at += 2
        }
        return emptyMap()
    }
}
