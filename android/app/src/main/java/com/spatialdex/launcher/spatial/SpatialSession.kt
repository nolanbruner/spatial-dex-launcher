package com.spatialdex.launcher.spatial

import android.app.Activity
import android.hardware.display.DisplayManager
import android.view.Display
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.domain.ViewReferenceFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class SpatialSession(
    private val activity: Activity,
    private val repository: GlassesRepository,
    private val scope: CoroutineScope,
) : DisplayManager.DisplayListener {

    private val displayManager =
        activity.getSystemService(DisplayManager::class.java)

    private val _viewReference = MutableStateFlow(ViewReferenceFrame())
    val viewReference: StateFlow<ViewReferenceFrame> = _viewReference.asStateFlow()

    private var presentation: SpatialPresentation? = null
    private var imuPausedForActivity = false

    fun start() {
        displayManager.registerDisplayListener(this, null)
        refreshDisplay()
        combine(repository.connection, repository.pose) { conn, _ -> conn }
            .onEach { conn ->
                if (conn.isReady && conn.displayAvailable) {
                    showPresentation()
                } else {
                    dismissPresentation()
                }
            }
            .launchIn(scope)
    }

    fun stop() {
        displayManager.unregisterDisplayListener(this)
        dismissPresentation()
    }

    fun onResume() {
        repository.start()
        if (imuPausedForActivity) {
            repository.resumeImuForActivity()
            imuPausedForActivity = false
        }
        refreshDisplay()
        val conn = repository.connection.value
        if (conn.isReady && conn.displayAvailable) {
            showPresentation()
        } else {
            presentation?.show()
        }
    }

    fun onPause() {
        dismissPresentation()
        repository.pauseImuForActivity()
        imuPausedForActivity = true
    }

    fun recenter(poseProvider: () -> com.spatialdex.launcher.domain.HeadPoseSnapshot) {
        _viewReference.value = _viewReference.value.captureRecenterFrom(poseProvider())
        repository.recenterDof()
    }

    private fun refreshDisplay() {
        val available = DisplayDiscovery.hasSecondaryDisplay(activity)
        repository.setDisplayAvailable(available)
    }

    private fun showPresentation() {
        if (presentation?.isShowing == true) return
        val display: Display = DisplayDiscovery.findPresentationDisplay(activity) ?: return
        presentation = SpatialPresentation(
            activity,
            display,
            poseProvider = { repository.pose.value },
            viewReference = { _viewReference.value },
        ).also { it.show() }
    }

    private fun dismissPresentation() {
        presentation?.pauseRendering()
        presentation?.dismiss()
        presentation = null
    }

    override fun onDisplayAdded(displayId: Int) = refreshDisplay()
    override fun onDisplayRemoved(displayId: Int) {
        refreshDisplay()
        dismissPresentation()
    }
    override fun onDisplayChanged(displayId: Int) = refreshDisplay()
}