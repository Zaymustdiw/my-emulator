package com.zay.emulator

import org.junit.Assert.assertEquals
import org.junit.Test

class SaveDataTest {
    private fun put(b: ByteArray, at: Int, v: Long, n: Int) { for (i in 0 until n) b[at + i] = (v shr (8 * i)).toByte() }

    private fun sum(b: ByteArray): Long {
        var s = 0
        for (i in 0 until 0xF80 step 4) s += (0..3).fold(0) { a, k -> a or ((b[i + k].toInt() and 0xff) shl (8 * k)) }
        return (((s ushr 16) + s) and 0xffff).toLong()
    }

    @Test
    fun editsScrambledItemAndKeepsChecksum() {
        val b = ByteArray(0x20000)
        put(b, 0x100, 68, 2)
        put(b, 0x102, (1 xor 0xBEEF).toLong(), 2)
        put(b, 0x200, 0x12345678, 4)
        put(b, 0xFF8, 0x08012025, 4)
        put(b, 0xFFC, 5, 4)
        put(b, 0xFF6, sum(b), 2)
        val data = SaveData(b)
        assertEquals(listOf(0x102), data.findItem(68))
        data.write(0x102, 2, (999 xor 0xBEEF).toLong())
        assertEquals((999 xor 0xBEEF), data.u16(0x102))
        assertEquals(sum(b), data.u16(0xFF6).toLong())
    }
}

class ItemNamesTest {
    @Test
    fun readsNamesFromATable() {
        val rom = ByteArray(8000)
        for (id in 1..30) {
            val at = 400 + (id - 1) * 44
            rom[at] = (0xBB + id % 26).toByte()
            rom[at + 1] = 0xFF.toByte()
            rom[at + 14] = id.toByte()
        }
        val names = ItemNames.read(rom)
        assertEquals(30, names.size)
        assertEquals("B", names[1])
    }
}
