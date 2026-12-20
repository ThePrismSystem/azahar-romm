// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.sync.SaveAdapter
import io.github.theprismsystem.romm.sync.SaveMember
import io.github.theprismsystem.romm.sync.SaveTarget
import java.io.File
import org.citra.citra_emu.NativeLibrary

/** Azahar's saves for the RomM kit: save data, extra data and save states of each game. */
object AzaharSaveAdapter : SaveAdapter {
    private const val HEX = 16

    override val emulator = "azahar"

    /** Slot 0 is the quick save, which stays on the device. */
    override val stateSlots = 10

    override fun target(path: String): SaveTarget? {
        val game = RomMLibrary.gameFor(path) ?: return null
        val key = RomMLibraryRules.titleKey(game.titleId) ?: return null
        val romId = RomMManager.romIdFor(path, key) ?: return null
        val fileName = RomMManager.fileForPath(path)?.filename
            ?: RomMManager.linkFor(path, key)?.fileName?.ifEmpty { null }
            ?: key
        return SaveTarget(key, romId, game.title, fileName.substringBeforeLast('.'))
    }

    override fun saveRoot(target: SaveTarget): File = AzaharSaveRules.root(userDirectory())

    override fun saveMembers(target: SaveTarget): List<SaveMember> =
        AzaharSaveRules.members(saveRoot(target), titleId(target))

    override fun accepts(target: SaveTarget, entryName: String): Boolean =
        AzaharSaveRules.accepts(titleId(target), entryName)

    override fun stateFile(target: SaveTarget, slot: Int): File =
        AzaharSaveRules.stateFile(userDirectory(), titleId(target), slot)

    private fun titleId(target: SaveTarget): Long = target.key.toLong(HEX)

    private fun userDirectory() = File(NativeLibrary.getUserDirectory())
}
