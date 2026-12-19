// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import io.github.theprismsystem.romm.RomMFile
import org.junit.Assert.assertEquals
import org.junit.Test

class RomMAddOnRulesTest {
    private val title = 0x0004000000164800L
    private val update = 0x0004000E00164800L
    private val dlc = 0x0004008C00164800L

    private fun file(id: Long, romId: Long, name: String, category: String? = null) = RomMFile(
        fileId = id,
        romId = romId,
        filename = name,
        sizeBytes = 1,
        platformSlug = "3ds",
        category = category
    )

    private fun ids(files: List<RomMFile>) = files.map { it.fileId }

    @Test
    fun takesTheCiasInTheGamesUpdateAndDlcFolders() {
        val files = listOf(
            file(1, 10, "Game.3ds"),
            file(2, 10, "Game (Update).cia", "update"),
            file(3, 10, "Game (DLC).cia", "dlc"),
            file(4, 10, "readme.txt", "update"),
            file(5, 10, "Game (Hack).cia", "hack"),
            file(6, 11, "Other (Update).cia", "update")
        )
        assertEquals(listOf(2L, 3L), ids(RomMAddOnRules.addOns(files, 10, title, emptyMap())))
    }

    @Test
    fun takesUpdatesAndDlcThatAreEntriesOfTheirOwn() {
        val files = listOf(
            file(1, 10, "Game.3ds"),
            file(2, 20, "Game (Update).cia"),
            file(3, 21, "Game (DLC).cia"),
            file(4, 22, "Other (Update).cia")
        )
        val read = mapOf(1L to title, 2L to update, 3L to dlc, 4L to update + 0x100)
        assertEquals(listOf(2L, 3L), ids(RomMAddOnRules.addOns(files, 10, title, read)))
        assertEquals(listOf(2L, 3L), ids(RomMAddOnRules.addOns(files, null, title, read)))
    }

    @Test
    fun aGameWithoutATitleIdOnlyHasItsFolders() {
        val files = listOf(file(2, 20, "Homebrew (Update).cia"))
        val addOns = RomMAddOnRules.addOns(files, 10, 0, mapOf(2L to update))
        assertEquals(emptyList<Long>(), ids(addOns))
    }
}
