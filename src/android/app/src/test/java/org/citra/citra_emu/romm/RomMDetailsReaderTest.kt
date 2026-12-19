// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RomMDetailsReaderTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val read: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    @After
    fun stop() = scope.cancel()

    private fun CountDownLatch.awaitOrFail() = assertTrue(await(10, TimeUnit.SECONDS))

    @Test
    fun readsEveryItemAndReportsTheEnd() {
        val finished = CountDownLatch(1)
        val reader = RomMDetailsReader<Int>(
            scope,
            workers = 4,
            mayRead = { true },
            read = { read.add(it) },
            onProgress = {},
            onFinished = { finished.countDown() }
        )
        reader.start((1..50).toList())
        finished.awaitOrFail()
        assertEquals((1..50).toSet(), read)
    }

    @Test
    fun readsTheFirstItemAlone() {
        val running = AtomicInteger()
        val most = AtomicInteger()
        val firstAlone = AtomicBoolean(true)
        val finished = CountDownLatch(1)
        val reader = RomMDetailsReader<Int>(
            scope,
            workers = 4,
            mayRead = { true },
            read = {
                val now = running.incrementAndGet()
                most.updateAndGet { old -> maxOf(old, now) }
                Thread.sleep(20)
                if (it == 1 && running.get() != 1) firstAlone.set(false)
                running.decrementAndGet()
            },
            onProgress = {},
            onFinished = { finished.countDown() }
        )
        reader.start((1..20).toList())
        finished.awaitOrFail()
        assertTrue(firstAlone.get())
        assertTrue(most.get() in 2..4)
    }

    @Test
    fun oneBadItemDoesNotStopTheOthers() {
        val finished = CountDownLatch(1)
        val reader = RomMDetailsReader<Int>(
            scope,
            workers = 2,
            mayRead = { true },
            read = { if (it == 1 || it == 3) error("unreadable") else read.add(it) },
            onProgress = {},
            onFinished = { finished.countDown() }
        )
        reader.start((1..5).toList())
        finished.awaitOrFail()
        assertEquals(setOf(2, 4, 5), read)
    }

    @Test
    fun waitsWhileAGamePlays() {
        val playing = AtomicBoolean(true)
        val asked = CountDownLatch(3)
        val finished = CountDownLatch(1)
        val reader = RomMDetailsReader<Int>(
            scope,
            workers = 2,
            mayRead = { asked.countDown().let { !playing.get() } },
            read = { read.add(it) },
            onProgress = {},
            onFinished = { finished.countDown() },
            waitMs = 5
        )
        reader.start(listOf(1, 2))
        asked.awaitOrFail()
        assertTrue(read.isEmpty())
        playing.set(false)
        finished.awaitOrFail()
        assertEquals(setOf(1, 2), read)
    }

    @Test
    fun aNewListReplacesTheOneBeingRead() {
        val firstStarted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val reader = RomMDetailsReader<Int>(
            scope,
            workers = 1,
            mayRead = { true },
            read = {
                if (it == 1) {
                    firstStarted.countDown()
                    release.await()
                }
                read.add(it)
            },
            onProgress = {},
            onFinished = { finished.countDown() }
        )
        reader.start(listOf(1, 2, 3))
        firstStarted.awaitOrFail()
        reader.start(listOf(10, 11))
        release.countDown()
        finished.awaitOrFail()
        assertTrue(read.containsAll(setOf(10, 11)))
        assertTrue(2 !in read && 3 !in read)
        assertEquals(0L, finished.count)
    }
}
