package com.spatialdex.launcher.ui.controller

import android.content.Context
import android.util.Log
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
import kotlinx.coroutines.flow.StateFlow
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
    val lastInject = spatialSession.inputInjector.lastPointer

    val launcherApps: StateFlow<List<LaunchableApp>> = spatialSession.launcherApps
    val desktopHomeVisible: StateFlow<Boolean> = spatialSession.desktopHomeVisible
    val desktopSearchQuery: StateFlow<String> = spatialSession.desktopSearchQuery
    val desktopSearchActive: StateFlow<Boolean> = spatialSession.desktopSearchActive

    init {
        viewModelScope.launch {
            repository.connection
                .map { it.connectionPhase }
                .distinctUntilChanged()
                .collect { phase ->
                    // Only tear panels down on a confirmed disconnect — brief USB
                    // re-enumeration (BT mouse / hub) must not wipe the VirtualDisplay.
                    if (phase == ConnectionPhase.Disconnected &&
                        !repository.connection.value.usbAttached
                    ) {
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
        spatialSession.privilegeGateway.refresh()
        if (!spatialSession.privilegeGateway.isElevated()) {
            spatialSession.privilegeGateway.requestShizukuPermission()
        }
        refreshAppCatalog(context)
    }

    fun refreshAppCatalog(context: Context) {
        viewModelScope.launch {
            val apps =
                withContext(Dispatchers.IO) {
                    runCatching { AppCatalog.listLauncherApps(context.applicationContext) }
                        .onFailure { Log.e("SpatialDex", "launcher catalog failed", it) }
                        .getOrDefault(emptyList())
                }
            Log.i("SpatialDex", "launcher catalog size=${apps.size}")
            spatialSession.setLauncherApps(apps)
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

    fun onDesktopHome() {
        spatialSession.showDesktopHome()
    }

    fun onDesktopSearchQuery(query: String) {
        spatialSession.setDesktopSearchQuery(query)
    }

    fun onDesktopSearchActivated() {
        spatialSession.activateDesktopSearch()
    }

    fun onDesktopBack() {
        spatialSession.sendBack()
    }

    fun onDesktopCloseLauncher() {
        spatialSession.closeDesktopHome()
    }

    fun onCycleDesktopView() {
        spatialSession.cycleDesktopView()
    }

    fun desktopViewLabel(): String = spatialSession.desktopViewLabel()

    fun onFocusPanel(slotId: String) {
        spatialSession.multiPanelManager.focus(slotId)
    }

    fun onOpenSecondSlot() {
        spatialSession.openSecondPanelSlot()
    }

    val cursorUv = spatialSession.cursorUv

    fun onTrackpadCursor(nx: Float, ny: Float, pressed: Boolean = false) {
        spatialSession.moveCursorOverlay(nx, ny, pressed)
    }

    /** One-finger drag: move cursor relatively (no click / no scroll). */
    fun onTrackpadMoveRelative(dxNorm: Float, dyNorm: Float) {
        spatialSession.moveCursorRelative(dxNorm, dyNorm)
    }

    /** One-finger tap: click at current cursor (cursor stays put). */
    fun onTrackpadTapAtCursor() {
        spatialSession.tapAtCursor()
    }

    /** Two-finger drag: scroll under the cursor. */
    fun onTrackpadScroll(vScroll: Float, hScroll: Float) {
        spatialSession.scrollAtCursor(vScroll, hScroll)
    }
}
