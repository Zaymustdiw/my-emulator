package com.zay.emulator

import org.junit.Assert.*
import org.junit.Test

class CheatLibraryTest {
    private val files = listOf(
        "Pokemon - Emerald Version (USA, Europe) (Code Breaker).cht",
        "Pokemon - Emerald Version (Japan) (Code Breaker).cht",
        "Pokemon - Black Version 2 (USA, Europe).cht",
        "Pokemon - Black Version 2 (USA, Europe) (Pokemon - Blaze Black Version 2 (v1.2)).cht",
    )

    @Test
    fun matchesTheSameGameAndKeepsOtherRegionsApart() {
        val (exact, similar) = CheatLibrary.candidates(files, "Pokemon - Emerald Version (USA, Europe)")
        assertEquals(listOf(files[0]), exact)
        assertEquals(listOf(files[1]), similar)
    }

    @Test
    fun doesNotMixUpGameHacksWithTheOriginal() {
        val (exact, _) = CheatLibrary.candidates(files, "Pokemon - Black Version 2 (USA, Europe)")
        assertEquals(listOf(files[2]), exact)
    }

    @Test
    fun searchNeedsEveryWord() {
        assertEquals(2, CheatLibrary.search(files, "pokemon emerald").size)
        assertTrue(CheatLibrary.search(files, "emerald zelda").isEmpty())
    }

    @Test
    fun readsCheatsAndSkipsEntriesWithoutCodes() {
        val text = """
            cheats = 3

            cheat0_desc = "Max Money"
            cheat0_code = "02001234 0000FFFF"
            cheat0_enable = false

            cheat1_desc = "Section"

            cheat2_desc = "Many lines"
            cheat2_code = "94000130+FFFB0000+D2000000+00000000"
            cheat2_enable = false
        """.trimIndent()
        val list = CheatLibrary.parse(text)
        assertEquals(listOf("Max Money", "Many lines"), list.map { it.title })
        assertEquals("02001234+0000FFFF", list[0].code)
        assertEquals("94000130+FFFB0000+D2000000+00000000", list[1].code)
    }
}
