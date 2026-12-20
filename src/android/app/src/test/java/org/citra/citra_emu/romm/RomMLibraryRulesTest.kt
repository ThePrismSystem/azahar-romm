// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import io.github.theprismsystem.romm.RomMFile
import org.citra.citra_emu.model.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RomMLibraryRulesTest {
    private val sunTitle = 0x0004000000164800L
    private val moonTitle = 0x0004000000175E00L

    private fun file(
        id: Long,
        name: String,
        romId: Long = id,
        category: String? = null,
        romName: String? = null
    ) = RomMFile(
        fileId = id,
        romId = romId,
        filename = name,
        sizeBytes = 1,
        platformSlug = "3ds",
        category = category,
        romName = romName
    )

    private fun details(titleId: Long) = RomMGameDetails(
        sizeBytes = 1,
        titleId = titleId,
        company = "Nintendo",
        regions = "Europe",
        fileType = "NCSD"
    )

    private fun local(titleId: Long, path: String) = Game(
        title = "Local",
        path = path,
        titleId = titleId,
        filename = path.substringAfterLast('/')
    )

    @Test
    fun playsGamesAndCiasButNoOtherFiles() {
        assertTrue(RomMLibraryRules.isSupportedFileName("Pokemon Sun (Europe).3ds"))
        assertTrue(RomMLibraryRules.isSupportedFileName("Pokemon Sun.CCI"))
        assertTrue(RomMLibraryRules.isSupportedFileName("Pokemon Gold Version.cia"))
        assertFalse(RomMLibraryRules.isSupportedFileName("Pokemon Sun.zip"))
        assertFalse(RomMLibraryRules.isSupportedFileName("cover.png"))
    }

    @Test
    fun aGameThatWasNotReadYetIsListedByItsName() {
        val catalog = listOf(
            file(1, "Pokemon Sun (Europe) (En,Ja).3ds", romName = "Pokémon Sun"),
            file(2, "Homebrew Thing (v1.2).3dsx")
        )
        val games = RomMLibraryRules.remoteGames(emptyList(), catalog, emptyMap())
        assertEquals(listOf("Pokémon Sun", "Homebrew Thing"), games.map { it.title })
        assertEquals("romm://1/Pokemon Sun (Europe) (En,Ja).3ds", games[0].path)
        assertEquals("Pokemon Sun (Europe) (En,Ja).3ds", games[0].filename)
        assertEquals(0L, games[0].titleId)
        assertFalse(games[0].valid)
    }

    @Test
    fun aGameThatWasReadHasItsDetails() {
        val catalog = listOf(file(1, "Pokemon Sun.3ds", romName = "Pokémon Sun"))
        val game = RomMLibraryRules
            .remoteGames(emptyList(), catalog, mapOf(1L to details(sunTitle))).single()
        assertTrue(game.valid)
        assertEquals(sunTitle, game.titleId)
        assertEquals("Pokémon Sun", game.title)
        assertEquals("Nintendo", game.company)
        assertEquals("Europe", game.regions)
        assertEquals("NCSD", game.fileType)
        assertFalse(game.isInsertable)
        assertNull(game.icon)
    }

    @Test
    fun aLocalGameHidesTheRomMCopy() {
        val catalog = listOf(file(1, "Pokemon Sun.3ds"), file(2, "Pokemon Moon.3ds"))
        val read = mapOf(1L to details(sunTitle), 2L to details(moonTitle))
        val games = listOf(local(sunTitle, "!/storage/roms/Pokemon Sun.3ds"))
        assertEquals(
            listOf("romm://2/Pokemon Moon.3ds"),
            RomMLibraryRules.remoteGames(games, catalog, read).map { it.path }
        )
        assertEquals(1L, RomMLibraryRules.links(games, catalog, read)["0004000000164800"]?.romId)
    }

    @Test
    fun aHackStaysListedBesideTheLocalOriginal() {
        val catalog = listOf(
            file(1, "Pokemon Sun (Europe).3ds"),
            file(2, "Pokemon Photonic Sun (Hack).3ds")
        )
        val read = mapOf(1L to details(sunTitle), 2L to details(sunTitle))
        val path = "!/storage/roms/Pokemon Sun (Europe).3ds"
        val games = listOf(local(sunTitle, path))
        assertEquals(
            listOf("romm://2/Pokemon Photonic Sun (Hack).3ds"),
            RomMLibraryRules.remoteGames(games, catalog, read).map { it.path }
        )
        assertEquals(1L, RomMLibraryRules.links(games, catalog, read)[path]?.romId)
    }

    @Test
    fun updatesAndDlcAreNotGames() {
        val catalog = listOf(
            file(1, "Pokemon Sun.3ds"),
            file(2, "Pokemon Sun (Update).cia"),
            file(3, "Some Game (DLC).cia")
        )
        val read = mapOf(
            1L to details(sunTitle),
            2L to details(0x0004000E00164800L),
            3L to details(0x0004008C00164800L)
        )
        val games = RomMLibraryRules.remoteGames(emptyList(), catalog, read)
        assertEquals(listOf("romm://1/Pokemon Sun.3ds"), games.map { it.path })
        assertEquals(setOf("0004000000164800"), RomMLibraryRules.links(games, catalog, read).keys)
    }

    @Test
    fun findsTheGameAShortcutOpens() {
        val catalog = listOf(file(1, "What's #1? 100% (v1.2).3ds", romName = "What's #1?"))
        val read = mapOf(1L to details(sunTitle))
        val game = RomMLibraryRules.gameAt(catalog[0].path, catalog, read)
        assertEquals("What's #1?", game?.title)
        assertEquals(sunTitle, game?.titleId)
        assertNull(RomMLibraryRules.gameAt("romm://9/Gone.3ds", catalog, read))
        assertNull(RomMLibraryRules.gameAt("content://games/Sun.3ds", catalog, read))
    }

    @Test
    fun theTitleIdNamesAGameOnTheDevice() {
        assertEquals("0004000000164800", RomMLibraryRules.titleKey(sunTitle))
        assertNull(RomMLibraryRules.titleKey(0))
    }
}
