// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Log
import android.widget.Toast
import io.github.theprismsystem.romm.R as KitR
import io.github.theprismsystem.romm.RomMCovers
import io.github.theprismsystem.romm.RomMFile
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.RomMPaths
import io.github.theprismsystem.romm.sync.RomMSaveSync
import io.github.theprismsystem.romm.sync.SavePickerHost
import io.github.theprismsystem.romm.ui.RomMSettingsActivity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.citra.citra_emu.R
import org.citra.citra_emu.activities.EmulationActivity
import org.citra.citra_emu.model.Game
import org.citra.citra_emu.model.GameInfo
import org.citra.citra_emu.model.HomeSetting
import org.citra.citra_emu.utils.GameHelper

/** Azahar's side of the RomM library: RomM games in the game list and what is known about them. */
object RomMLibrary {
    private const val TAG = "RomM"
    private const val READ_AT_ONCE = 4

    private val store = RomMGameStore { RomMManager.rommDirectory() }
    private val rescans = events()
    private val detailsRead = events()

    /** Games that couldn't be read this session; tried again after a restart. */
    private val unreadable: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** The games on the device, as the game list last found them. */
    @Volatile private var local: List<Game> = emptyList()

    /** The game started last, by the path it was started with; a shortcut's isn't in the list. */
    @Volatile private var started: Pair<String, Game>? = null

    private val reader by lazy {
        RomMDetailsReader<RomMFile>(
            RomMManager.scope,
            READ_AT_ONCE,
            mayRead = { RomMManager.isConnected() && !EmulationActivity.isRunning() },
            read = ::readDetails,
            onProgress = { detailsRead.tryEmit(Unit) },
            onFinished = {
                RomMManager.onScanFinished()
                store.save()
                detailsRead.tryEmit(Unit)
            }
        )
    }

    private fun events() = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    /** Starts RomM with Azahar as its host; called once from the application. */
    fun initialize(context: Context) {
        RomMSaveSync.install(AzaharSaveAdapter)
        RomMManager.initialize(context, AzaharRomMHost)
    }

    fun isRomMGame(game: Game): Boolean = RomMPaths.isRomMPath(game.path)

    /** The RomM entry of Azahar's options screen. */
    fun homeSetting(context: Context) = HomeSetting(
        KitR.string.romm_title,
        R.string.romm_settings_description,
        KitR.drawable.romm_ic_cloud,
        { RomMSettingsActivity.launch(context) }
    )

    fun requestRescan() {
        rescans.tryEmit(Unit)
    }

    /**
     * Keeps the game list up to date: reloads it when RomM asks, once a reload that is running has
     * finished, and shows the details of RomM games as they are read.
     */
    fun watch(
        scope: CoroutineScope,
        reloading: StateFlow<Boolean>,
        reload: () -> Unit,
        show: (List<Game>) -> Unit
    ) {
        scope.launch {
            rescans.collect {
                reloading.first { !it }
                reload()
            }
        }
        scope.launch(Dispatchers.IO) {
            detailsRead.collect { if (!reloading.value) show(withRemoteGames(local)) }
        }
    }

    /** The games found on the device and beside them those in RomM. Blocking. */
    fun withRemoteGames(found: List<Game>): List<Game> {
        local = found
        if (!RomMManager.isInitialized || !AzaharRomMHost.directoriesReady()) return found
        RomMManager.gamePaths()
        val catalog = RomMManager.catalog
        if (catalog.isEmpty()) return found

        val read = store.of(catalog)
        RomMManager.onGamesScanned(
            catalog.filter { it.fileId in read }.map { it.path }.toSet(),
            RomMLibraryRules.links(found, catalog, read)
        )
        return found + RomMLibraryRules.remoteGames(found, catalog, read)
    }

    /** Reads the details of the RomM games that aren't known yet, in the background. */
    fun readMissingDetails() {
        if (!RomMManager.isInitialized || !RomMManager.isConnected()) return
        val read = store.of(RomMManager.catalog)
        val missing = RomMManager.catalog.filter { it.fileId !in read && it.fileId !in unreadable }
        if (missing.isEmpty()) return
        RomMManager.onScanStarted()
        reader.start(missing)
    }

    private fun readDetails(file: RomMFile) {
        val info = GameInfo(file.path)
        if (!info.isValid()) {
            // A lost connection says nothing about the game.
            if (RomMManager.isConnected()) unreadable.add(file.fileId)
            return
        }
        val details = RomMGameDetails(
            sizeBytes = file.sizeBytes,
            titleId = info.getTitleID(),
            company = info.getCompany(),
            regions = if (info.isEncrypted()) {
                RomMManager.context.getString(R.string.unsupported_encrypted)
            } else {
                info.getRegions()
            },
            fileType = info.getFileType()
        )
        store.add(file, details, info.getIcon())
    }

    /**
     * Makes sure that a RomM game's title ID is known before it starts, as its saves depend on it.
     * Blocking; needs the connection if the game wasn't read before.
     */
    fun readBeforeBoot(path: String) {
        val file = RomMManager.fileForPath(path) ?: return
        if (file.fileId in store.of(listOf(file))) return
        runCatching { readDetails(file) }.onFailure { Log.w(TAG, "Reading the game failed: $it") }
        store.save()
    }

    /** Remembers the game that is being started from [path]. */
    fun onGameStarted(path: String, game: Game) {
        started = path to game
    }

    /** The game at [path]: in RomM, on the device, or the one that was started from it. */
    fun gameFor(path: String): Game? = gameAt(path)
        ?: started?.takeIf { it.first == path }?.second
        ?: GameHelper.cachedGameList.toList().firstOrNull { it.path == path }

    /** The RomM game a shortcut or another app opens; null for any other path. Blocking. */
    fun gameAt(path: String): Game? {
        if (!RomMPaths.isRomMPath(path) || !RomMManager.isInitialized) return null
        val file = RomMManager.fileForPath(path) ?: return null
        return RomMLibraryRules.gameAt(path, listOf(file), store.of(listOf(file)))
    }

    /** The updates and DLC in RomM for the game at [path]. */
    fun addOns(path: String): List<RomMFile> {
        val titleId = gameFor(path)?.titleId ?: 0L
        val romId = RomMManager.romIdFor(path, RomMLibraryRules.titleKey(titleId))
        val read = store.of(RomMManager.files).mapValues { it.value.titleId }
        return RomMAddOnRules.addOns(RomMManager.files, romId, titleId, read)
    }

    /** A RomM game's own icon, as Azahar reads it; null if it has none or wasn't read yet. */
    fun icon(game: Game): IntArray? = RomMPaths.fileId(game.path)?.let(store::icon)

    /** RomM's cover for a game that has no icon of its own; null if there is none. Blocking. */
    fun cover(context: Context, game: Game): Drawable? {
        if (!RomMManager.isInitialized) return null
        val romId = RomMManager.fileForPath(game.path)?.romId ?: return null
        val file = runCatching { RomMCovers.coverFile(romId) }.getOrNull() ?: return null
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return null
        return BitmapDrawable(context.resources, bitmap)
    }

    /** Whether the game's details offer the RomM save picker. */
    fun canPickSaves(game: Game): Boolean =
        RomMManager.isInitialized && RomMSaveSync.canPick(game.path)

    fun pickSaves(game: Game, host: SavePickerHost) = RomMSaveSync.openPicker(game.path, host)

    fun showUnreachable(context: Context) =
        Toast.makeText(context, KitR.string.romm_stream_unavailable, Toast.LENGTH_LONG).show()
}
