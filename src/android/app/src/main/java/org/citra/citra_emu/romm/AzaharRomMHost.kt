// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import androidx.appcompat.app.AppCompatActivity
import io.github.theprismsystem.romm.RomMHost
import java.io.File
import kotlinx.coroutines.delay
import org.citra.citra_emu.CitraApplication
import org.citra.citra_emu.utils.DirectoryInitialization
import org.citra.citra_emu.utils.ThemeUtil

/** What the RomM kit needs from Azahar. */
object AzaharRomMHost : RomMHost {
    private const val DIRECTORY_POLL_MS = 100L

    /** RomM has a platform of its own for the games that need a New 3DS. */
    override val tabsBySlug = mapOf("3ds" to "3ds", "new-nintendo-3ds" to "3ds")

    override val platformsJson = tabsBySlug.keys.joinToString(",", "[", "]") { "\"$it\"" }

    /**
     * Tuned for the game list reading a little of many games as well as for play: small blocks, so
     * a game's header and icon don't download whole mebibytes, and the download of the whole game
     * only once it has been open a while, as when playing.
     */
    override val engineTuningJson = """{"cache":{"block_size_mib":0.25,"foreground_slots":8,""" +
        """"background_workers":4,"read_ahead":{"maximum_blocks":128},""" +
        """"progressive":{"minimum_open_seconds":5.0,"minimum_read_calls":64}}}"""

    override val supportsSaveStates = true

    /** The app's own folder: Azahar's is one the player picks, which other apps can read too. */
    override fun userDirectory(): File = CitraApplication.appContext.filesDir

    /** Saves are in Azahar's folder, so RomM waits for that one all the same. */
    override fun directoriesReady(): Boolean = DirectoryInitialization.areCitraDirectoriesReady()

    override suspend fun awaitDirectories() {
        while (!directoriesReady()) delay(DIRECTORY_POLL_MS)
    }

    override fun requestLibraryRescan() = RomMLibrary.requestRescan()

    override fun isSupportedFileName(name: String): Boolean =
        RomMLibraryRules.isSupportedFileName(name)

    override fun applyTheme(activity: AppCompatActivity) = ThemeUtil.setTheme(activity)
}
