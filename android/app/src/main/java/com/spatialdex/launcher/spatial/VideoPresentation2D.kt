package com.spatialdex.launcher.spatial

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.media.PanelVideoPlayer

/**
 * Fullscreen glasses Presentation without Filament.
 * Producers: ExoPlayer (video) or VirtualDisplay (Desktop apps) swap on the same [SurfaceView].
 * [CursorOverlayView] sits above the surface so the pointer is visible on HDMI.
 */
class VideoPresentation2D(
    context: Context,
    private val presentationDisplay: Display,
    private val panelVideoPlayer: PanelVideoPlayer,
    private val onPanelModeChanged: (PanelContentMode) -> Unit,
) : Presentation(context, presentationDisplay), SurfaceHolder.Callback, GlassesPresentation {

    private lateinit var surfaceView: SurfaceView
    private lateinit var cursorView: CursorOverlayView
    private var surfaceReady = false
    private var contentMode = Content.None
    private var pendingAppAttach: ((Surface) -> Unit)? = null
    private var pendingAppDetach: (() -> Unit)? = null
    private var appDetach: (() -> Unit)? = null
    private var pointerHandler: ((MotionEvent) -> Boolean)? = null
    private var keyHandler: ((KeyEvent) -> Boolean)? = null

    private enum class Content {
        None,
        Video,
        App,
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.applyImmersivePresentation()
        window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
        )
        surfaceView = SurfaceView(context)
        // Content surface behind the window so CursorOverlayView paints above it.
        surfaceView.setZOrderOnTop(false)
        surfaceView.setZOrderMediaOverlay(false)
        cursorView = CursorOverlayView(context)
        val root =
            FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                addView(
                    surfaceView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                addView(
                    cursorView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        setContentView(root)
        surfaceView.holder.addCallback(this)
        Log.i(TAG, "2D presentation on display id=${presentationDisplay.displayId} name=${presentationDisplay.name}")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        flushPendingApp()
        if (contentMode == Content.None && pendingAppAttach == null) {
            attachVideo(holder.surface)
        } else if (contentMode == Content.Video) {
            attachVideo(holder.surface)
        }
        Log.i(TAG, "2D surface created mode=$contentMode")
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Log.i(TAG, "2D surface ${width}x$height on display ${presentationDisplay.displayId}")
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        detachProducers()
    }

    override fun pauseRendering() {
        detachProducers()
    }

    override fun activatePanelVideo() {
        pendingAppAttach = null
        pendingAppDetach = null
        releaseAppProducer()
        setCursor(0.5f, 0.5f, show = false, pressed = false)
        val surface = surfaceView.holder.surface
        if (surfaceReady && surface.isValid) {
            attachVideo(surface)
        } else {
            contentMode = Content.Video
            Log.i(TAG, "activatePanelVideo queued (2D surface not ready)")
        }
    }

    override fun activateAppSurface(
        onAttach: (Surface) -> Unit,
        onDetach: () -> Unit,
    ) {
        val live = surfaceView.holder.surface
        if (contentMode == Content.App && surfaceReady && live.isValid) {
            pendingAppAttach = null
            pendingAppDetach = onDetach
            appDetach = onDetach
            Log.i(TAG, "2D app surface already active — reusing")
            onAttach(live)
            setCursor(0.5f, 0.5f, show = true, pressed = false)
            return
        }
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        if (contentMode == Content.Video) {
            contentMode = Content.None
        }
        pendingAppAttach = onAttach
        pendingAppDetach = onDetach
        if (surfaceReady) {
            flushPendingApp()
        } else {
            Log.i(TAG, "activateAppSurface queued (2D surface not ready)")
        }
    }

    override fun setInputHandlers(
        pointer: ((MotionEvent) -> Boolean)?,
        key: ((KeyEvent) -> Boolean)?,
    ) {
        pointerHandler = pointer
        keyHandler = key
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (pointerHandler?.invoke(event) == true) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val mouse =
            event.isFromSource(android.view.InputDevice.SOURCE_MOUSE) ||
                (
                    event.pointerCount > 0 &&
                        event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
                )
        if (mouse && pointerHandler?.invoke(event) == true) return true
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (keyHandler?.invoke(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun setCursor(
        normalizedX: Float,
        normalizedY: Float,
        show: Boolean,
        pressed: Boolean,
    ) {
        if (!::cursorView.isInitialized) return
        cursorView.setCursor(normalizedX, normalizedY, show, pressed)
    }

    override fun wasVideoPanelActive(): Boolean =
        contentMode == Content.Video &&
            panelVideoPlayer.state.value.phase == MediaPlaybackPhase.Playing

    private fun flushPendingApp() {
        val attach = pendingAppAttach ?: return
        val detach = pendingAppDetach ?: {}
        pendingAppAttach = null
        pendingAppDetach = null
        val surface = surfaceView.holder.surface
        if (!surface.isValid) {
            Log.e(TAG, "2D app attach aborted — invalid surface")
            return
        }
        releaseAppProducer()
        appDetach = detach
        contentMode = Content.App
        onPanelModeChanged(PanelContentMode.AppSurface)
        Log.i(TAG, "2D app surface attach")
        attach(surface)
        setCursor(0.5f, 0.5f, show = true, pressed = false)
    }

    private fun attachVideo(surface: Surface) {
        releaseAppProducer()
        panelVideoPlayer.attachSurface(surface)
        contentMode = Content.Video
        onPanelModeChanged(PanelContentMode.Video2D)
        Log.i(TAG, "2D video surface attached")
    }

    private fun releaseAppProducer() {
        val detach = appDetach
        appDetach = null
        if (detach != null) {
            try {
                detach()
            } catch (t: Throwable) {
                Log.w(TAG, "2D app detach failed", t)
            }
        }
    }

    private fun detachProducers() {
        panelVideoPlayer.detachSurfaceBlocking()
        releaseAppProducer()
        contentMode = Content.None
        onPanelModeChanged(PanelContentMode.PlaceholderSolid)
        setCursor(0.5f, 0.5f, show = false, pressed = false)
    }

    companion object {
        private const val TAG = "VideoPresentation2D"
    }
}
