package com.zay.emulator

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class GameInfoTest {
    @Test
    fun readsDatabaseEntries() {
        val text = """
            clrmamepro (
            	name "Header"
            )
            game (
            	name "Pokemon - Emerald Version (USA, Europe)"
            	rom ( name "x.gba" size 1 crc 1f1c08fb md5 AA )
            )
        """.trimIndent()
        assertEquals(mapOf("1F1C08FB" to "Pokemon - Emerald Version (USA, Europe)"), Dat.read(text.lineSequence(), "name"))
    }

    @Test
    fun comparesNamesLoosely() {
        assertEquals("pokemonemerald", Dat.plain("Pokemon - Emerald Version (USA, Europe)"))
        assertEquals("pokemonemerald", Dat.plain("Pok\u00e9mon Emerald"))
    }

    @Test
    fun splitsASessionAtMidnight() {
        val end = Calendar.getInstance().apply { clear(); set(2026, 0, 10, 0, 10) }.timeInMillis
        assertEquals(mapOf("2026-01-10" to 600L, "2026-01-09" to 300L), PlayLog.split(end, 900))
    }
}

class GamesTest {
    @Test
    fun recognisesGameFiles() {
        assertEquals(true, Games.isGame("Pokemon Black 2.NDS"))
        assertEquals(true, Games.isDs("a.nds"))
        assertEquals(false, Games.isDs("a.gba"))
        assertEquals(false, Games.isGame("notes.txt"))
        assertEquals("GBA", Games.system("a.gba"))
    }

    @Test
    fun recognisesPspDiscs() {
        assertEquals(true, Games.isGame("Crisis Core.ISO"))
        assertEquals(true, Games.isPsp("a.cso"))
        assertEquals(true, Games.isPsp("EBOOT.PBP"))
        assertEquals(false, Games.isPsp("a.nds"))
        assertEquals("PSP", Games.system("Game.iso"))
        assertEquals("DS", Games.system("Game.nds"))
    }
}
