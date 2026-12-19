// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import io.github.theprismsystem.romm.sync.SaveMember
import io.github.theprismsystem.romm.sync.SaveSets
import java.io.File

/**
 * A save travels as files named relative to the SD card's data folder, so the archive can also be
 * unpacked there by hand: the title's `data` folder and its extra data, where some games keep
 * things such as photos.
 */
object AzaharSaveRules {
    private const val UNIQUE_ID_SHIFT = 8
    private const val UNIQUE_ID_MASK = 0xFFFFFFL
    private const val HIGH_SHIFT = 32
    private const val LOW_MASK = 0xFFFFFFFFL
    private val ID = "0".repeat(32)

    fun root(userDirectory: File) = File(userDirectory, "sdmc/Nintendo 3DS/$ID/$ID")

    private fun folders(titleId: Long): List<String> {
        val high = "%08x".format(titleId ushr HIGH_SHIFT)
        val low = "%08x".format(titleId and LOW_MASK)
        val extra = "%08X".format(titleId ushr UNIQUE_ID_SHIFT and UNIQUE_ID_MASK)
        return listOf("title/$high/$low/data", "extdata/00000000/$extra")
    }

    fun members(root: File, titleId: Long): List<SaveMember> = folders(titleId).flatMap { name ->
        val folder = File(root, name)
        folder.walkTopDown().filter { it.isFile }
            .map { SaveMember("$name/${it.relativeTo(folder).invariantSeparatorsPath}", it) }
    }.sortedBy { it.name }

    fun accepts(titleId: Long, name: String): Boolean = SaveSets.isSafeRelative(name) &&
        folders(titleId).any { name.startsWith("$it/") && name.length > it.length + 1 }

    fun stateFile(userDirectory: File, titleId: Long, slot: Int) =
        File(userDirectory, "states/%016X.%02d.cst".format(titleId, slot))
}
