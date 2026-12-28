package com.spatialdex.launcher.ui.controller

import android.content.Context
import android.view.MotionEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import com.spatialdex.launcher.media.PanelVideoPlayer
import com.spatialdex.launcher.media.PanelVideoSource
import com.spatialdex.launcher.spatial.SpatialSession
import com.spatialdex.privilege.AppCatalog
import com.spatialdex.privilege.LaunchableApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ControllerViewModel(
    private val repository: GlassesRepository,
    private val spatialSession: SpatialSession,
    private val panelVideoPlayer: PanelVideoPlayer,
) : ViewModel() {

    val connection: StateFlow<com.spatialdex.launcher.domain.GlassesConnection> = repository.connection
    val pose: StateFlow<com.spatialdex.launcher.domain.HeadPoseSnapshot> = repository.pose
    val brightness: StateFlow<com.spatialdex.launcher.domain.BrightnessLevel> = repository.brightness
    val mediaPlayback: StateFlow<com.spatialdex.launcher.domain.MediaPlaybackState> =
        panelVideoPlayer.state
    val resumeVideoHint: StateFlow<Boolean> = spatialSession.resumeVideoHint
    val panelContentMode = spatialSession.panelContentMode
    val debugFlatPanel: StateFlow<Boolean> = spatialSession.debugFlatPanel
    val spatialMode: StateFlow<Boolean> = spatialSession.spatialMode
    val privilegeStatus = spatialSession.privilegeGateway.status
    val panelSlots = spatialSession.multiPanelManager.slots
    val focusedPanelId = spatialSession.multiPanelManager.focusedId
    val desktopLaunchHint = spatialSession.desktopLaunchHint

    private val _launcherApps = MutableStateFlow<List<LaunchableApp>>(emptyList())
    val launcherApps: StateFlow<List<LaunchableApp>> = _launcherApps.asStateFlow()

    init {
        viewModelScope.launch {
            repository.connection
                .map { it.connectionPhase }
                .distinctUntilChanged()
                .collect { phase ->
                    if (phase == ConnectionPhase.Disconnected) {
                        panelVideoPlayer.stop()
                        spatialSession.multiPanelManager.releaseAll()
                    }
                }
        }
    }

    fun prepareDefaultMedia(context: Context) {
        panelVideoPlayer.prepare(context.applicationContext, PanelVideoSource.bundled(context))
    }

    fun loadTestPattern(context: Context) {
        panelVideoPlayer.stop()
        panelVideoPlayer.prepare(context.applicationContext, PanelVideoSource.testPattern(context))
    }

    fun loadSampleClip(context: Context) {
        panelVideoPlayer.stop()
        prepareDefaultMedia(context)
        spatialSession.clearResumeVideoHint()
        spatialSession.activatePanelVideo()
        panelVideoPlayer.play()
    }

    fun onSpatialModeChange(enabled: Boolean) {
        spatialSession.setSpatialMode(enabled)
    }

    fun onSessionReady(context: Context) {
        if (panelVideoPlayer.state.value.phase == MediaPlaybackPhase.Idle) {
            prepareDefaultMedia(context)
        }
        refreshAppCatalog(context)
    }

    fun refreshAppCatalog(context: Context) {
        viewModelScope.launch {
            val apps =
                withContext(Dispatchers.IO) {
                    AppCatalog.listLauncherApps(context.applicationContext)
                }
            _launcherApps.value = apps
        }
    }

    fun onPlayPauseToggle() {
        when (panelVideoPlayer.state.value.phase) {
            MediaPlaybackPhase.Playing -> panelVideoPlayer.pause()
            MediaPlaybackPhase.Error -> {
                panelVideoPlayer.stop()
            }
            else -> {
                spatialSession.clearResumeVideoHint()
                spatialSession.activatePanelVideo()
                panelVideoPlayer.play()
            }
        }
    }

    fun onDismissPlaybackError() {
        panelVideoPlayer.stop()
    }

    fun onDebugFlatPanelChange(enabled: Boolean) {
        spatialSession.setDebugFlatPanel(enabled)
    }

    fun onRecenter() {
        spatialSession.recenter { repository.pose.value }
    }

    fun onBrightnessChange(level: Int) {
        repository.setBrightness(level)
    }

    fun onRequestUsbPermission() {
        repository.requestUsbPermission()
    }

    fun onRequestShizuku() {
        spatialSession.privilegeGateway.refresh()
        spatialSession.privilegeGateway.requestShizukuPermission()
        spatialSession.privilegeGateway.refresh()
    }

    fun onLaunchApp(app: LaunchableApp) {
        spatialSession.launchAppOnPanel(app)
    }

    fun onFocusPanel(slotId: String) {
        spatialSession.multiPanelManager.focus(slotId)
    }

    fun onOpenSecondSlot() {
        spatialSession.openSecondPanelSlot()
    }

    fun onTrackpadEvent(nx: Float, ny: Float, action: Int) {
        spatialSession.injectTrackpad(nx, ny, action)
    }

    fun onTrackpadMotion(nx: Float, ny: Float, motionAction: Int) {
        val action =
            when (motionAction) {
                MotionEvent.ACTION_DOWN -> MotionEvent.ACTION_DOWN
                MotionEvent.ACTION_MOVE -> MotionEvent.ACTION_MOVE
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> MotionEvent.ACTION_UP
                else -> return
            }
        onTrackpadEvent(nx, ny, action)
    }
}
