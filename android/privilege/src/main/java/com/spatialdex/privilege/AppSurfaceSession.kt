package com.spatialdex.privilege

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One VirtualDisplay → [Surface] producer for Filament OES (or a phone preview).
 * Launching a foreign activity uses [ActivityOptions.setLaunchDisplayId]; elevated
 * privilege improves reliability but is not required for the display itself.
 */
class AppSurfaceSession(
    private val context: Context,
    private val gateway: PrivilegeGateway,
    private val width: Int = DEFAULT_WIDTH,
    private val height: Int = DEFAULT_HEIGHT,
    private val densityDpi: Int = DEFAULT_DPI,
) {
    private val displayManager =
        context.getSystemService(DisplayManager::class.java)

    private var virtualDisplay: VirtualDisplay? = null
    private var boundSurface: Surface? = null

    private val _state = MutableStateFlow(AppSurfaceState())
    val state: StateFlow<AppSurfaceState> = _state.asStateFlow()

    fun attachSurface(surface: Surface) {
        if (!surface.isValid) {
            throw IllegalStateException("OES Surface is not valid")
        }
        releaseDisplay()
        boundSurface = surface
        virtualDisplay = createVirtualDisplay(surface)
            ?: throw IllegalStateException("createVirtualDisplay returned null")
        val id = virtualDisplay?.display?.displayId ?: -1
        if (id < 0) {
            releaseDisplay()
            throw IllegalStateException("VirtualDisplay has no display id")
        }
        _state.value =
            _state.value.copy(
                displayId = id,
                surfaceBound = true,
                widthPx = width,
                heightPx = height,
                errorMessage = null,
            )
        Log.i(TAG, "VirtualDisplay created id=$id ${width}x$height dpi=$densityDpi privilege=${gateway.status.value.tier}")
    }

    private fun createVirtualDisplay(surface: Surface): VirtualDisplay? {
        val attempts =
            intArrayOf(
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
                0,
            )
        var lastError: Throwable? = null
        for (flags in attempts) {
            try {
                val vd =
                    displayManager.createVirtualDisplay(
                        "spatial-dex-app",
                        width,
                        height,
                        densityDpi,
                        surface,
                        flags,
                    )
                if (vd != null) {
                    Log.i(TAG, "VirtualDisplay flags=0x${Integer.toHexString(flags)}")
                    return vd
                }
            } catch (t: Throwable) {
                lastError = t
                Log.w(TAG, "createVirtualDisplay flags=0x${Integer.toHexString(flags)} failed: ${t.message}")
            }
        }
        if (lastError != null) throw lastError
        return null
    }

    fun detachSurface() {
        releaseDisplay()
        boundSurface = null
        _state.value = AppSurfaceState()
    }

    fun launch(app: LaunchableApp): Boolean {
        val displayId = _state.value.displayId
        if (displayId < 0) {
            _state.value = _state.value.copy(errorMessage = "No VirtualDisplay — open panel first")
            return false
        }
        val result = gateway.startActivityOnDisplay(context, app, displayId)
        return if (result.isSuccess) {
            _state.value =
                _state.value.copy(
                    packageName = app.packageName,
                    label = app.label,
                    errorMessage = null,
                )
            Log.i(TAG, "Launched ${app.packageName} on display $displayId")
            true
        } else {
            val err = result.exceptionOrNull()
            Log.e(TAG, "Launch failed display=$displayId", err)
            _state.value =
                _state.value.copy(
                    errorMessage = err?.message ?: "Launch failed",
                )
            false
        }
    }

    private fun releaseDisplay() {
        try {
            virtualDisplay?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "VirtualDisplay.release failed", t)
        }
        virtualDisplay = null
    }

    companion object {
        private const val TAG = "AppSurfaceSession"
        const val DEFAULT_WIDTH = 1280
        const val DEFAULT_HEIGHT = 720
        const val DEFAULT_DPI = 320
        const val MAX_CONCURRENT = 2
    }
}

data class AppSurfaceState(
    val displayId: Int = -1,
    val surfaceBound: Boolean = false,
    val widthPx: Int = AppSurfaceSession.DEFAULT_WIDTH,
    val heightPx: Int = AppSurfaceSession.DEFAULT_HEIGHT,
    val packageName: String = "",
    val label: String = "",
    val errorMessage: String? = null,
)
