package com.spatialdex.launcher

import android.app.Application
import android.util.Log
import com.spatialdex.launcher.spatial.FilamentInit

class SpatialDexApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FilamentInit.ensureLoaded()
        Log.i(TAG, "Filament JNI preloaded at process start")
    }

    companion object {
        private const val TAG = "SpatialDex"
    }
}