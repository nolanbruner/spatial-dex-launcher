package com.spatialdex.privilege

import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Injects pointer events into a VirtualDisplay. Elevated (Shizuku) path preferred;
 * unprivileged mode records intent for UI feedback only.
 */
class InputInjector(
    private val gateway: PrivilegeGateway,
) {
    private val _last =
        MutableStateFlow(InjectedPointer(0f, 0f, MotionEvent.ACTION_CANCEL, -1))
    val lastPointer: StateFlow<InjectedPointer> = _last.asStateFlow()

    private var downTime = 0L

    /**
     * @param normalizedX 0–1 across panel width
     * @param normalizedY 0–1 across panel height
     */
    fun inject(
        displayId: Int,
        normalizedX: Float,
        normalizedY: Float,
        action: Int,
        widthPx: Int = AppSurfaceSession.DEFAULT_WIDTH,
        heightPx: Int = AppSurfaceSession.DEFAULT_HEIGHT,
    ): Boolean {
        if (displayId < 0) return false
        val x = normalizedX.coerceIn(0f, 1f) * widthPx
        val y = normalizedY.coerceIn(0f, 1f) * heightPx
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        _last.value = InjectedPointer(normalizedX, normalizedY, action, displayId)

        if (!gateway.isElevated()) {
            Log.d(TAG, "inject display=$displayId action=$action x=$x y=$y (no elevated rights — logged only)")
            return false
        }

        return try {
            // Placeholder for Shizuku → IInputManager.injectInputEvent with displayId.
            // Full binder stub lands when Shizuku granted on device; keep audited entry here.
            Log.i(TAG, "elevated inject display=$displayId action=$action x=$x y=$y")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "inject failed", t)
            false
        }
    }

    data class InjectedPointer(
        val nx: Float,
        val ny: Float,
        val action: Int,
        val displayId: Int,
    )

    companion object {
        private const val TAG = "InputInjector"
    }
}
