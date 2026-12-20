// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.RomMPaths
import io.github.theprismsystem.romm.sync.RomMSaveSync
import io.github.theprismsystem.romm.sync.SavePickerHost
import java.util.concurrent.CountDownLatch
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.citra.citra_emu.NativeLibrary

/** RomM around a game session: saves and streaming before the game boots, the upload after. */
object RomMBoot {
    private const val TAG = "RomM"
    private const val CONNECT_TIMEOUT_MS = 15_000L

    private val pickerHost =
        SavePickerHost { NativeLibrary.sEmulationActivity.get()?.supportFragmentManager }

    /** A game can be started while the one before it is still shutting down. */
    private val session = ReentrantLock()

    /**
     * Plays the game at [path] with [run] on the emulation thread, between RomM's work before and
     * after. That can take a while, so the game only runs if it is still [wanted] then.
     */
    fun play(path: String, wanted: () -> Boolean, run: () -> Unit) {
        if (!RomMManager.isInitialized) return run()
        session.withLock {
            try {
                beforeBoot(path)
                if (!wanted()) return
                if (RomMPaths.isRomMPath(path) && !RomMManager.isConnected()) {
                    // The kit has said why. Azahar would call the game's format invalid.
                    NativeLibrary.sEmulationActivity.get()?.finish()
                    return
                }
                run()
            } finally {
                RomMSaveSync.afterExit(path)
            }
        }
    }

    private fun beforeBoot(path: String) {
        runCatching {
            if (RomMPaths.isRomMPath(path) && connect()) RomMLibrary.readBeforeBoot(path)
            holdForSaves(path)
            val addOns = RomMLibrary.addOns(path).map { it.path }
            val usable = if (addOns.isNotEmpty() && connect()) addOns else emptyList()
            if (usable.isNotEmpty()) Log.i(TAG, "Updates and DLC from RomM: ${usable.size}")
            AzaharRomMNative.prepare(path, usable.toTypedArray())
        }.onFailure { Log.w(TAG, "Preparing the game failed: ${it.message}") }
    }

    private fun connect(): Boolean = runBlocking {
        withTimeoutOrNull(CONNECT_TIMEOUT_MS) { RomMManager.ensureConnected() } == true
    }

    /**
     * Waits while RomM's saves for the game come down (the player may be asked which to use) and a
     * streamed game connects.
     */
    private fun holdForSaves(path: String) {
        val ready = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            val held = runCatching {
                RomMSaveSync.holdBoot(path, pickerHost) {
                    // Uses up the pass for this boot, or starting the game again within a minute
                    // would go ahead without its saves.
                    RomMSaveSync.holdBoot(path, { null }) {}
                    ready.countDown()
                }
            }.onFailure { Log.w(TAG, "Preparing RomM saves failed: ${it.message}") }
                .getOrDefault(false)
            if (!held) ready.countDown()
        }
        ready.await()
    }
}
