package com.zay.emulator

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

class PatcherTest {
    private val rom = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)

    private fun ByteArrayOutputStream.number(value: Int) {
        var v = value
        while (true) {
            val x = v and 0x7f
            v = v shr 7
            if (v == 0) { write(0x80 or x); return }
            write(x)
            v--
        }
    }

    private fun ByteArrayOutputStream.crc(data: ByteArray) {
        val c = CRC32().apply { update(data) }.value
        for (i in 0..3) write((c shr (8 * i)).toInt() and 0xff)
    }

    @Test
    fun ipsWritesRunsAndGrows() {
        val patch = "PATCH".toByteArray() + byteArrayOf(0, 0, 1, 0, 2, 9, 9, 0, 0, 8, 0, 0, 0, 3, 7) + "EOF".toByteArray()
        assertArrayEquals(byteArrayOf(1, 9, 9, 4, 5, 6, 7, 8, 7, 7, 7), Patcher.apply(rom, patch))
    }

    @Test
    fun upsAppliesAndRejectsWrongBase() {
        val want = rom.copyOf().also { it[2] = 42 }
        val out = ByteArrayOutputStream()
        out.write("UPS1".toByteArray())
        out.number(8)
        out.number(8)
        out.number(2)
        out.write(3 xor 42)
        out.write(0)
        out.crc(rom)
        out.crc(want)
        out.crc(out.toByteArray())
        assertArrayEquals(want, Patcher.apply(rom, out.toByteArray()))
        assertThrows(IllegalArgumentException::class.java) { Patcher.apply(ByteArray(8), out.toByteArray()) }
    }

    @Test
    fun bpsAppliesAllCommands() {
        // source read 2, new bytes 2, copy 2 from source offset 6, copy 2 from the output start
        val want = byteArrayOf(1, 2, 50, 51, 7, 8, 1, 2)
        val out = ByteArrayOutputStream()
        out.write("BPS1".toByteArray())
        out.number(8)
        out.number(8)
        out.number(0)
        out.number((1 shl 2) or 0)
        out.number((1 shl 2) or 1)
        out.write(50)
        out.write(51)
        out.number((1 shl 2) or 2)
        out.number(6 shl 1)
        out.number((1 shl 2) or 3)
        out.number(0)
        out.crc(rom)
        out.crc(want)
        out.crc(out.toByteArray())
        assertArrayEquals(want, Patcher.apply(rom, out.toByteArray()))
    }
}
