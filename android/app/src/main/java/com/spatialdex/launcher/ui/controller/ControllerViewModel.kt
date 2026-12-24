package com.spatialdex.launcher.ui.controller

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import com.spatialdex.launcher.media.PanelVideoPlayer
import com.spatialdex.launcher.media.PanelVideoSource
import com.spatialdex.launcher.spatial.SpatialSession
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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

    init {
        viewModelScope.launch {
            repository.connection
                .map { it.connectionPhase }
                .distinctUntilChanged()
                .collect { phase ->
                    if (phase == ConnectionPhase.Disconnected) {
                        panelVideoPlayer.stop()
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
    }

    fun onSpatialModeChange(enabled: Boolean) {
        spatialSession.setSpatialMode(enabled)
    }

    fun onSessionReady(context: Context) {
        if (panelVideoPlayer.state.value.phase == MediaPlaybackPhase.Idle) {
            prepareDefaultMedia(context)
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
}