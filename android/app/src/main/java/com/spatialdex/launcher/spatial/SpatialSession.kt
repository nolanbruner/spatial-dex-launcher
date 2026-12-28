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
import com.spatialdex.privilege.InputInjector
import com.spatialdex.privilege.LaunchableApp
import com.spatialdex.privilege.MultiPanelManager
import com.spatialdex.privilege.PrivilegeGateway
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

    val privilegeGateway = PrivilegeGateway()
    val inputInjector = InputInjector(privilegeGateway)
    val multiPanelManager =
        MultiPanelManager(activity.applicationContext, privilegeGateway, inputInjector)

    private val _viewReference = MutableStateFlow(ViewReferenceFrame())
    val viewReference: StateFlow<ViewReferenceFrame> = _viewReference.asStateFlow()

    private val _panelContentMode = MutableStateFlow(PanelContentMode.PlaceholderSolid)
    val panelContentMode: StateFlow<PanelContentMode> = _panelContentMode.asStateFlow()

    private val _resumeVideoHint = MutableStateFlow(false)
    val resumeVideoHint: StateFlow<Boolean> = _resumeVideoHint.asStateFlow()

    private val _debugFlatPanel = MutableStateFlow(false)
    val debugFlatPanel: StateFlow<Boolean> = _debugFlatPanel.asStateFlow()

    /** 3D Filament panel is the default; 2D remains a debug fallback. */
    private val _spatialMode = MutableStateFlow(true)
    val spatialMode: StateFlow<Boolean> = _spatialMode.asStateFlow()

    private val _desktopLaunchHint = MutableStateFlow<String?>(null)
    val desktopLaunchHint: StateFlow<String?> = _desktopLaunchHint.asStateFlow()

    fun clearDesktopLaunchHint() {
        _desktopLaunchHint.value = null
    }

    private var presentation: Presentation? = null
    private var presentationDisplayId: Int = Display.INVALID_DISPLAY
    private var imuPausedForActivity = false
    private var activityResumed = false
    private var videoActiveBeforePause = false
    private var appActiveBeforePause = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val desktopAttachTimeout =
        Runnable {
            if (_desktopLaunchHint.value?.startsWith("Opening") == true) {
                _desktopLaunchHint.value =
                    "Panel attach timed out — Recenter, toggle 3D, or reconnect USB"
            }
        }

    fun start() {
        privilegeGateway.start()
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
        multiPanelManager.releaseAll()
        privilegeGateway.stop()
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
        val mode = _panelContentMode.value
        videoActiveBeforePause =
            mode == PanelContentMode.VideoOes || mode == PanelContentMode.Video2D
        appActiveBeforePause = mode == PanelContentMode.AppSurface
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        // Keep Presentation + VirtualDisplay + IMU while glasses session is up.
        // Launching Settings on the VD can briefly pause the Activity; tearing down
        // here kills head tracking and the desktop panel.
        val glassesUp = presentation?.isShowing == true
        if (!glassesUp) {
            multiPanelManager.releaseAll()
            repository.pauseImuForActivity()
            imuPausedForActivity = true
        } else {
            Log.i(TAG, "onPause with Presentation still showing — keeping IMU + panel slots")
        }
    }

    fun recenter(poseProvider: () -> com.spatialdex.launcher.domain.HeadPoseSnapshot) {
        _viewReference.value = _viewReference.value.captureRecenterFrom(poseProvider())
        repository.recenterDof()
    }

    fun activatePanelVideo() {
        appActiveBeforePause = false
        if (_spatialMode.value) {
            ensureFilamentPresentation()
        }
        (presentation as? GlassesPresentation)?.activatePanelVideo()
    }

    fun activateAppPanel(slotId: String = PRIMARY_SLOT) {
        videoActiveBeforePause = false
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        ensurePresentationForDesktop()
        (presentation as? GlassesPresentation)?.activateAppSurface(
            onAttach = { surface ->
                bindAppSurfaceSlot(slotId, surface)
            },
            onDetach = {
                activity.runOnUiThread { multiPanelManager.closeSlot(slotId) }
            },
        )
    }

    fun launchAppOnPanel(app: LaunchableApp, slotId: String = PRIMARY_SLOT) {
        ensurePresentationForDesktop()
        val glasses = presentation as? GlassesPresentation
        if (glasses == null) {
            Log.e(TAG, "launchAppOnPanel: no presentation (${app.label})")
            _desktopLaunchHint.value = "Glasses display not ready — reconnect USB / cancel DeX"
            refreshDisplay()
            return
        }
        mainHandler.removeCallbacks(desktopAttachTimeout)
        _desktopLaunchHint.value =
            "Opening ${app.label}… (${if (_spatialMode.value) "3D" else "2D"})"
        mainHandler.postDelayed(desktopAttachTimeout, 12_000)
        videoActiveBeforePause = false
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        glasses.activateAppSurface(
            onAttach = { surface ->
                bindAppSurfaceSlot(slotId, surface) {
                    multiPanelManager.launchOn(slotId, app)
                }
            },
            onDetach = {
                activity.runOnUiThread { multiPanelManager.closeSlot(slotId) }
            },
        )
    }

    /** 3D Filament or 2D SurfaceView Presentation — both host Desktop VirtualDisplays. */
    private fun ensurePresentationForDesktop() {
        if (_spatialMode.value) {
            ensureFilamentPresentation()
        } else if (presentation == null || presentation?.isShowing != true) {
            activity.runOnUiThread { showPresentation() }
        }
    }

    /**
     * 2D fullscreen: match HDMI physical pixels so the app fills the glasses.
     * 3D OES panel: keep a lighter 1280×720 buffer for Filament sampling.
     */
    private fun virtualDisplayMetrics(): Triple<Int, Int, Int> {
        if (_spatialMode.value) {
            return Triple(
                com.spatialdex.privilege.AppSurfaceSession.DEFAULT_WIDTH,
                com.spatialdex.privilege.AppSurfaceSession.DEFAULT_HEIGHT,
                com.spatialdex.privilege.AppSurfaceSession.DEFAULT_DPI,
            )
        }
        val display = DisplayDiscovery.findPresentationDisplay(activity)
        val mode = display?.mode
        val w = mode?.physicalWidth?.takeIf { it > 0 }
            ?: com.spatialdex.privilege.AppSurfaceSession.DEFAULT_WIDTH
        val h = mode?.physicalHeight?.takeIf { it > 0 }
            ?: com.spatialdex.privilege.AppSurfaceSession.DEFAULT_HEIGHT
        val dpi =
            if (display != null) {
                val metrics = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                display.getRealMetrics(metrics)
                metrics.densityDpi.takeIf { it > 0 }
                    ?: com.spatialdex.privilege.AppSurfaceSession.DEFAULT_DPI
            } else {
                com.spatialdex.privilege.AppSurfaceSession.DEFAULT_DPI
            }
        Log.i(TAG, "2D VirtualDisplay metrics ${w}x$h@$dpi (HDMI physical)")
        return Triple(w, h, dpi)
    }

    private fun bindAppSurfaceSlot(
        slotId: String,
        surface: android.view.Surface,
        afterOpen: () -> Unit = {},
    ) {
        activity.runOnUiThread {
            Log.i(TAG, "bindAppSurfaceSlot slot=$slotId valid=${surface.isValid}")
            val (w, h, dpi) = virtualDisplayMetrics()
            val opened = multiPanelManager.openSlot(slotId, surface, w, h, dpi)
            if (opened == null) {
                mainHandler.removeCallbacks(desktopAttachTimeout)
                val detail = multiPanelManager.lastOpenError ?: "max slots or VirtualDisplay failed"
                _desktopLaunchHint.value = "Panel slot failed: $detail"
                Log.e(TAG, "bindAppSurfaceSlot failed: $detail")
                return@runOnUiThread
            }
            multiPanelManager.focus(slotId)
            afterOpen()
            mainHandler.removeCallbacks(desktopAttachTimeout)
            val slotErr =
                multiPanelManager.slots.value
                    .firstOrNull { it.id == slotId }
                    ?.errorMessage
            _desktopLaunchHint.value = slotErr
            // Ensure pose stream is alive after elevated launch / brief Activity pauses.
            if (imuPausedForActivity || repository.pose.value.source ==
                com.spatialdex.launcher.domain.PoseSource.Stale
            ) {
                repository.resumeImuForActivity()
                imuPausedForActivity = false
            }
        }
    }

    private fun ensureFilamentPresentation() {
        if (!_spatialMode.value) return
        if (!canPresent()) return
        if (DisplayDiscovery.findPresentationDisplay(activity) == null) return
        val spatial = presentation as? SpatialPresentation
        if (spatial != null && spatial.isShowing && spatial.isFilamentPipelineReady()) return
        activity.runOnUiThread {
            when {
                spatial != null && spatial.isShowing && !spatial.isFilamentPipelineReady() -> {
                    Log.w(TAG, "ensureFilamentPresentation: rebuilding dead Filament scene")
                    restartPresentation()
                }
                presentation == null || presentation?.isShowing != true -> {
                    Log.w(TAG, "ensureFilamentPresentation: showing presentation")
                    showPresentation()
                }
            }
        }
    }

    fun openSecondPanelSlot(): Boolean {
        if (!multiPanelManager.canOpenMore()) return false
        // Second slot shares the same Filament surface in this slice; focus/budget only.
        // Full dual-mesh arrives when Filament hosts two entities.
        multiPanelManager.focus(SECONDARY_SLOT)
        return true
    }

    fun injectTrackpad(nx: Float, ny: Float, action: Int): Boolean =
        multiPanelManager.injectOnFocused(nx, ny, action)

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
        Log.i(
            TAG,
            "showPresentation mode=${if (_spatialMode.value) "3D" else "2D"} " +
                "display=${display.displayId} ${display.name}",
        )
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
            Log.i(TAG, "Presentation.show ok 3D=${_spatialMode.value}")
            if (videoActiveBeforePause) {
                (pres as GlassesPresentation).activatePanelVideo()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Presentation.show failed on display ${display.displayId}", t)
            Log.e("SpatialDex", "Presentation.show failed: ${t.message}")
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
        multiPanelManager.releaseAll()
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
        const val PRIMARY_SLOT = "panel-a"
        const val SECONDARY_SLOT = "panel-b"
    }
}