// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import androidx.core.content.edit
import androidx.preference.PreferenceManager
import io.github.theprismsystem.romm.R as KitR
import io.github.theprismsystem.romm.RomMManager
import io.github.theprismsystem.romm.RomMNative
import org.citra.citra_emu.CitraApplication
import org.citra.citra_emu.features.settings.model.AbstractSetting
import org.citra.citra_emu.features.settings.model.CitraSettings
import org.citra.citra_emu.features.settings.model.view.SwitchSetting

/** "Show RomM Streaming Stats": the performance overlay also shows RomM's streaming panel. */
object RomMStats : AbstractSetting<Boolean> {
    override val key = "romm_streaming_stats"
    override val section = "RomM"
    override val defaultValue = false
    override val isRuntimeEditable = true

    override fun valueFromString(string: String) = string.toBooleanStrictOrNull()

    private val prefs
        get() = PreferenceManager.getDefaultSharedPreferences(CitraApplication.appContext)

    private var enabled: Boolean
        get() = prefs.getBoolean(key, defaultValue)
        set(value) = prefs.edit { putBoolean(key, value) }

    fun item(settings: CitraSettings) = SwitchSetting(
        settings,
        this,
        KitR.string.romm_streaming_stats,
        KitR.string.romm_streaming_stats_description,
        getValue = { enabled },
        setValue = { enabled = it }
    )

    /** Adds the streaming panel's lines to the overlay's text while a RomM game plays. */
    fun appendTo(text: StringBuilder) {
        if (!enabled || !RomMManager.isInitialized) return
        val panel = runCatching { RomMNative.streamingPanel() }.getOrNull() ?: return
        if (text.isNotEmpty()) text.append('\n')
        text.append(panel)
    }
}
