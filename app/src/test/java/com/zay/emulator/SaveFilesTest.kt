package com.zay.emulator

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SaveFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun stripsTheDesmumeFooter() {
        val save = ByteArray(512) { it.toByte() }
        val footer = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:".toByteArray() + ByteArray(40)
        assertArrayEquals(save, SaveFiles.raw(save + footer))
        assertArrayEquals(save, SaveFiles.raw(save))
    }

    @Test
    fun warnsAboutOddSizes() {
        assertNull(SaveFiles.sizeNote(131072, false))
        assertNull(SaveFiles.sizeNote(524288, true))
        assertNotNull(SaveFiles.sizeNote(1000, false))
        assertNotNull(SaveFiles.sizeNote(1000, true))
        assertNotNull(SaveFiles.sizeNote(0, false))
    }

    @Test
    fun readsASaveOutOfAZip() {
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            it.putNextEntry(ZipEntry("readme.txt")); it.write("hi".toByteArray()); it.closeEntry()
            it.putNextEntry(ZipEntry("folder/Emerald.sav")); it.write(ByteArray(32768) { 7 }); it.closeEntry()
        }
        val (name, data) = SaveFiles.read("pack.zip", ByteArrayInputStream(zip.toByteArray()))
        assertEquals("Emerald.sav", name)
        assertEquals(32768, data.size)
    }

    @Test
    fun replacingKeepsTheOldSaveAndSetsAsideTheResumeState() {
        val root = tmp.newFolder()
        java.io.File(root, "g.gba.srm").writeBytes(byteArrayOf(1, 2, 3))
        java.io.File(root, "g.gba.auto").writeBytes(byteArrayOf(9))
        SaveFiles.apply(root, "g.gba", byteArrayOf(4, 5), 1000)
        assertArrayEquals(byteArrayOf(4, 5), java.io.File(root, "g.gba.srm").readBytes())
        assertFalse(java.io.File(root, "g.gba.auto").exists())
        val backups = SaveFiles.backups(root, "g.gba")
        assertEquals(1, backups.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), backups[0].readBytes())
        SaveFiles.restore(root, "g.gba", backups[0], 2000)
        assertArrayEquals(byteArrayOf(1, 2, 3), java.io.File(root, "g.gba.srm").readBytes())
        assertEquals(2, SaveFiles.backups(root, "g.gba").size)
    }

    @Test
    fun keepsOnlyRecentBackups() {
        val root = tmp.newFolder()
        java.io.File(root, "g.gba.srm").writeBytes(byteArrayOf(1))
        for (n in 1..20) SaveFiles.snapshot(root, "g.gba", n * 1000L)
        assertEquals(15, SaveFiles.backups(root, "g.gba").size)
        assertEquals("20000", SaveFiles.backups(root, "g.gba")[0].nameWithoutExtension)
    }
}
