package com.spatialdex.privilege

import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Injects pointer events into a VirtualDisplay (M4).
 * Elevated path: Shizuku `input --display <id> motionevent|tap`.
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
        val x = (normalizedX.coerceIn(0f, 1f) * widthPx).toInt()
        val y = (normalizedY.coerceIn(0f, 1f) * heightPx).toInt()
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        _last.value = InjectedPointer(normalizedX, normalizedY, action, displayId)

        if (!gateway.isElevated()) {
            Log.d(TAG, "inject display=$displayId action=$action x=$x y=$y (no elevated rights — logged only)")
            return false
        }

        return injectViaShell(displayId, x, y, action)
    }

    private fun injectViaShell(
        displayId: Int,
        x: Int,
        y: Int,
        action: Int,
    ): Boolean {
        val motion =
            when (action) {
                MotionEvent.ACTION_DOWN -> "DOWN"
                MotionEvent.ACTION_MOVE -> "MOVE"
                MotionEvent.ACTION_UP -> "UP"
                MotionEvent.ACTION_CANCEL -> "CANCEL"
                else -> return false
            }
        // Prefer motionevent for drag; fall back to tap on DOWN-only devices.
        val primary =
            arrayOf(
                "input",
                "--display",
                displayId.toString(),
                "motionevent",
                motion,
                x.toString(),
                y.toString(),
            )
        val result = gateway.execShell(primary)
        if (result.isSuccess) {
            Log.i(TAG, "inject $motion display=$displayId x=$x y=$y")
            return true
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_DOWN) {
            val tap =
                gateway.execShell(
                    arrayOf(
                        "input",
                        "--display",
                        displayId.toString(),
                        "tap",
                        x.toString(),
                        y.toString(),
                    ),
                )
            if (tap.isSuccess) {
                Log.i(TAG, "inject tap fallback display=$displayId x=$x y=$y")
                return true
            }
            Log.e(TAG, "inject failed: ${result.exceptionOrNull()?.message} / ${tap.exceptionOrNull()?.message}")
        } else {
            Log.w(TAG, "inject $motion failed: ${result.exceptionOrNull()?.message}")
        }
        return false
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
