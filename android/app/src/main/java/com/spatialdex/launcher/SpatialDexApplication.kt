package com.spatialdex.launcher

import android.app.Activity
import android.app.Application
import android.util.Log
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.media.PanelVideoPlayer
import com.spatialdex.launcher.spatial.FilamentInit
import com.spatialdex.launcher.spatial.SpatialSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SpatialDexApplication : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val repository by lazy { GlassesRepository(this, appScope) }

    lateinit var panelVideoPlayer: PanelVideoPlayer
        private set

    private var session: SpatialSession? = null

    override fun onCreate() {
        super.onCreate()
        panelVideoPlayer = PanelVideoPlayer(this)
        FilamentInit.ensureLoaded()
        Log.i(TAG, "Filament JNI preloaded at process start")
    }

    fun sessionFor(activity: Activity): SpatialSession {
        val existing = session
        if (existing != null) {
            existing.attachActivity(activity)
            return existing
        }
        return SpatialSession(activity, repository, appScope, panelVideoPlayer).also { session = it }
    }

    /** Tear down only when the user actually leaves the app, not on config recreate. */
    fun releaseForegroundSession() {
        session?.stop()
        session = null
        repository.stop()
        panelVideoPlayer.release()
        panelVideoPlayer = PanelVideoPlayer(this)
    }

    companion object {
        private const val TAG = "SpatialDex"
    }
}
