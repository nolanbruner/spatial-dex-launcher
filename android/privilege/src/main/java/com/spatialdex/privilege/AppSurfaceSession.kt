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
        val existing = virtualDisplay
        if (existing != null && _state.value.displayId >= 0) {
            if (boundSurface !== surface) {
                // Bounce the producer so Chrome/VirtualDisplay redraws onto the new
                // 2D SurfaceView or Filament OES Surface after a mode switch.
                try {
                    existing.surface = null
                } catch (t: Throwable) {
                    Log.w(TAG, "VirtualDisplay unbind before retarget failed", t)
                }
                existing.surface = surface
                boundSurface = surface
                Log.i(TAG, "VirtualDisplay retarget id=${_state.value.displayId}")
            }
            _state.value = _state.value.copy(surfaceBound = true, errorMessage = null)
            return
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

    /** Keep the display id alive while Filament rebuilds its OES Surface. */
    fun unbindSurface() {
        try {
            virtualDisplay?.surface = null
        } catch (t: Throwable) {
            Log.w(TAG, "VirtualDisplay unbind failed", t)
        }
        boundSurface = null
        _state.value = _state.value.copy(surfaceBound = false)
    }

    private fun createVirtualDisplay(surface: Surface): VirtualDisplay? {
        // SUPPORTS_TOUCH (1<<6) / TRUSTED (1<<7) are @hide but required for injected
        // taps to reach apps on the VirtualDisplay on modern Android.
        val supportsTouch = 1 shl 6
        val trusted = 1 shl 7
        // Prefer OWN_CONTENT_ONLY (no mirror permission). PUBLIC+PRESENTATION needs
        // CAPTURE_* / MediaProjection on Android 15+/16 and fails on S23.
        val ownContent = DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
        val presentation = DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
        val publicFlag = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
        // PUBLIC + OWN_CONTENT_ONLY lets Settings child packages add windows
        // without turning the VD into a capturable mirror (CAPTURE_*).
        val attempts =
            intArrayOf(
                publicFlag or ownContent or presentation or supportsTouch or trusted,
                publicFlag or ownContent or presentation or supportsTouch,
                ownContent or presentation or supportsTouch or trusted,
                ownContent or presentation or supportsTouch,
                presentation or supportsTouch or trusted,
                presentation or supportsTouch,
                presentation,
                ownContent,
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
        /** Landscape desktop-ish buffer — sw≈450dp so Settings/etc. pick large layouts (not phone). */
        const val DEFAULT_WIDTH = 1920
        const val DEFAULT_HEIGHT = 1080
        const val DEFAULT_DPI = 240
        const val MAX_CONCURRENT = DesktopLimits.MAX_LIVE_PANELS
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
