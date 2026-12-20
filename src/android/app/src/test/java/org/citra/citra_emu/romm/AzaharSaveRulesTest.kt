// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AzaharSaveRulesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val title = 0x0004000000055D00L
    private val save = "title/00040000/00055d00/data"
    private val extra = "extdata/00000000/0000055D"

    private fun write(name: String) = File(folder.root, name).apply {
        parentFile!!.mkdirs()
        writeText(name)
    }

    @Test
    fun aSaveIsTheSaveDataAndTheExtraData() {
        val main = write("$save/00000001/main")
        write("$save/00000001.metadata")
        write("$extra/user/boxes")
        write("$extra/metadata")
        write("title/00040000/00055d00/content/00000000.app")
        write("title/00040000/00055e00/data/00000001/main")
        write("extdata/00000000/0000055E/user/boxes")

        val members = AzaharSaveRules.members(folder.root, title)
        assertEquals(
            listOf(
                "$extra/metadata",
                "$extra/user/boxes",
                "$save/00000001.metadata",
                "$save/00000001/main"
            ),
            members.map { it.name }
        )
        assertEquals(main, members.last().file)
    }

    @Test
    fun aGameWithoutASaveHasNoMembers() {
        assertTrue(AzaharSaveRules.members(folder.root, title).isEmpty())
    }

    @Test
    fun onlyFilesOfTheGamesOwnSaveAreAccepted() {
        assertTrue(AzaharSaveRules.accepts(title, "$save/00000001/main"))
        assertTrue(AzaharSaveRules.accepts(title, "$extra/user/boxes"))
        assertFalse(AzaharSaveRules.accepts(title, "$save/"))
        assertFalse(AzaharSaveRules.accepts(title, "$save/../content/00000000.app"))
        assertFalse(AzaharSaveRules.accepts(title, "title/00040000/00055d00/content/00000000.app"))
        assertFalse(AzaharSaveRules.accepts(title, "title/00040000/00055e00/data/00000001/main"))
        assertFalse(AzaharSaveRules.accepts(title, "/$save/00000001/main"))
    }

    @Test
    fun theFolderIsTheSdCardInTheUserDirectory() {
        val zeros = "0".repeat(32)
        assertEquals(
            File("/storage/azahar/sdmc/Nintendo 3DS/$zeros/$zeros"),
            AzaharSaveRules.root(File("/storage/azahar"))
        )
    }

    @Test
    fun saveStatesAreNamedAsAzaharNamesThem() {
        assertEquals(
            File("/storage/azahar/states/0004000000055D00.03.cst"),
            AzaharSaveRules.stateFile(File("/storage/azahar"), title, 3)
        )
    }
}
