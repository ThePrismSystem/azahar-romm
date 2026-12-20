// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import io.github.theprismsystem.romm.RomMFile
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RomMGameStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun file(id: Long, size: Long = 100) =
        RomMFile(fileId = id, romId = id, filename = "$id.3ds", sizeBytes = size)

    private val details = RomMGameDetails(100, 0x0004000000164800L, "Nintendo", "Europe", "NCSD")

    @Test
    fun keepsWhatWasReadForTheNextStart() {
        val icon = IntArray(1152) { it * 31 }
        RomMGameStore { folder.root }.apply {
            add(file(1), details, icon)
            save()
        }

        val store = RomMGameStore { folder.root }
        assertEquals(mapOf(1L to details), store.of(listOf(file(1), file(2))))
        assertArrayEquals(icon, store.icon(1))
        assertNull(store.icon(2))
    }

    @Test
    fun aFileThatChangedIsReadAgain() {
        val store = RomMGameStore { folder.root }
        store.add(file(1), details, null)
        assertTrue(store.of(listOf(file(1, size = 101))).isEmpty())
    }

    @Test
    fun aDamagedFileCountsAsEmpty() {
        File(folder.root, "games.json").writeText("{")
        val store = RomMGameStore { folder.root }
        assertTrue(store.of(listOf(file(1))).isEmpty())
        store.add(file(1), details, null)
        store.save()
        assertEquals(1, RomMGameStore { folder.root }.of(listOf(file(1))).size)
    }

    @Test
    fun aGameWithoutAnIconOfItsOwnHasNone() {
        val store = RomMGameStore { folder.root }
        store.add(file(1), details, null)
        assertNull(store.icon(1))
    }
}
