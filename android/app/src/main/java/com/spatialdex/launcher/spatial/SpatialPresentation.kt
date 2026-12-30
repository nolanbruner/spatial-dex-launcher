package com.spatialdex.launcher.spatial

import android.app.Activity
import android.app.Presentation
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
import com.spatialdex.launcher.ui.desktop.DesktopHomeOverlay
import com.spatialdex.privilege.LaunchableApp

class SpatialPresentation(
    private val activity: Activity,
    private val presentationDisplay: Display,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
    private val panelVideoPlayer: PanelVideoPlayer,
    private val panelGeometryMode: PanelGeometryMode,
    private val onPanelModeChanged: (PanelContentMode) -> Unit,
) : Presentation(activity, presentationDisplay), SurfaceHolder.Callback, GlassesPresentation {

    private lateinit var surfaceView: SurfaceView
    private lateinit var cursorView: CursorOverlayView
    private lateinit var desktopHome: DesktopHomeOverlay
    private var desktopHomeVisible = true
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
        window?.keepPhoneImeTarget()
        surfaceView = SurfaceView(context)
        surfaceView.setZOrderOnTop(false)
        surfaceView.setZOrderMediaOverlay(false)
        surfaceView.holder.setFormat(PixelFormat.RGBA_8888)
        cursorView = CursorOverlayView(context)
        desktopHome = DesktopHomeOverlay(activity)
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
            }
        desktopHome.attach(root)
        root.addView(
            cursorView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        setContentView(root)
        desktopHome.attachToWindow(window?.decorView)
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
                event.isFromSource(android.view.InputDevice.SOURCE_MOUSE_RELATIVE) ||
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
        // Home and hover toolbar use the screen overlay so clicks land on Compose.
        // App interaction keeps the Filament panel-UV cursor so the pointer stays
        // glued to the desktop while the head moves.
        val overlayPointer =
            desktopHomeVisible || (::desktopHome.isInitialized && desktopHome.toolbarVisible)
        if (overlayPointer) {
            filamentScene?.setDesktopCursor(normalizedX, normalizedY, show = false, pressed)
            if (::cursorView.isInitialized) {
                cursorView.visibility = View.VISIBLE
                cursorView.setCursor(normalizedX, normalizedY, show, pressed)
            }
            return
        }
        filamentScene?.setDesktopCursor(normalizedX, normalizedY, show, pressed)
        if (::cursorView.isInitialized) {
            cursorView.visibility = View.GONE
            cursorView.setCursor(normalizedX, normalizedY, show = false, pressed)
        }
    }

    override fun bindDesktopHome(
        apps: List<LaunchableApp>,
        visible: Boolean,
        onLaunchApp: (LaunchableApp) -> Unit,
        onHome: () -> Unit,
        onApps: () -> Unit,
        onRecenter: () -> Unit,
        onBack: () -> Unit,
        onSwitchView: () -> Unit,
        onCloseLauncher: () -> Unit,
        viewLabel: String,
        canCloseLauncher: Boolean,
        emptyBackdrop: Boolean,
        statusLine: String?,
        searchQuery: String,
        onSearchQueryChange: (String) -> Unit,
        onSearchActivated: () -> Unit,
    ) {
        if (!::desktopHome.isInitialized) return
        desktopHome.apps = apps
        desktopHome.visible = true
        desktopHome.launcherVisible = visible
        desktopHome.emptyBackdrop = emptyBackdrop
        desktopHomeVisible = visible
        desktopHome.statusLine = statusLine
        if (desktopHome.searchQuery != searchQuery) {
            desktopHome.pageIndex = 0
        }
        desktopHome.searchQuery = searchQuery
        desktopHome.onSearchQueryChange = onSearchQueryChange
        desktopHome.onSearchActivated = onSearchActivated
        desktopHome.onLaunchApp = onLaunchApp
        desktopHome.onHome = onHome
        desktopHome.onApps = onApps
        desktopHome.onRecenter = onRecenter
        desktopHome.onBack = onBack
        desktopHome.onSwitchView = onSwitchView
        desktopHome.onCloseLauncher = onCloseLauncher
        desktopHome.viewLabel = viewLabel
        desktopHome.canCloseLauncher = canCloseLauncher
        desktopHome.applyVisibility()
        Log.i(TAG, "bindDesktopHome apps=${apps.size} visible=$visible")
    }

    override fun hoverDesktopHome(normalizedX: Float, normalizedY: Float) {
        if (::desktopHome.isInitialized) desktopHome.setHover(normalizedX, normalizedY)
    }

    override fun desktopToolbarVisible(): Boolean =
        ::desktopHome.isInitialized && desktopHome.toolbarVisible

    override fun clickDesktopHome(normalizedX: Float, normalizedY: Float) {
        if (::desktopHome.isInitialized) desktopHome.clickAt(normalizedX, normalizedY)
    }

    override fun scrollDesktopHome(
        normalizedX: Float,
        normalizedY: Float,
        vScroll: Float,
        hScroll: Float,
    ) {
        if (::desktopHome.isInitialized) {
            desktopHome.scrollAt(normalizedX, normalizedY, vScroll, hScroll)
        }
    }

    override fun desktopOverlayConsumesClick(normalizedX: Float, normalizedY: Float): Boolean =
        ::desktopHome.isInitialized && desktopHome.consumesClick(normalizedX, normalizedY)

    override fun focusDesktopLibrary() {
        if (!::desktopHome.isInitialized) return
        desktopHome.appsFocused = true
        desktopHome.applyVisibility()
    }

    override fun clearDesktopLibraryFocus() {
        if (!::desktopHome.isInitialized) return
        desktopHome.appsFocused = false
    }

    override fun handleDesktopHomeKey(event: KeyEvent): Boolean =
        ::desktopHome.isInitialized && desktopHome.handleSearchKey(event)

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
        return mode == PanelContentMode.VideoOes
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