// Copyright 2026 Azahar RomM contributors
// Licensed under GPLv3 or any later version
// Refer to the LICENSE.txt file included.

package org.citra.citra_emu.romm

import androidx.annotation.Keep

/** Azahar's native side of streaming (jni/romm/RomMAzahar.cpp). */
@Keep
object AzaharRomMNative {
    /**
     * Mounts the [addOns] (CIAs with updates and DLC) for the game that boots next. Reads the
     * start of the game and its update if they are streamed: Azahar keeps the screen locked while
     * it loads them, and the app would hang if they came over the network then. Blocking.
     */
    external fun prepare(path: String, addOns: Array<String>)
}
