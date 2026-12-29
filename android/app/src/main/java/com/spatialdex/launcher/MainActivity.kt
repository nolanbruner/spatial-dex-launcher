package com.spatialdex.launcher

import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.spatialdex.launcher.spatial.FilamentInit
import com.spatialdex.launcher.spatial.SpatialSession
import com.spatialdex.launcher.ui.controller.ControllerScreen
import com.spatialdex.launcher.ui.controller.ControllerViewModel
import com.spatialdex.launcher.ui.theme.ControllerTheme

class MainActivity : ComponentActivity() {

    private val app: SpatialDexApplication
        get() = application as SpatialDexApplication

    private val repository
        get() = app.repository
    private val panelVideoPlayer
        get() = app.panelVideoPlayer
    private val spatialSession: SpatialSession
        get() = app.sessionFor(this)

    private val viewModel: ControllerViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ControllerViewModel(repository, spatialSession, panelVideoPlayer) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FilamentInit.ensureLoaded()
        super.onCreate(savedInstanceState)
        actionBar?.hide()
        spatialSession.attachActivity(this)
        spatialSession.start()
        setContent {
            ControllerTheme {
                Surface(Modifier.fillMaxSize()) {
                    ControllerScreen(viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        spatialSession.attachActivity(this)
        spatialSession.start()
        // USB attach can arrive while this task is already resumed; keep IMU
        // and the glasses Presentation bound to this instance.
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            spatialSession.onResume()
        }
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        spatialSession.attachActivity(this)
        spatialSession.onResume()
    }

    override fun onPause() {
        spatialSession.onPause()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) spatialSession.syncPointerCapture()
    }

    override fun onDestroy() {
        if (isFinishing) {
            app.releaseForegroundSession()
        }
        super.onDestroy()
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val captured = window.decorView.hasPointerCapture()
        if ((captured || isMouseEvent(event)) &&
            spatialSession.shouldRoutePointerToGlasses()
        ) {
            spatialSession.onExternalMouseEvent(event, captured = captured)
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (isMouseEvent(event) && spatialSession.shouldRoutePointerToGlasses()) {
            spatialSession.onExternalMouseEvent(event)
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isKeyboardEvent(event) &&
            spatialSession.shouldRoutePointerToGlasses() &&
            spatialSession.onExternalKeyEvent(event)
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    // TODO: fix back button to undo changes, back navigate. System Back is not
    // handled here, so a phone Back press backgrounds MainActivity even while
    // the glasses desktop session is running.

    private fun isMouseEvent(event: MotionEvent): Boolean {
        if (event.device?.isVirtual == true ||
            event.device?.name.equals("Virtual", ignoreCase = true)
        ) {
            return spatialSession.shouldRoutePointerToGlasses()
        }
        return event.isFromSource(InputDevice.SOURCE_MOUSE) ||
            event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE) ||
            (
                event.isFromSource(InputDevice.SOURCE_CLASS_POINTER) &&
                    event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
            )
    }

    private fun isKeyboardEvent(event: KeyEvent): Boolean =
        event.isFromSource(InputDevice.SOURCE_KEYBOARD) ||
            event.device?.supportsSource(InputDevice.SOURCE_KEYBOARD) == true
}
