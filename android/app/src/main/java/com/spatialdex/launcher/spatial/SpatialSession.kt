package com.spatialdex.launcher.spatial

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.domain.ViewReferenceFrame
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
) : DisplayManager.DisplayListener {

    private val displayManager =
        activity.getSystemService(DisplayManager::class.java)

    private val _viewReference = MutableStateFlow(ViewReferenceFrame())
    val viewReference: StateFlow<ViewReferenceFrame> = _viewReference.asStateFlow()

    private var presentation: SpatialPresentation? = null
    private var presentationDisplayId: Int = Display.INVALID_DISPLAY
    private var imuPausedForActivity = false
    private var activityResumed = false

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
    }

    fun onPause() {
        activityResumed = false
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
        val pres =
            SpatialPresentation(
                activity,
                display,
                poseProvider = { repository.pose.value },
                viewReference = { _viewReference.value },
            )
        presentation = pres
        try {
            pres.show()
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
            pres.pauseRendering()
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