package com.spatialdex.launcher.ui.desktop

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.spatialdex.launcher.ui.theme.ControllerTheme
import com.spatialdex.privilege.LaunchableApp

/**
 * Glasses Presentation host for the shared desktop launcher and hover toolbar.
 *
 * TODO: improve desktop UI/UX. Once the toolbar is shown it still consumes the
 * bottom band down to TOOLBAR_HIDE_Y, and launcher scrolling is a synthesized
 * swipe rather than native list scrolling.
 */
class DesktopHomeOverlay(
    private val activity: Activity,
) {
    var apps by mutableStateOf<List<LaunchableApp>>(emptyList())
    var visible by mutableStateOf(true)
    var launcherVisible by mutableStateOf(true)
    var toolbarVisible by mutableStateOf(false)
    var onLaunchApp: (LaunchableApp) -> Unit = {}
    var onHome: () -> Unit = {}
    var onApps: () -> Unit = {}
    var onRecenter: () -> Unit = {}
    var onBack: () -> Unit = {}
    var onSwitchView: () -> Unit = {}
    var onCloseLauncher: () -> Unit = {}
    var viewLabel by mutableStateOf("View")
    var canCloseLauncher by mutableStateOf(false)
    var emptyBackdrop by mutableStateOf(false)
    var statusLine by mutableStateOf<String?>(null)

    lateinit var view: ComposeView
        private set

    fun attach(root: FrameLayout) {
        val lifecycleOwner = activity as LifecycleOwner
        val savedStateOwner = activity as SavedStateRegistryOwner
        root.setViewTreeLifecycleOwner(lifecycleOwner)
        root.setViewTreeSavedStateRegistryOwner(savedStateOwner)
        view =
            ComposeView(activity).apply {
                setViewTreeLifecycleOwner(lifecycleOwner)
                setViewTreeSavedStateRegistryOwner(savedStateOwner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                isClickable = true
                isFocusable = true
                setContent {
                    ControllerTheme(darkTheme = true) {
                        DesktopHomeScreen(
                            apps = apps,
                            onLaunchApp = onLaunchApp,
                            onHome = onHome,
                            onApps = onApps,
                            onRecenter = onRecenter,
                            onBack = onBack,
                            onSwitchView = onSwitchView,
                            onCloseLauncher = onCloseLauncher,
                            viewLabel = viewLabel,
                            canCloseLauncher = canCloseLauncher,
                            glassesChrome = true,
                            statusLine = statusLine,
                            showLauncher = launcherVisible,
                            toolbarVisible = toolbarVisible,
                            emptyBackdrop = emptyBackdrop,
                            hideSystemPointer = true,
                        )
                    }
                }
            }
        root.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        applyVisibility()
    }

    fun attachToWindow(decor: View?) {
        val host = decor ?: return
        host.setViewTreeLifecycleOwner(activity as LifecycleOwner)
        host.setViewTreeSavedStateRegistryOwner(activity as SavedStateRegistryOwner)
    }

    fun applyVisibility() {
        if (!::view.isInitialized) return
        view.visibility = if (visible) View.VISIBLE else View.GONE
        view.isClickable = launcherVisible || toolbarVisible
        view.isFocusable = launcherVisible || toolbarVisible
    }

    fun setHover(
        nx: Float,
        ny: Float,
    ) {
        val y = ny.coerceIn(0f, 1f)
        toolbarVisible =
            when {
                y >= TOOLBAR_SHOW_Y -> true
                y < TOOLBAR_HIDE_Y -> false
                else -> toolbarVisible
            }
        applyVisibility()
    }

    fun consumesClick(nx: Float, ny: Float): Boolean {
        if (!::view.isInitialized || view.visibility != View.VISIBLE) return false
        if (launcherVisible) return true
        return toolbarVisible && ny.coerceIn(0f, 1f) >= TOOLBAR_HIDE_Y
    }

    fun clickAt(nx: Float, ny: Float) {
        if (!consumesClick(nx, ny)) return
        val w = view.width.coerceAtLeast(1)
        val h = view.height.coerceAtLeast(1)
        val x = nx.coerceIn(0f, 1f) * w
        val y = ny.coerceIn(0f, 1f) * h
        val now = SystemClock.uptimeMillis()
        val down = obtain(now, MotionEvent.ACTION_DOWN, x, y)
        val up = obtain(now + 16, MotionEvent.ACTION_UP, x, y)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    fun scrollAt(
        nx: Float,
        ny: Float,
        vScroll: Float,
        hScroll: Float,
    ) {
        if (!launcherVisible || !consumesClick(nx, ny)) return
        val w = view.width.coerceAtLeast(1)
        val h = view.height.coerceAtLeast(1)
        val x = nx.coerceIn(0f, 1f) * w
        val y = ny.coerceIn(0f, 1f) * h
        val now = SystemClock.uptimeMillis()
        val props =
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        val coords =
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
                setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
            }
        val scroll =
            MotionEvent.obtain(
                now,
                now,
                MotionEvent.ACTION_SCROLL,
                1,
                arrayOf(props),
                arrayOf(coords),
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_MOUSE,
                0,
            )
        view.dispatchGenericMotionEvent(scroll)
        scroll.recycle()
        if (kotlin.math.abs(vScroll) < 0.01f && kotlin.math.abs(hScroll) < 0.01f) return
        val dy =
            when {
                vScroll > 0f -> 72f
                vScroll < 0f -> -72f
                else -> 0f
            }
        val dx =
            when {
                hScroll > 0f -> 72f
                hScroll < 0f -> -72f
                else -> 0f
            }
        val endX = (x + dx).coerceIn(0f, w.toFloat())
        val endY = (y + dy).coerceIn(0f, h.toFloat())
        val down = obtain(now + 1, MotionEvent.ACTION_DOWN, x, y)
        val move1 = obtain(now + 12, MotionEvent.ACTION_MOVE, (x + endX) / 2f, (y + endY) / 2f)
        val move2 = obtain(now + 24, MotionEvent.ACTION_MOVE, endX, endY)
        val up = obtain(now + 36, MotionEvent.ACTION_UP, endX, endY)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(move1)
        view.dispatchTouchEvent(move2)
        view.dispatchTouchEvent(up)
        down.recycle()
        move1.recycle()
        move2.recycle()
        up.recycle()
    }

    private fun obtain(
        time: Long,
        action: Int,
        x: Float,
        y: Float,
    ): MotionEvent =
        MotionEvent.obtain(time, time, action, x, y, 0)

    companion object {
        // Show only at the very bottom edge so video playback controls stay reachable.
        // Once visible, keep the bar up while the pointer is over the toolbar buttons.
        const val TOOLBAR_SHOW_Y = 0.975f
        const val TOOLBAR_HIDE_Y = 0.88f
    }
}
