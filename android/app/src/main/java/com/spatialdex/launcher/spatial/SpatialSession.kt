package com.spatialdex.launcher.spatial

import android.app.Activity
import android.app.Presentation
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.domain.PanelGeometryMode
import com.spatialdex.launcher.domain.ViewReferenceFrame
import com.spatialdex.launcher.media.PanelVideoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class SpatialSession(
    private val activity: Activity,
    private val repository: GlassesRepository,
    private val scope: CoroutineScope,
    private val panelVideoPlayer: PanelVideoPlayer,
) : DisplayManager.DisplayListener {

    private val displayManager =
        activity.getSystemService(DisplayManager::class.java)

    private val _viewReference = MutableStateFlow(ViewReferenceFrame())
    val viewReference: StateFlow<ViewReferenceFrame> = _viewReference.asStateFlow()

    private val _panelContentMode = MutableStateFlow(PanelContentMode.PlaceholderSolid)
    val panelContentMode: StateFlow<PanelContentMode> = _panelContentMode.asStateFlow()

    private val _resumeVideoHint = MutableStateFlow(false)
    val resumeVideoHint: StateFlow<Boolean> = _resumeVideoHint.asStateFlow()

    private val _debugFlatPanel = MutableStateFlow(false)
    val debugFlatPanel: StateFlow<Boolean> = _debugFlatPanel.asStateFlow()

    private val _spatialMode = MutableStateFlow(false)
    val spatialMode: StateFlow<Boolean> = _spatialMode.asStateFlow()

    private var presentation: Presentation? = null
    private var presentationDisplayId: Int = Display.INVALID_DISPLAY
    private var imuPausedForActivity = false
    private var activityResumed = false
    private var videoActiveBeforePause = false

    fun start() {
        displayManager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        refreshDisplay()
        repository.connection
            .onEach { conn ->
                activity.runOnUiThread {
                    if (conn.isReady && conn.displayAvailable) {
                        showPresentation()
                    } else {
                        dismissPresentation()
                    }
                }
            }
            .launchIn(scope)
    }

    fun stop() {
        displayManager.unregisterDisplayListener(this)
        dismissPresentation()
    }

    fun onResume() {
        activityResumed = true
        repository.start()
        if (imuPausedForActivity) {
            repository.resumeImuForActivity()
            imuPausedForActivity = false
        }
        refreshDisplay()
        val conn = repository.connection.value
        if (conn.isReady && conn.displayAvailable) {
            showPresentation()
        }
        _resumeVideoHint.value = videoActiveBeforePause
    }

    fun onPause() {
        activityResumed = false
        videoActiveBeforePause = (presentation as? GlassesPresentation)?.wasVideoPanelActive() == true
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        dismissPresentation()
        repository.pauseImuForActivity()
        imuPausedForActivity = true
    }

    fun recenter(poseProvider: () -> com.spatialdex.launcher.domain.HeadPoseSnapshot) {
        _viewReference.value = _viewReference.value.captureRecenterFrom(poseProvider())
        repository.recenterDof()
    }

    fun activatePanelVideo() {
        (presentation as? GlassesPresentation)?.activatePanelVideo()
    }

    fun setSpatialMode(enabled: Boolean) {
        if (_spatialMode.value == enabled) return
        _spatialMode.value = enabled
        Log.i(TAG, "spatialMode=$enabled")
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        _panelContentMode.value = PanelContentMode.PlaceholderSolid
        restartPresentation()
    }

    fun clearResumeVideoHint() {
        _resumeVideoHint.value = false
    }

    fun panelGeometryMode(): PanelGeometryMode =
        if (_debugFlatPanel.value) PanelGeometryMode.FlatDebug else PanelGeometryMode.Curved

    fun setDebugFlatPanel(enabled: Boolean) {
        if (_debugFlatPanel.value == enabled) return
        _debugFlatPanel.value = enabled
        Log.i(TAG, "debugFlatPanel=$enabled")
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        _panelContentMode.value = PanelContentMode.PlaceholderSolid
        restartPresentation()
    }

    private fun restartPresentation() {
        activity.runOnUiThread {
            dismissPresentation()
            val conn = repository.connection.value
            if (canPresent() && conn.isReady && conn.displayAvailable) {
                showPresentation()
            }
        }
    }

    private fun refreshDisplay() {
        val available = DisplayDiscovery.hasSecondaryDisplay(activity)
        repository.setDisplayAvailable(available)
        syncPresentationToDisplay()
    }

    /** Re-bind Presentation when HDMI display id changes (e.g. 21 → 22) while USB stays up. */
    private fun syncPresentationToDisplay() {
        if (!canPresent()) return
        val conn = repository.connection.value
        if (!conn.isReady || !conn.displayAvailable) return
        val targetId = DisplayDiscovery.findPresentationDisplay(activity)?.displayId
        if (targetId != null && targetId != presentationDisplayId) {
            Log.i(TAG, "secondary display id $presentationDisplayId -> $targetId; re-showing presentation")
            panelVideoPlayer.pause()
            panelVideoPlayer.detachSurfaceBlocking()
        }
        activity.runOnUiThread { showPresentation() }
    }

    private fun canPresent(): Boolean =
        activityResumed && !activity.isFinishing && !activity.isDestroyed

    private fun showPresentation() {
        if (!canPresent()) return
        val display: Display = DisplayDiscovery.findPresentationDisplay(activity) ?: return
        if (presentation?.isShowing == true && presentationDisplayId == display.displayId) return
        dismissPresentation()
        presentationDisplayId = display.displayId
        val onModeChanged: (PanelContentMode) -> Unit = { mode -> _panelContentMode.value = mode }
        val pres: Presentation =
            if (_spatialMode.value) {
                SpatialPresentation(
                    activity,
                    display,
                    poseProvider = { repository.pose.value },
                    viewReference = { _viewReference.value },
                    panelVideoPlayer = panelVideoPlayer,
                    panelGeometryMode = panelGeometryMode(),
                    onPanelModeChanged = onModeChanged,
                )
            } else {
                VideoPresentation2D(activity, display, panelVideoPlayer, onModeChanged)
            }
        presentation = pres
        try {
            pres.show()
            if (videoActiveBeforePause) {
                (pres as GlassesPresentation).activatePanelVideo()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Presentation.show failed on display ${display.displayId}", t)
            presentation = null
            presentationDisplayId = Display.INVALID_DISPLAY
        }
    }

    private fun dismissPresentation() {
        val pres = presentation ?: return
        presentation = null
        presentationDisplayId = Display.INVALID_DISPLAY
        try {
            (pres as? GlassesPresentation)?.pauseRendering()
            pres.dismiss()
        } catch (t: Throwable) {
            Log.e(TAG, "Presentation.dismiss failed", t)
        }
    }

    override fun onDisplayAdded(displayId: Int) {
        Log.i(TAG, "display added id=$displayId")
        refreshDisplay()
    }

    override fun onDisplayRemoved(displayId: Int) {
        Log.i(TAG, "display removed id=$displayId (presentation was $presentationDisplayId)")
        if (displayId == presentationDisplayId) {
            panelVideoPlayer.pause()
            panelVideoPlayer.detachSurfaceBlocking()
            dismissPresentation()
        }
        refreshDisplay()
    }

    override fun onDisplayChanged(displayId: Int) {
        Log.i(TAG, "display changed id=$displayId")
        refreshDisplay()
    }

    companion object {
        private const val TAG = "SpatialSession"
    }
}