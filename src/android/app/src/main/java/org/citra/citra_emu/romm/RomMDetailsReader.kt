// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Reads the details of many games in the background, [workers] at a time, and waits while
 * [mayRead] says no. [onProgress] runs about once a second while it reads, [onFinished] once at
 * the end. A list given to [start] replaces the one being read.
 */
class RomMDetailsReader<T>(
    private val scope: CoroutineScope,
    private val workers: Int,
    private val mayRead: () -> Boolean,
    private val read: (T) -> Unit,
    private val onProgress: () -> Unit,
    private val onFinished: () -> Unit,
    private val waitMs: Long = WAIT_MS
) {
    private var job: Job? = null

    @Synchronized
    fun start(items: List<T>) {
        val previous = job
        previous?.cancel()
        job = scope.launch {
            previous?.join()
            val progress = launch {
                while (isActive) {
                    delay(PROGRESS_MS)
                    onProgress()
                }
            }
            // Azahar loads its keys with the first file it opens, which must not happen twice.
            items.firstOrNull()?.let { readOne(it) }
            val waiting = Channel<T>(Channel.UNLIMITED)
            items.drop(1).forEach { waiting.trySend(it) }
            waiting.close()
            coroutineScope {
                repeat(workers) { launch { for (item in waiting) readOne(item) } }
            }
            progress.cancel()
            ensureActive()
            onFinished()
        }
    }

    private suspend fun readOne(item: T) {
        while (!mayRead()) delay(waitMs)
        coroutineScope { ensureActive() }
        runCatching { read(item) }
    }

    private companion object {
        const val WAIT_MS = 1_000L
        const val PROGRESS_MS = 1_000L
    }
}
