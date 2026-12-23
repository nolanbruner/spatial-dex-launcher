package com.spatialdex.launcher.spatial

import com.google.android.filament.utils.Utils

/** Loads Filament JNI once per process before [Engine] / [ModelViewer] use. */
object FilamentInit {
    @Volatile
    private var loaded = false

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (!loaded) {
                Utils.init()
                loaded = true
            }
        }
    }
}