package com.spatialdex.launcher.spatial

import android.app.Activity
import android.app.Presentation
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.domain.PanelGeometryMode
import com.spatialdex.launcher.domain.ViewReferenceFrame
import com.spatialdex.launcher.media.PanelVideoPlayer
import com.spatialdex.privilege.InputInjector
import com.spatialdex.privilege.LaunchableApp
import com.spatialdex.privilege.MultiPanelManager
import com.spatialdex.privilege.PrivilegeGateway
import android.view.MotionEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SpatialSession(
    activity: Activity,
    private val repository: GlassesRepository,
    private val scope: CoroutineScope,
    private val panelVideoPlayer: PanelVideoPlayer,
) : DisplayManager.DisplayListener {

    private var activity: Activity = activity

    private val displayManager =
        activity.applicationContext.getSystemService(DisplayManager::class.java)

    val privilegeGateway = PrivilegeGateway()
    val inputInjector = InputInjector(privilegeGateway)
    val multiPanelManager =
        MultiPanelManager(activity.applicationContext, privilegeGateway, inputInjector)

    private val _viewReference = MutableStateFlow(ViewReferenceFrame())
    val viewReference: StateFlow<ViewReferenceFrame> = _viewReference.asStateFlow()

    private val _panelContentMode = MutableStateFlow(PanelContentMode.PlaceholderSolid)
    val panelContentMode: StateFlow<PanelContentMode> = _panelContentMode.asStateFlow()

    private val _resumeVideoHint = MutableStateFlow(false)
    val resumeVideoHint: StateFlow<Boolean> = _resumeVideoHint.asStateFlow()

    private val _debugFlatPanel = MutableStateFlow(false)
    val debugFlatPanel: StateFlow<Boolean> = _debugFlatPanel.asStateFlow()

    /** 3D Filament panel is the default; 2D remains a debug fallback. */
    private val _spatialMode = MutableStateFlow(true)
    val spatialMode: StateFlow<Boolean> = _spatialMode.asStateFlow()

    private val _desktopLaunchHint = MutableStateFlow<String?>(null)
    val desktopLaunchHint: StateFlow<String?> = _desktopLaunchHint.asStateFlow()

    fun clearDesktopLaunchHint() {
        _desktopLaunchHint.value = null
    }

    private var presentation: Presentation? = null
    private var presentationDisplayId: Int = Display.INVALID_DISPLAY
    private var imuPausedForActivity = false
    private var activityResumed = false
    private var videoActiveBeforePause = false
    private var appActiveBeforePause = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private var displayRemoveDebounce: Runnable? = null
    /** Normalized pointer for BT mouse → VirtualDisplay (relative accumulation). */
    private var mouseNx = 0.5f
    private var mouseNy = 0.5f
    private var lastMouseAbsX = Float.NaN
    private var lastMouseAbsY = Float.NaN
    private var mouseDragged = false
    @Volatile private var loggedMouseEvent = false
    private var mouseMoveLogCount = 0
    private var started = false
    private val desktopAttachTimeout =
        Runnable {
            if (_desktopLaunchHint.value?.startsWith("Opening") == true) {
                _desktopLaunchHint.value =
                    "Panel attach timed out — Recenter, toggle 3D, or reconnect USB"
            }
        }

    fun hasDesktopSession(): Boolean =
        multiPanelManager.slots.value.isNotEmpty() ||
            _panelContentMode.value == PanelContentMode.AppSurface

    /**
     * Forward a Bluetooth / USB mouse event from the phone Activity onto the focused
     * VirtualDisplay. Relative axes only — never map phone-screen absolute coords onto
     * the VD (that teleports the cursor and feels like "losing" it).
     */
    fun onExternalMouseEvent(event: MotionEvent, captured: Boolean = false): Boolean {
        if (!hasDesktopSession()) return false
        if (!captured &&
            !event.isFromSource(android.view.InputDevice.SOURCE_CLASS_POINTER) &&
            !event.isFromSource(android.view.InputDevice.SOURCE_MOUSE)
        ) {
            return false
        }
        val (deskW, deskH) = multiPanelManager.focusedSizePx()
        var relX = event.getAxisValue(MotionEvent.AXIS_RELATIVE_X)
        var relY = event.getAxisValue(MotionEvent.AXIS_RELATIVE_Y)
        val moving =
            event.actionMasked == MotionEvent.ACTION_MOVE ||
                event.actionMasked == MotionEvent.ACTION_HOVER_MOVE ||
                event.actionMasked == MotionEvent.ACTION_HOVER_ENTER
        if (!loggedMouseEvent) {
            loggedMouseEvent = true
            Log.i(
                TAG,
                "mouse first src=${event.source} device=${event.device?.name} " +
                    "action=${event.actionMasked} x=${event.x} y=${event.y} " +
                    "rel=$relX,$relY captured=$captured",
            )
        }
        var fromAbsoluteX = false
        var fromAbsoluteY = false
        if (moving) {
            if (captured && relX == 0f && relY == 0f) {
                relX = event.x
                relY = event.y
            } else if (!captured) {
                // D06 mixes RELATIVE_Y with absolute X (or the reverse). Fill each
                // zero axis from frame-to-frame absolute deltas independently.
                if (relX == 0f && !lastMouseAbsX.isNaN()) {
                    val dx = event.x - lastMouseAbsX
                    if (dx != 0f) {
                        relX = dx
                        fromAbsoluteX = true
                    }
                }
                if (relY == 0f && !lastMouseAbsY.isNaN()) {
                    val dy = event.y - lastMouseAbsY
                    if (dy != 0f) {
                        relY = dy
                        fromAbsoluteY = true
                    }
                }
            }
            if (relX == 0f && relY == 0f) {
                val gx = event.getAxisValue(MotionEvent.AXIS_GESTURE_X_OFFSET)
                val gy = event.getAxisValue(MotionEvent.AXIS_GESTURE_Y_OFFSET)
                if (gx != 0f || gy != 0f) {
                    relX = gx * 48f
                    relY = gy * 48f
                    fromAbsoluteX = false
                    fromAbsoluteY = false
                }
            }
        }
        if (moving && mouseMoveLogCount < 6) {
            mouseMoveLogCount++
            Log.i(
                TAG,
                "mouse move #$mouseMoveLogCount x=${event.x} y=${event.y} " +
                    "d=$relX,$relY nx=$mouseNx ny=$mouseNy",
            )
        }
        if (!captured &&
            (
                moving ||
                    event.actionMasked == MotionEvent.ACTION_HOVER_ENTER ||
                    event.actionMasked == MotionEvent.ACTION_DOWN
            )
        ) {
            lastMouseAbsX = event.x
            lastMouseAbsY = event.y
        }
        if (relX != 0f || relY != 0f) {
            // Absolute window deltas are in the receiving display's pixels (phone ~1080
            // or HDMI). Scale so travel covers the VirtualDisplay instead of crawling.
            val gainX = if (fromAbsoluteX) 1.35f else 1f
            val gainY = if (fromAbsoluteY) 1.35f else 1f
            mouseNx = (mouseNx + gainX * relX / deskW.toFloat()).coerceIn(0f, 1f)
            mouseNy = (mouseNy + gainY * relY / deskH.toFloat()).coerceIn(0f, 1f)
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER,
            MotionEvent.ACTION_HOVER_EXIT,
            -> {
                moveCursorOverlay(mouseNx, mouseNy, pressed = false)
                return true
            }
            MotionEvent.ACTION_HOVER_MOVE -> {
                if (event.buttonState != 0 && mouseButtonDown) {
                    beginMouseDragIfNeeded()
                    injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_MOVE)
                } else {
                    moveCursorOverlay(mouseNx, mouseNy, pressed = false)
                }
                return true
            }
            // Mice emit ACTION_DOWN and BUTTON_PRESS (and both UP/RELEASE). One press cycle.
            MotionEvent.ACTION_BUTTON_PRESS,
            MotionEvent.ACTION_DOWN,
            -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN &&
                    !event.isFromSource(android.view.InputDevice.SOURCE_MOUSE) &&
                    event.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE
                ) {
                    if (mouseButtonDown) return true
                    mouseButtonDown = true
                    mouseDragged = true
                    paintCursor(mouseNx, mouseNy, pressed = true)
                    injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_DOWN)
                    return true
                }
                beginMousePress()
                return true
            }
            MotionEvent.ACTION_BUTTON_RELEASE,
            MotionEvent.ACTION_UP,
            -> {
                if (event.actionMasked == MotionEvent.ACTION_UP &&
                    !event.isFromSource(android.view.InputDevice.SOURCE_MOUSE) &&
                    event.getToolType(0) != MotionEvent.TOOL_TYPE_MOUSE
                ) {
                    if (!mouseButtonDown) return true
                    mouseButtonDown = false
                    mouseDragged = false
                    paintCursor(mouseNx, mouseNy, pressed = false)
                    injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_UP)
                    return true
                }
                endMousePress()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.buttonState != 0 && mouseButtonDown) {
                    beginMouseDragIfNeeded()
                    injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_MOVE)
                } else {
                    moveCursorOverlay(mouseNx, mouseNy, pressed = false)
                }
                return true
            }
            MotionEvent.ACTION_SCROLL -> {
                val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                val h = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                if (v != 0f || h != 0f) scrollAtCursor(v, h)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                mouseButtonDown = false
                mouseDragged = false
                injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_CANCEL)
                return true
            }
            else -> return false
        }
    }

    fun onExternalKeyEvent(event: KeyEvent): Boolean {
        if (!hasDesktopSession()) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_POWER,
            -> return false
        }
        // Copy — framework recycles the original after dispatch.
        keyInjectQueue.trySend(KeyEvent(event))
        return true
    }

    /**
     * Hide the phone system pointer while Desktop is open.
     * Do **not** request pointer capture — D06 logs
     * `Cannot request pointer capture, device is not in MODE_POINTER` and then
     * drops mouse events.
     */
    fun syncPointerCapture() {
        activity.runOnUiThread {
            val decor = activity.window?.decorView ?: return@runOnUiThread
            try {
                decor.releasePointerCapture()
                decor.setOnCapturedPointerListener(null)
            } catch (_: Throwable) {
            }
            val hide =
                if (hasDesktopSession() && activityResumed) {
                    android.view.PointerIcon.getSystemIcon(
                        activity,
                        android.view.PointerIcon.TYPE_NULL,
                    )
                } else {
                    null
                }
            decor.pointerIcon = hide
            presentation?.window?.decorView?.pointerIcon = hide
            if (hide == null) {
                lastMouseAbsX = Float.NaN
                lastMouseAbsY = Float.NaN
            }
        }
    }

    fun attachActivity(host: Activity) {
        activity = host
    }

    fun start() {
        if (started) {
            refreshDisplay()
            return
        }
        started = true
        privilegeGateway.start()
        displayManager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        refreshDisplay()
        repository.connection
            .onEach { conn ->
                mainHandler.post {
                    if (conn.isReady && conn.displayAvailable) {
                        showPresentation()
                    } else {
                        multiPanelManager.releaseAll()
                        dismissPresentation(releaseSlots = false)
                    }
                }
            }
            .launchIn(scope)
    }

    fun stop() {
        started = false
        multiPanelManager.releaseAll()
        syncPointerCapture()
        privilegeGateway.stop()
        try {
            displayManager.unregisterDisplayListener(this)
        } catch (_: Throwable) {
        }
        dismissPresentation(releaseSlots = false)
    }

    fun onResume() {
        activityResumed = true
        repository.start()
        if (imuPausedForActivity) {
            repository.resumeImuForActivity()
            imuPausedForActivity = false
        }
        refreshDisplay()
        syncPointerCapture()
        val conn = repository.connection.value
        if (conn.isReady && conn.displayAvailable) {
            showPresentation()
        }
        // Presentation is tied to the Activity; remount the live VirtualDisplay
        // after a config-change recreate instead of leaving Filament on placeholder.
        if (multiPanelManager.slots.value.isNotEmpty()) {
            activateAppPanel()
        } else {
            _resumeVideoHint.value = videoActiveBeforePause
        }
    }

    fun onPause() {
        activityResumed = false
        val mode = _panelContentMode.value
        videoActiveBeforePause =
            mode == PanelContentMode.VideoOes || mode == PanelContentMode.Video2D
        appActiveBeforePause = mode == PanelContentMode.AppSurface
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        // Keep Presentation + VirtualDisplay + IMU while glasses session is up.
        // Launching Settings on the VD can briefly pause the Activity; tearing down
        // here kills head tracking and the desktop panel.
        val glassesUp = presentation?.isShowing == true
        if (!glassesUp) {
            repository.pauseImuForActivity()
            imuPausedForActivity = true
        } else {
            Log.i(TAG, "onPause with Presentation still showing — keeping IMU + panel slots")
        }
    }

    fun recenter(poseProvider: () -> com.spatialdex.launcher.domain.HeadPoseSnapshot) {
        _viewReference.value = _viewReference.value.captureRecenterFrom(poseProvider())
        repository.recenterDof()
    }

    fun activatePanelVideo() {
        appActiveBeforePause = false
        multiPanelManager.releaseAll()
        if (_spatialMode.value) {
            ensureFilamentPresentation()
        }
        (presentation as? GlassesPresentation)?.activatePanelVideo()
    }

    fun activateAppPanel(slotId: String = PRIMARY_SLOT) {
        videoActiveBeforePause = false
        if (_panelContentMode.value != PanelContentMode.AppSurface) {
            panelVideoPlayer.pause()
            panelVideoPlayer.detachSurfaceBlocking()
        }
        activity.runOnUiThread {
            val glasses = ensureDesktopPresentation() ?: return@runOnUiThread
            glasses.activateAppSurface(
                onAttach = { surface -> bindAppSurfaceSlot(slotId, surface) },
                onDetach = { activity.runOnUiThread { multiPanelManager.unbindSlot(slotId) } },
            )
        }
    }

    fun launchAppOnPanel(app: LaunchableApp, slotId: String = PRIMARY_SLOT) {
        videoActiveBeforePause = false
        if (_panelContentMode.value != PanelContentMode.AppSurface) {
            panelVideoPlayer.pause()
            panelVideoPlayer.detachSurfaceBlocking()
        }
        activity.runOnUiThread {
            val glasses = ensureDesktopPresentation()
            if (glasses == null) {
                Log.e(
                    TAG,
                    "launchAppOnPanel: no presentation (${app.label}) " +
                        "showing=${presentation?.isShowing} resumed=$activityResumed " +
                        "finishing=${activity.isFinishing} destroyed=${activity.isDestroyed}",
                )
                _desktopLaunchHint.value = "Glasses display not ready — reconnect USB / cancel DeX"
                refreshDisplay()
                return@runOnUiThread
            }
            mainHandler.removeCallbacks(desktopAttachTimeout)
            _desktopLaunchHint.value =
                "Opening ${app.label}… (${if (_spatialMode.value) "3D" else "2D"})"
            mainHandler.postDelayed(desktopAttachTimeout, 12_000)
            glasses.activateAppSurface(
                onAttach = { surface ->
                    bindAppSurfaceSlot(slotId, surface) {
                        multiPanelManager.launchOn(slotId, app)
                    }
                },
                onDetach = {
                    activity.runOnUiThread { multiPanelManager.unbindSlot(slotId) }
                },
            )
        }
    }

    /**
     * Keep the user's 3D/2D choice. Never tear down a live VirtualDisplay just to
     * switch modes — that crashes apps (Settings InvalidDisplayException).
     * Must run on main thread.
     */
    private fun ensureDesktopPresentation(): GlassesPresentation? {
        val live = presentation as? GlassesPresentation
        if (live != null && presentation?.isShowing == true) {
            return live
        }
        showPresentation()
        val shown = presentation as? GlassesPresentation
        return if (shown != null && presentation?.isShowing == true) shown else null
    }

    /**
     * Always landscape desktop metrics so apps (Settings) use large-screen layouts —
     * not phone portrait chrome. Full DeX steals HDMI; this approximates DeX density
     * without handing the glasses display to Samsung.
     * 2D: match HDMI size when landscape; keep desktop dpi (~240).
     */
    private fun virtualDisplayMetrics(): Triple<Int, Int, Int> {
        val deskW = com.spatialdex.privilege.AppSurfaceSession.DEFAULT_WIDTH
        val deskH = com.spatialdex.privilege.AppSurfaceSession.DEFAULT_HEIGHT
        val deskDpi = com.spatialdex.privilege.AppSurfaceSession.DEFAULT_DPI
        if (_spatialMode.value) {
            Log.i(TAG, "3D VirtualDisplay metrics ${deskW}x$deskH@$deskDpi (desktop)")
            return Triple(deskW, deskH, deskDpi)
        }
        val display = DisplayDiscovery.findPresentationDisplay(activity)
        val mode = display?.mode
        val physW = mode?.physicalWidth?.takeIf { it > 0 }
        val physH = mode?.physicalHeight?.takeIf { it > 0 }
        val w: Int
        val h: Int
        if (physW != null && physH != null && physW >= physH) {
            w = physW
            h = physH
        } else {
            w = deskW
            h = deskH
        }
        // Force desktop dpi even if HDMI reports phone density — phone dpi → phone UI.
        Log.i(TAG, "2D VirtualDisplay metrics ${w}x$h@$deskDpi (desktop dpi, HDMI=${physW}x$physH)")
        return Triple(w, h, deskDpi)
    }

    private fun bindAppSurfaceSlot(
        slotId: String,
        surface: android.view.Surface,
        afterOpen: () -> Unit = {},
    ) {
        activity.runOnUiThread {
            Log.i(TAG, "bindAppSurfaceSlot slot=$slotId valid=${surface.isValid}")
            val (w, h, dpi) = virtualDisplayMetrics()
            val opened = multiPanelManager.openSlot(slotId, surface, w, h, dpi)
            if (opened == null) {
                mainHandler.removeCallbacks(desktopAttachTimeout)
                val detail = multiPanelManager.lastOpenError ?: "max slots or VirtualDisplay failed"
                _desktopLaunchHint.value = "Panel slot failed: $detail"
                Log.e(TAG, "bindAppSurfaceSlot failed: $detail")
                return@runOnUiThread
            }
            multiPanelManager.focus(slotId)
            afterOpen()
            mainHandler.removeCallbacks(desktopAttachTimeout)
            val slotErr =
                multiPanelManager.slots.value
                    .firstOrNull { it.id == slotId }
                    ?.errorMessage
            _desktopLaunchHint.value = slotErr
            syncPointerCapture()
            // Ensure pose stream is alive after elevated launch / brief Activity pauses.
            if (imuPausedForActivity || repository.pose.value.source ==
                com.spatialdex.launcher.domain.PoseSource.Stale
            ) {
                repository.resumeImuForActivity()
                imuPausedForActivity = false
            }
        }
    }

    private fun ensureFilamentPresentation() {
        if (!_spatialMode.value) return
        if (!canPresent()) return
        if (DisplayDiscovery.findPresentationDisplay(activity) == null) return
        val spatial = presentation as? SpatialPresentation
        if (spatial != null && spatial.isShowing && spatial.isFilamentPipelineReady()) return
        activity.runOnUiThread {
            when {
                spatial != null && spatial.isShowing && !spatial.isFilamentPipelineReady() -> {
                    Log.w(TAG, "ensureFilamentPresentation: rebuilding dead Filament scene")
                    restartPresentation()
                }
                presentation == null || presentation?.isShowing != true -> {
                    Log.w(TAG, "ensureFilamentPresentation: showing presentation")
                    showPresentation()
                }
            }
        }
    }

    fun openSecondPanelSlot(): Boolean {
        if (!multiPanelManager.canOpenMore()) return false
        // Second slot shares the same Filament surface in this slice; focus/budget only.
        // Full dual-mesh arrives when Filament hosts two entities.
        multiPanelManager.focus(SECONDARY_SLOT)
        return true
    }

    private data class TrackpadInject(
        val nx: Float,
        val ny: Float,
        val action: Int,
        val vScroll: Float = 0f,
        val hScroll: Float = 0f,
    )

    /**
     * Click / scroll / drag only. Hover must NOT share this queue — HOVER flooded it and
     * delayed taps by seconds (shell tap logged late / felt like "tap does nothing").
     */
    private val trackpadInjectQueue = Channel<TrackpadInject>(Channel.UNLIMITED)
    private val keyInjectQueue = Channel<KeyEvent>(Channel.UNLIMITED)

    private val _cursorUv = MutableStateFlow(0.5f to 0.5f)
    /** Normalized pointer on the VirtualDisplay (laptop-style trackpad cursor). */
    val cursorUv: StateFlow<Pair<Float, Float>> = _cursorUv.asStateFlow()

    @Volatile private var pendingHoverNx = 0.5f
    @Volatile private var pendingHoverNy = 0.5f
    @Volatile private var hoverDirty = false
    @Volatile private var lastTapMs = 0L
    @Volatile private var mouseButtonDown = false

    init {
        scope.launch(Dispatchers.Default.limitedParallelism(1)) {
            for (evt in trackpadInjectQueue) {
                try {
                    when (evt.action) {
                        ACTION_TAP -> multiPanelManager.tapOnFocused(evt.nx, evt.ny)
                        ACTION_SCROLL ->
                            multiPanelManager.scrollOnFocused(
                                evt.nx,
                                evt.ny,
                                evt.vScroll,
                                evt.hScroll,
                            )
                        else -> multiPanelManager.injectOnFocused(evt.nx, evt.ny, evt.action)
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "injectTrackpad failed", t)
                }
            }
        }
        scope.launch(Dispatchers.Default.limitedParallelism(1)) {
            for (key in keyInjectQueue) {
                try {
                    multiPanelManager.injectKeyOnFocused(key)
                } catch (t: Throwable) {
                    Log.e(TAG, "key inject failed", t)
                }
            }
        }
        // Conflated hover on its own loop — never blocks taps.
        scope.launch(Dispatchers.Default.limitedParallelism(1)) {
            while (true) {
                delay(16)
                if (!hoverDirty) continue
                hoverDirty = false
                val hx = pendingHoverNx
                val hy = pendingHoverNy
                try {
                    multiPanelManager.hoverOnFocused(hx, hy)
                } catch (t: Throwable) {
                    Log.e(TAG, "hover inject failed", t)
                }
            }
        }
    }

    private fun beginMousePress() {
        if (mouseButtonDown) return
        mouseButtonDown = true
        mouseDragged = false
        hoverDirty = false
        paintCursor(mouseNx, mouseNy, pressed = true)
    }

    private fun beginMouseDragIfNeeded() {
        if (mouseDragged) return
        mouseDragged = true
        injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_DOWN)
    }

    private fun endMousePress() {
        if (!mouseButtonDown) return
        mouseButtonDown = false
        val dragged = mouseDragged
        mouseDragged = false
        if (dragged) {
            paintCursor(mouseNx, mouseNy, pressed = false)
            injectTrackpad(mouseNx, mouseNy, MotionEvent.ACTION_UP)
        } else {
            tapAtCursor()
        }
    }

    fun injectTrackpad(nx: Float, ny: Float, action: Int): Boolean {
        val pressed =
            action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
        paintCursor(nx, ny, pressed)
        trackpadInjectQueue.trySend(TrackpadInject(nx, ny, action))
        return true
    }

    private fun enqueueHover(nx: Float, ny: Float) {
        pendingHoverNx = nx
        pendingHoverNy = ny
        hoverDirty = true
    }

    /** Absolute cursor position — phone overlay + optional VD hover (no click). */
    fun moveCursorOverlay(nx: Float, ny: Float, pressed: Boolean = false) {
        val x = nx.coerceIn(0f, 1f)
        val y = ny.coerceIn(0f, 1f)
        paintCursor(x, y, pressed)
        if (!pressed) enqueueHover(x, y)
    }

    /**
     * Laptop-style relative move. [dxNorm]/[dyNorm] are fractions of the trackpad size
     * (finger delta / pad size). Does not click or scroll.
     */
    fun moveCursorRelative(dxNorm: Float, dyNorm: Float) {
        val nx = (mouseNx + dxNorm).coerceIn(0f, 1f)
        val ny = (mouseNy + dyNorm).coerceIn(0f, 1f)
        paintCursor(nx, ny, pressed = false)
        enqueueHover(nx, ny)
    }

    /** Click at the current cursor — does not move it. Debounced against double-fire. */
    fun tapAtCursor(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastTapMs < 120) {
            Log.i(TAG, "tap debounced")
            return true
        }
        lastTapMs = now
        val nx = mouseNx
        val ny = mouseNy
        paintCursor(nx, ny, pressed = true)
        // Drop stale hover so click isn't racing a late HOVER_MOVE.
        hoverDirty = false
        trackpadInjectQueue.trySend(TrackpadInject(nx, ny, ACTION_TAP))
        Log.i(TAG, "tapAtCursor uv=$nx,$ny")
        mainHandler.postDelayed({ paintCursor(nx, ny, pressed = false) }, 80)
        return true
    }

    /** @deprecated Prefer [tapAtCursor] so taps don't relocate the pointer. */
    fun tapOnDesktop(nx: Float, ny: Float): Boolean {
        mouseNx = nx.coerceIn(0f, 1f)
        mouseNy = ny.coerceIn(0f, 1f)
        return tapAtCursor()
    }

    /** Two-finger scroll at the current cursor. */
    fun scrollAtCursor(vScroll: Float, hScroll: Float): Boolean {
        trackpadInjectQueue.trySend(
            TrackpadInject(mouseNx, mouseNy, ACTION_SCROLL, vScroll, hScroll),
        )
        return true
    }

    private fun paintCursor(nx: Float, ny: Float, pressed: Boolean) {
        mouseNx = nx
        mouseNy = ny
        _cursorUv.value = nx to ny
        val desktopActive =
            _panelContentMode.value == PanelContentMode.AppSurface ||
                multiPanelManager.slots.value.isNotEmpty()
        // 3D Filament draws a panel-UV cursor; 2D uses the HDMI overlay View.
        activity.runOnUiThread {
            (presentation as? GlassesPresentation)?.setCursor(
                nx,
                ny,
                desktopActive,
                pressed,
            )
        }
    }

    fun setSpatialMode(enabled: Boolean) {
        if (_spatialMode.value == enabled) return
        val hadDesktop = multiPanelManager.slots.value.isNotEmpty()
        if (hadDesktop) {
            // Destroying the VD while Settings/etc. is on it crashes with
            // InvalidDisplayException — refuse mode flip until panels are closed.
            _desktopLaunchHint.value =
                "Close desktop apps before switching 3D/2D (avoids Settings crash)"
            Log.w(TAG, "setSpatialMode blocked — ${multiPanelManager.slots.value.size} panel(s) open")
            return
        }
        _spatialMode.value = enabled
        Log.i(TAG, "spatialMode=$enabled")
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        _panelContentMode.value = PanelContentMode.PlaceholderSolid
        restartPresentation()
    }

    fun clearResumeVideoHint() {
        _resumeVideoHint.value = false
    }

    fun panelGeometryMode(): PanelGeometryMode =
        if (_debugFlatPanel.value) PanelGeometryMode.FlatDebug else PanelGeometryMode.Curved

    fun setDebugFlatPanel(enabled: Boolean) {
        if (_debugFlatPanel.value == enabled) return
        _debugFlatPanel.value = enabled
        Log.i(TAG, "debugFlatPanel=$enabled")
        panelVideoPlayer.pause()
        panelVideoPlayer.detachSurfaceBlocking()
        _panelContentMode.value = PanelContentMode.PlaceholderSolid
        restartPresentation()
    }

    private fun restartPresentation() {
        activity.runOnUiThread {
            dismissPresentation()
            val conn = repository.connection.value
            if (canPresent() && conn.isReady && conn.displayAvailable) {
                showPresentation()
            }
        }
    }

    private fun refreshDisplay() {
        val available = DisplayDiscovery.hasSecondaryDisplay(activity)
        repository.setDisplayAvailable(available)
        syncPresentationToDisplay()
    }

    /** Re-bind Presentation when HDMI display id changes (e.g. 21 → 22) while USB stays up. */
    private fun syncPresentationToDisplay() {
        if (!canPresent()) return
        val conn = repository.connection.value
        if (!conn.isReady || !conn.displayAvailable) return
        val targetId = DisplayDiscovery.findPresentationDisplay(activity)?.displayId
        if (targetId != null && targetId != presentationDisplayId) {
            Log.i(TAG, "secondary display id $presentationDisplayId -> $targetId; re-showing presentation")
            panelVideoPlayer.pause()
            panelVideoPlayer.detachSurfaceBlocking()
        }
        activity.runOnUiThread { showPresentation() }
    }

    private fun canPresent(): Boolean =
        activityResumed && !activity.isFinishing && !activity.isDestroyed

    private fun showPresentation() {
        if (!canPresent()) return
        val display: Display = DisplayDiscovery.findPresentationDisplay(activity) ?: return
        if (presentation?.isShowing == true && presentationDisplayId == display.displayId) return
        Log.i(
            TAG,
            "showPresentation mode=${if (_spatialMode.value) "3D" else "2D"} " +
                "display=${display.displayId} ${display.name}",
        )
        dismissPresentation(releaseSlots = false)
        presentationDisplayId = display.displayId
        val onModeChanged: (PanelContentMode) -> Unit = { mode -> _panelContentMode.value = mode }
        val pres: Presentation =
            if (_spatialMode.value) {
                SpatialPresentation(
                    activity,
                    display,
                    poseProvider = { repository.pose.value },
                    viewReference = { _viewReference.value },
                    panelVideoPlayer = panelVideoPlayer,
                    panelGeometryMode = panelGeometryMode(),
                    onPanelModeChanged = onModeChanged,
                )
            } else {
                VideoPresentation2D(activity, display, panelVideoPlayer, onModeChanged)
            }
        presentation = pres
        try {
            pres.show()
            (pres as? GlassesPresentation)?.setInputHandlers(
                pointer = { ev -> onExternalMouseEvent(ev) },
                key = { ev -> onExternalKeyEvent(ev) },
            )
            Log.i(TAG, "Presentation.show ok 3D=${_spatialMode.value}")
            syncPointerCapture()
            if (videoActiveBeforePause) {
                (pres as GlassesPresentation).activatePanelVideo()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Presentation.show failed on display ${display.displayId}", t)
            Log.e("SpatialDex", "Presentation.show failed: ${t.message}")
            presentation = null
            presentationDisplayId = Display.INVALID_DISPLAY
        }
    }

    private fun dismissPresentation(releaseSlots: Boolean = true) {
        val pres = presentation
        presentation = null
        presentationDisplayId = Display.INVALID_DISPLAY
        if (pres != null) {
            try {
                (pres as? GlassesPresentation)?.pauseRendering()
                pres.dismiss()
            } catch (t: Throwable) {
                Log.e(TAG, "Presentation.dismiss failed", t)
            }
        }
        if (releaseSlots) {
            multiPanelManager.releaseAll()
        }
        syncPointerCapture()
    }

    override fun onDisplayAdded(displayId: Int) {
        Log.i(TAG, "display added id=$displayId")
        refreshDisplay()
    }

    override fun onDisplayRemoved(displayId: Int) {
        Log.i(TAG, "display removed id=$displayId (presentation was $presentationDisplayId)")
        if (displayId != presentationDisplayId) {
            refreshDisplay()
            return
        }
        // BT mouse / DeX can briefly flap HDMI — debounce before killing the session.
        displayRemoveDebounce?.let { mainHandler.removeCallbacks(it) }
        val removedId = displayId
        val pending =
            Runnable {
                displayRemoveDebounce = null
                val target = DisplayDiscovery.findPresentationDisplay(activity)
                if (target == null) {
                    Log.w(TAG, "presentation display $removedId gone — dismissing")
                    panelVideoPlayer.pause()
                    panelVideoPlayer.detachSurfaceBlocking()
                    multiPanelManager.releaseAll()
                    dismissPresentation(releaseSlots = false)
                } else if (presentationDisplayId == removedId && target.displayId != removedId) {
                    Log.i(TAG, "presentation display remapped $removedId -> ${target.displayId}")
                }
                refreshDisplay()
            }
        displayRemoveDebounce = pending
        // USB / BT / DeX prompt can flap HDMI for multiple seconds; killing the VD
        // remounts Settings on the phone (phone chrome + lost VR cursor).
        mainHandler.postDelayed(pending, 3_500)
    }

    override fun onDisplayChanged(displayId: Int) {
        Log.i(TAG, "display changed id=$displayId")
        // Re-bind if HDMI came back under a new id; don't tear down on every change.
        refreshDisplay()
    }

    companion object {
        private const val TAG = "SpatialSession"
        private const val ACTION_TAP = 0x10001
        private const val ACTION_SCROLL = 0x10002
        const val PRIMARY_SLOT = "panel-a"
        const val SECONDARY_SLOT = "panel-b"
    }
}