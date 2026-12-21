package com.spatialdex.launcher.ui.controller

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.spatial.SpatialSession
import kotlinx.coroutines.flow.StateFlow

class ControllerViewModel(
    private val repository: GlassesRepository,
    private val spatialSession: SpatialSession,
) : ViewModel() {

    val connection: StateFlow<com.spatialdex.launcher.domain.GlassesConnection> = repository.connection
    val pose: StateFlow<com.spatialdex.launcher.domain.HeadPoseSnapshot> = repository.pose
    val brightness: StateFlow<com.spatialdex.launcher.domain.BrightnessLevel> = repository.brightness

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