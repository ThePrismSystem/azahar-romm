// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import android.util.Log
import io.github.theprismsystem.romm.RomMFile
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * What was read from RomM's games, by catalog file ID, kept for the next start of the app. The
 * icons are files of their own: Azahar keeps those of its local games in the shared preferences,
 * which a large RomM library would fill with several megabytes.
 */
class RomMGameStore(private val directory: () -> File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(Long.serializer(), RomMGameDetails.serializer())
    private val known: MutableMap<Long, RomMGameDetails> by lazy {
        runCatching { json.decodeFromString(serializer, listing().readText()) }
            .getOrDefault(emptyMap()).toMutableMap()
    }

    private fun listing() = File(directory(), "games.json")

    private fun iconFile(fileId: Long) = File(File(directory(), "icons"), "$fileId.rgb565")

    /** The details of those [files] that were read and haven't changed since. */
    @Synchronized
    fun of(files: List<RomMFile>): Map<Long, RomMGameDetails> = files.mapNotNull { file ->
        known[file.fileId]?.takeIf { it.sizeBytes == file.sizeBytes }?.let { file.fileId to it }
    }.toMap()

    fun add(file: RomMFile, details: RomMGameDetails, icon: IntArray?) {
        val stored = iconFile(file.fileId)
        if (icon == null) {
            stored.delete()
        } else {
            val bytes = ByteBuffer.allocate(icon.size * Int.SIZE_BYTES)
                .order(ByteOrder.LITTLE_ENDIAN)
            bytes.asIntBuffer().put(icon)
            stored.parentFile?.mkdirs()
            stored.writeBytes(bytes.array())
        }
        synchronized(this) { known[file.fileId] = details }
    }

    @Synchronized
    fun save() {
        val partial = File(directory(), "games.json.part")
        runCatching {
            partial.writeText(json.encodeToString(serializer, known))
            check(partial.renameTo(listing())) { "can't replace it" }
        }.onFailure { Log.w("RomM", "Saving the list of games failed: ${it.message}") }
    }

    /** The game's own icon, 48 by 48 pixels of two bytes as Azahar reads it; null without one. */
    fun icon(fileId: Long): IntArray? {
        val bytes = runCatching { iconFile(fileId).readBytes() }.getOrNull() ?: return null
        val pixels = IntArray(bytes.size / Int.SIZE_BYTES)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().get(pixels)
        return pixels
    }
}
