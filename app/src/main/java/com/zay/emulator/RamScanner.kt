package com.zay.emulator

/**
 * Searches game memory using a save state. In mGBA's state layout, IWRAM (32 KB) starts at 0x19000
 * and EWRAM (256 KB) starts at 0x21000.
 */
class RamScanner {
    var width = 2
    var matches: IntArray? = null
        private set
    private var previous = ByteArray(0)

    private val regions = listOf(Triple(0x19000, 0x03000000, 0x8000), Triple(0x21000, 0x02000000, 0x40000))

    fun reset() {
        matches = null
        previous = ByteArray(0)
    }

    private fun offset(address: Int) = regions.first { address >= it.second && address < it.second + it.third }
        .let { it.first + address - it.second }

    fun read(state: ByteArray, address: Int): Long {
        val at = offset(address)
        var value = 0L
        for (i in 0 until width) value = value or ((state[at + i].toLong() and 0xff) shl (8 * i))
        return value
    }

    /** mode: "Equals", "Increased", "Decreased", "Changed" or "Same". */
    fun scan(state: ByteArray, mode: String, target: Long): Int {
        if (state.size < 0x61000) return 0
        val old = previous
        val candidates = matches ?: regions.flatMap { r -> (0 until r.third step width).map { r.second + it } }.toIntArray()
        val keep = IntArray(candidates.size)
        var count = 0
        for (address in candidates) {
            val now = read(state, address)
            val ok = when {
                mode == "Equals" -> now == target
                old.isEmpty() -> true
                mode == "Increased" -> now > read(old, address)
                mode == "Decreased" -> now < read(old, address)
                mode == "Changed" -> now != read(old, address)
                else -> now == read(old, address)
            }
            if (ok) keep[count++] = address
        }
        matches = keep.copyOf(count)
        previous = state
        return count
    }

    /** CodeBreaker code that keeps [value] written at [address]. */
    fun freezeCode(address: Int, value: Long): String = when (width) {
        1 -> "3%07X+%04X".format(address, value and 0xff)
        2 -> "8%07X+%04X".format(address, value and 0xffff)
        else -> "8%07X+%04X+8%07X+%04X".format(address, value and 0xffff, address + 2, (value shr 16) and 0xffff)
    }
}
