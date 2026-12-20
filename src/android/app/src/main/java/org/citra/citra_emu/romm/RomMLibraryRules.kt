// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import io.github.theprismsystem.romm.RomMCatalog
import io.github.theprismsystem.romm.RomMFile
import io.github.theprismsystem.romm.RomMGameLink
import io.github.theprismsystem.romm.RomMGameList
import io.github.theprismsystem.romm.RomMPaths
import kotlinx.serialization.Serializable
import org.citra.citra_emu.model.Game

/** What Azahar read from a streamed game of this size. */
@Serializable
data class RomMGameDetails(
    val sizeBytes: Long,
    val titleId: Long,
    val company: String,
    val regions: String,
    val fileType: String
)

/** How RomM's 3DS games join Azahar's game list. Games are matched by title ID. */
object RomMLibraryRules {
    private val EXTENSIONS = Game.extensions + "cia"
    private val TAG = Regex("""\s*(\([^)]*\)|\[[^\]]*])""")

    private const val UPDATE_HIGH = 0x0004000EL
    private const val DLC_HIGH = 0x0004008CL
    private const val HIGH_SHIFT = 32
    private const val LOW_MASK = 0xFFFFFFFFL

    fun isSupportedFileName(name: String): Boolean = RomMPaths.hasExtension(name, EXTENSIONS)

    /** The title ID as Azahar's folders and settings spell it; null for homebrew without one. */
    fun titleKey(titleId: Long): String? = if (titleId == 0L) null else "%016X".format(titleId)

    /** Whether this is the title ID of an update or DLC, which can't be started. */
    fun isAddOn(titleId: Long): Boolean =
        (titleId ushr HIGH_SHIFT).let { it == UPDATE_HIGH || it == DLC_HIGH }

    /** Whether [addOn] is the title ID of an update or DLC for the game [titleId]. */
    fun isAddOnOf(addOn: Long, titleId: Long): Boolean =
        titleId != 0L && isAddOn(addOn) && addOn and LOW_MASK == titleId and LOW_MASK

    /** RomM's name for the game, else its file name without the extension and tags. */
    fun displayName(file: RomMFile): String = file.romName?.takeIf { it.isNotBlank() }
        ?: file.filename.substringBeforeLast('.').replace(TAG, "").trim().ifEmpty { file.filename }

    private fun gameFor(file: RomMFile, details: RomMGameDetails?) = Game(
        valid = details != null,
        title = displayName(file),
        path = file.path,
        titleId = details?.titleId ?: 0L,
        company = details?.company.orEmpty(),
        regions = details?.regions.orEmpty(),
        fileType = details?.fileType.orEmpty(),
        filename = file.filename
    )

    /** The game at a RomM path; null if the catalog doesn't have it, or for any other path. */
    fun gameAt(path: String, catalog: List<RomMFile>, read: Map<Long, RomMGameDetails>): Game? {
        val id = RomMPaths.fileId(path) ?: return null
        return catalog.firstOrNull { it.fileId == id }?.let { gameFor(it, read[id]) }
    }

    private fun games(catalog: List<RomMFile>, read: Map<Long, RomMGameDetails>): List<Game> =
        catalog.map { gameFor(it, read[it.fileId]) }.filterNot { isAddOn(it.titleId) }

    private fun romIds(catalog: List<RomMFile>) = catalog.associate { it.fileId to it.romId }

    /** The RomM games to add to the list: all except those also on the device. */
    fun remoteGames(
        local: List<Game>,
        catalog: List<RomMFile>,
        read: Map<Long, RomMGameDetails>
    ): List<Game> = RomMGameList
        .hideRemoteDuplicates(local + games(catalog, read), romIds(catalog), { it.path }) {
            titleKey(it.titleId)
        }
        .filter { RomMPaths.isRomMPath(it.path) }

    /**
     * The RomM game that each title ID's saves, updates and DLC belong to. Local games that share
     * their title ID with several RomM games, such as hacks, also have a link by their path.
     */
    fun links(
        local: List<Game>,
        catalog: List<RomMFile>,
        read: Map<Long, RomMGameDetails>
    ): Map<String, RomMGameLink> {
        val remote = games(catalog, read)
        val romIds = romIds(catalog)
        val key = { game: Game -> titleKey(game.titleId) }
        return RomMGameList.linksByKey(remote, romIds, { it.path }, key, compareBy { 0 }) +
            RomMGameList.linksOfLocalGames(
                local.filterNot { RomMPaths.isRomMPath(it.path) } + remote,
                romIds,
                { it.path },
                key
            )
    }
}

/** Which RomM files are a game's updates and DLC. */
object RomMAddOnRules {
    private val CONTAINERS = setOf("cia")

    /**
     * The CIAs in the update and DLC folders of the game's ROM, and those that RomM lists on their
     * own and that were [read] to be an update or DLC for [titleId].
     */
    fun addOns(
        files: List<RomMFile>,
        romId: Long?,
        titleId: Long,
        read: Map<Long, Long>
    ): List<RomMFile> = files.filter { file ->
        RomMPaths.hasExtension(file.filename, CONTAINERS) &&
            (
                (file.romId == romId && file.category in RomMCatalog.ADD_ON_CATEGORIES) ||
                    RomMLibraryRules.isAddOnOf(read[file.fileId] ?: 0L, titleId)
                )
    }
}
