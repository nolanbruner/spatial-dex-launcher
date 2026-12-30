package com.spatialdex.launcher.spatial

import android.app.Activity
import android.app.Presentation
import android.graphics.Color
import android.graphics.PixelFormat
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
import com.spatialdex.launcher.ui.desktop.DesktopHomeOverlay
import com.spatialdex.privilege.LaunchableApp

/**
 * Fullscreen glasses Presentation without Filament.
 * Producers: ExoPlayer (video) or VirtualDisplay (Desktop apps) swap on the same [SurfaceView].
 * [CursorOverlayView] sits above the surface so the pointer is visible on HDMI.
 */
class VideoPresentation2D(
    private val activity: Activity,
    private val presentationDisplay: Display,
    private val panelVideoPlayer: PanelVideoPlayer,
    private val onPanelModeChanged: (PanelContentMode) -> Unit,
) : Presentation(activity, presentationDisplay), SurfaceHolder.Callback, GlassesPresentation {

    private lateinit var surfaceView: SurfaceView
    private lateinit var cursorView: CursorOverlayView
    private lateinit var desktopHome: DesktopHomeOverlay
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
        window?.keepPhoneImeTarget()
        window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
        )
        surfaceView = SurfaceView(context)
        // Content surface behind the window so CursorOverlayView paints above it.
        surfaceView.setZOrderOnTop(false)
        surfaceView.setZOrderMediaOverlay(false)
        surfaceView.holder.setFormat(PixelFormat.RGBA_8888)
        surfaceView.holder.setFixedSize(1920, 1080)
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
        Log.i(TAG, "2D presentation on display id=${presentationDisplay.displayId} name=${presentationDisplay.name}")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        flushPendingApp()
        if (contentMode == Content.Video) {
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
        if (!::cursorView.isInitialized) return
        cursorView.setCursor(normalizedX, normalizedY, show, pressed)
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
