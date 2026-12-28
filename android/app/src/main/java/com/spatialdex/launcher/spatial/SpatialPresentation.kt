package com.spatialdex.launcher.spatial

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.domain.PanelGeometryMode
import com.spatialdex.launcher.domain.ViewReferenceFrame
import com.spatialdex.launcher.media.PanelVideoPlayer

class SpatialPresentation(
    context: Context,
    private val presentationDisplay: Display,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
    private val panelVideoPlayer: PanelVideoPlayer,
    private val panelGeometryMode: PanelGeometryMode,
    private val onPanelModeChanged: (PanelContentMode) -> Unit,
) : Presentation(context, presentationDisplay), SurfaceHolder.Callback, GlassesPresentation {

    private lateinit var surfaceView: SurfaceView
    private lateinit var cursorView: CursorOverlayView
    private var filamentScene: FilamentScene? = null
    private var pendingAppAttach: ((android.view.Surface) -> Unit)? = null
    private var pendingAppDetach: (() -> Unit)? = null
    private var pendingPanelVideo = false
    private var pointerHandler: ((MotionEvent) -> Boolean)? = null
    private var keyHandler: ((KeyEvent) -> Boolean)? = null
    // Main looper vsync: per-display Choreographer often never ticks on HDMI Presentation.
    private val choreographer: Choreographer = Choreographer.getInstance()
    private var frameLoopActive = false
    private var renderGeneration = 0

    private val frameCallback =
        object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!frameLoopActive) return
                filamentScene?.onFrame(frameTimeNanos)
                choreographer.postFrameCallback(this)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.applyImmersivePresentation()
        surfaceView = SurfaceView(context)
        surfaceView.setZOrderOnTop(false)
        surfaceView.setZOrderMediaOverlay(false)
        surfaceView.holder.setFormat(PixelFormat.RGBA_8888)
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
        Log.i(TAG, "Presentation on display id=${presentationDisplay.displayId} name=${presentationDisplay.name}")
    }

    override fun onStop() {
        stopFrameLoop()
        super.onStop()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        ensureFilamentScene(holder)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        ensureFilamentScene(holder)
        filamentScene?.onSurfaceResize(width, height)
        Log.i(
            TAG,
            "Filament surface ${width}x$height on display ${presentationDisplay.displayId} " +
                "renderReady=${filamentScene?.isRenderReady()}",
        )
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        renderGeneration++
        stopFrameLoop()
        destroyFilamentScene()
    }

    override fun pauseRendering() {
        renderGeneration++
        stopFrameLoop()
        filamentScene?.detachVideoSurface()
        destroyFilamentScene()
    }

    override fun activatePanelVideo() {
        val scene = filamentScene
        if (scene == null) {
            Log.i(TAG, "activatePanelVideo queued (Filament not ready)")
            pendingPanelVideo = true
            return
        }
        pendingPanelVideo = false
        setCursor(0.5f, 0.5f, show = false, pressed = false)
        scene.requestVideoActivation()
    }

    fun isFilamentPipelineReady(): Boolean = filamentScene?.isRenderReady() == true

    override fun activateAppSurface(
        onAttach: (android.view.Surface) -> Unit,
        onDetach: () -> Unit,
    ) {
        val scene = filamentScene
        if (scene == null) {
            Log.i(TAG, "activateAppSurface queued (Filament not ready)")
            pendingAppAttach = onAttach
            pendingAppDetach = onDetach
            return
        }
        scene.requestAppSurfaceActivation(onAttach, onDetach)
        setCursor(0.5f, 0.5f, show = true, pressed = false)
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
        // 3D: cursor lives on the Filament panel (head-tracks). Screen overlay drifts.
        filamentScene?.setDesktopCursor(normalizedX, normalizedY, show, pressed)
        if (::cursorView.isInitialized) {
            cursorView.visibility = View.GONE
            cursorView.setCursor(normalizedX, normalizedY, show = false, pressed)
        }
    }

    private fun ensureFilamentScene(holder: SurfaceHolder) {
        if (!isShowing) return
        try {
            if (filamentScene == null) {
                filamentScene =
                    FilamentScene(
                        surfaceView,
                        presentationDisplay,
                        poseProvider,
                        viewReference,
                        panelGeometryMode = panelGeometryMode,
                        onPanelModeChanged = onPanelModeChanged,
                    ).also {
                        it.bindPanelVideoPlayer(panelVideoPlayer)
                    }
                flushPendingAppSurface()
                flushPendingPanelVideo()
                startFrameLoop()
                Log.i("SpatialDex", "FilamentScene created")
            }
            holder.surface?.takeIf { it.isValid }?.let { surface ->
                filamentScene?.bindPresentationSurface(surface)
            }
            Log.i(
                "SpatialDex",
                "3D pipeline renderReady=${filamentScene?.isRenderReady()} " +
                    "display=${presentationDisplay.displayId}",
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Filament init failed on presentation display", t)
            Log.e("SpatialDex", "3D panel failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun flushPendingAppSurface() {
        val attach = pendingAppAttach ?: return
        val detach = pendingAppDetach ?: {}
        pendingAppAttach = null
        pendingAppDetach = null
        filamentScene?.requestAppSurfaceActivation(attach, detach)
    }

    private fun flushPendingPanelVideo() {
        if (!pendingPanelVideo) return
        pendingPanelVideo = false
        filamentScene?.requestVideoActivation()
    }

    override fun wasVideoPanelActive(): Boolean {
        val mode = filamentScene?.panelContentMode()
        return mode == PanelContentMode.VideoOes || mode == PanelContentMode.AppSurface
    }

    private fun destroyFilamentScene() {
        val scene = filamentScene ?: return
        filamentScene = null
        try {
            scene.detachVideoSurface()
            scene.destroy()
        } catch (t: Throwable) {
            Log.e(TAG, "Filament destroy failed", t)
        }
    }

    private fun startFrameLoop() {
        if (frameLoopActive) return
        frameLoopActive = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun stopFrameLoop() {
        frameLoopActive = false
        choreographer.removeFrameCallback(frameCallback)
    }

    companion object {
        private const val TAG = "SpatialPresentation"
    }
}