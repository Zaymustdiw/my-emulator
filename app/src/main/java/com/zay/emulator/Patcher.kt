package com.zay.emulator

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

/** Applies IPS, UPS and BPS patches. UPS and BPS carry checksums, so a wrong base game is rejected. */
object Patcher {
    private const val LIMIT = 64 * 1024 * 1024

    fun apply(rom: ByteArray, patch: ByteArray): ByteArray {
        val magic = String(patch, 0, minOf(5, patch.size), Charsets.US_ASCII)
        return when {
            magic == "PATCH" -> ips(rom, patch)
            magic.startsWith("UPS1") -> ups(rom, patch)
            magic.startsWith("BPS1") -> bps(rom, patch)
            else -> throw IllegalArgumentException("Not an IPS, UPS or BPS patch")
        }
    }

    private fun byte(b: ByteArray, at: Int) = b[at].toInt() and 0xff

    private fun ips(rom: ByteArray, p: ByteArray): ByteArray {
        var out = rom.copyOf()
        var end = rom.size
        var i = 5
        fun big(count: Int): Int {
            var v = 0
            repeat(count) { v = (v shl 8) or byte(p, i++) }
            return v
        }
        fun room(size: Int) {
            if (size > out.size) out = out.copyOf(maxOf(size, out.size * 2))
            end = maxOf(end, size)
        }
        while (true) {
            if (i + 3 <= p.size && String(p, i, 3, Charsets.US_ASCII) == "EOF") break
            val offset = big(3)
            var length = big(2)
            if (length == 0) {
                length = big(2)
                val value = p[i++]
                room(offset + length)
                out.fill(value, offset, offset + length)
            } else {
                room(offset + length)
                p.copyInto(out, offset, i, i + length)
                i += length
            }
        }
        return out.copyOf(end)
    }

    private class Reader(val p: ByteArray, var at: Int) {
        fun next() = p[at++].toInt() and 0xff

        fun number(): Long {
            var value = 0L
            var shift = 1L
            while (true) {
                val x = next()
                value += (x and 0x7f) * shift
                if (x and 0x80 != 0) return value
                shift = shift shl 7
                value += shift
            }
        }

        fun size(): Int = number().also { require(it in 0..LIMIT) { "Patch sizes are not believable" } }.toInt()
    }

    private fun crc(data: ByteArray, length: Int = data.size) = CRC32().apply { update(data, 0, length) }.value

    private fun stored(p: ByteArray, at: Int) = (0..3).fold(0L) { a, k -> a or (byte(p, at + k).toLong() shl (8 * k)) }

    private fun check(rom: ByteArray, p: ByteArray, out: ByteArray) {
        require(crc(rom) == stored(p, p.size - 12)) { "This patch is for a different base game" }
        require(crc(out) == stored(p, p.size - 8)) { "The patched result failed its checksum" }
    }

    private fun ups(rom: ByteArray, p: ByteArray): ByteArray {
        require(crc(p, p.size - 4) == stored(p, p.size - 4)) { "The patch file is damaged" }
        val r = Reader(p, 4)
        r.size()
        val out = rom.copyOf(r.size())
        var position = 0
        while (r.at < p.size - 12) {
            position += r.size()
            while (true) {
                val x = r.next()
                if (position < out.size) out[position] = (out[position].toInt() xor x).toByte()
                position++
                if (x == 0) break
            }
        }
        check(rom, p, out)
        return out
    }

    private fun bps(rom: ByteArray, p: ByteArray): ByteArray {
        require(crc(p, p.size - 4) == stored(p, p.size - 4)) { "The patch file is damaged" }
        val r = Reader(p, 4)
        r.size()
        val out = ByteArray(r.size())
        // Skip the metadata. Read its length first, because reading it also moves the position.
        val metadata = r.size()
        r.at += metadata
        var at = 0
        var source = 0
        var target = 0
        while (r.at < p.size - 12) {
            val data = r.number()
            val length = (data shr 2).toInt() + 1
            when ((data and 3).toInt()) {
                0 -> repeat(length) { out[at] = rom[at]; at++ }
                1 -> repeat(length) { out[at++] = p[r.at++] }
                2 -> {
                    val move = r.number()
                    source += (if (move and 1 == 1L) -(move shr 1) else move shr 1).toInt()
                    repeat(length) { out[at++] = rom[source++] }
                }
                else -> {
                    val move = r.number()
                    target += (if (move and 1 == 1L) -(move shr 1) else move shr 1).toInt()
                    repeat(length) { out[at++] = out[target++] }
                }
            }
        }
        check(rom, p, out)
        return out
    }
}
