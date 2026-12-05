package com.zay.emulator

/** Reads and edits a battery save, keeping Generation 3 style sector checksums valid. */
class SaveData(val bytes: ByteArray) {
    fun u16(at: Int) = (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8)
    private fun u32(at: Int) = u16(at).toLong() or (u16(at + 2).toLong() shl 16)

    fun read(at: Int, width: Int): Long {
        var value = 0L
        for (i in 0 until width) value = value or ((bytes[at + i].toLong() and 0xff) shl (8 * i))
        return value
    }

    private fun isSector(start: Int) = start + 0x1000 <= bytes.size && u32(start + 0xFF8) == 0x08012025L

    val hasChecksums = (0 until bytes.size / 0x1000).any { isSector(it * 0x1000) }

    // The game keeps two copies and loads the one with the higher save counter
    private val newest = (0 until minOf(28, bytes.size / 0x1000)).map { it * 0x1000 }.filter { isSector(it) }
        .maxOfOrNull { u32(it + 0xFFC) }

    fun isCurrent(at: Int): Boolean {
        val start = at / 0x1000 * 0x1000
        return !hasChecksums || (isSector(start) && at < 28 * 0x1000 && u32(start + 0xFFC) == newest)
    }

    private fun checksum(start: Int, length: Int): Int {
        var sum = 0
        for (i in 0 until length step 4) sum += u32(start + i).toInt()
        return ((sum ushr 16) + sum) and 0xffff
    }

    /** Sector data sizes differ between games, so find the size that matches the stored checksum. */
    private fun coveredLength(start: Int): Int? {
        val stored = u16(start + 0xFF6)
        var sum = 0
        var found: Int? = null
        for (i in 0 until 0xFF4 step 4) {
            sum += u32(start + i).toInt()
            if (((sum ushr 16) + sum) and 0xffff == stored) found = i + 4
        }
        return found
    }

    fun write(at: Int, width: Int, value: Long) {
        val start = at / 0x1000 * 0x1000
        val length = if (isSector(start)) coveredLength(start) else null
        require(!isSector(start) || length != null) { "This sector's checksum cannot be worked out" }
        for (i in 0 until width) bytes[at + i] = (value shr (8 * i)).toByte()
        if (length != null && at - start < length) {
            val sum = checksum(start, length)
            bytes[start + 0xFF6] = sum.toByte()
            bytes[start + 0xFF7] = (sum shr 8).toByte()
        }
    }

    fun search(value: Long, width: Int, among: List<Int>?): List<Int> =
        (among ?: (0..bytes.size - width step width).filter { isCurrent(it) }).filter { read(it, width) == value }

    /** Finds bag slots: an item number followed by its count. Returns the offsets of the counts. */
    fun findItem(item: Int): List<Int> =
        (0..bytes.size - 4 step 4).filter { isCurrent(it) && u16(it) == item }.map { it + 2 }
}
