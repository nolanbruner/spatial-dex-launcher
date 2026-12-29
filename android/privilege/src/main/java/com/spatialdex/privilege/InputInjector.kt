package com.spatialdex.privilege

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

/**
 * Injects pointer events into a VirtualDisplay (M4).
 *
 * Samsung/AOSP `input` uses **`-d DISPLAY_ID`** (not `--display`).
 * Display id must be set on [InputEvent] (scrcpy pattern) — [MotionEvent.setDisplayId]
 * is not a public method on all OEM builds.
 */
class InputInjector(
    private val gateway: PrivilegeGateway,
) {
    private val _last =
        MutableStateFlow(
            InjectedPointer(0.5f, 0.5f, MotionEvent.ACTION_CANCEL, -1, InjectPath.Idle, false, ""),
        )
    val lastPointer: StateFlow<InjectedPointer> = _last.asStateFlow()

    private var downTime = 0L
    private var inputManager: Any? = null
    private var injectMethod: java.lang.reflect.Method? = null
    private val scrollHandler = Handler(Looper.getMainLooper())
    private val scrollLock = Any()
    private val endScrollRunnable = Runnable { endScrollGesture() }

    fun inject(
        displayId: Int,
        normalizedX: Float,
        normalizedY: Float,
        action: Int,
        widthPx: Int = AppSurfaceSession.DEFAULT_WIDTH,
        heightPx: Int = AppSurfaceSession.DEFAULT_HEIGHT,
    ): Boolean {
        val nx = normalizedX.coerceIn(0f, 1f)
        val ny = normalizedY.coerceIn(0f, 1f)
        val x = nx * widthPx
        val y = ny * heightPx
        val now = SystemClock.uptimeMillis()

        if (action == MotionEvent.ACTION_DOWN) {
            endScrollGesture()
        }
        when (action) {
            MotionEvent.ACTION_DOWN -> downTime = now
            MotionEvent.ACTION_MOVE -> if (downTime == 0L) downTime = now
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { /* keep downTime until after inject */ }
        }
        val eventDown = if (downTime == 0L) now else downTime

        if (displayId < 0) {
            publish(nx, ny, action, displayId, InjectPath.NoTarget, false, "no focused VirtualDisplay")
            return false
        }
        if (!gateway.isElevated()) {
            publish(nx, ny, action, displayId, InjectPath.LoggedOnly, false, "grant Shizuku")
            return false
        }

        // Prefer shell `-d` on Samsung — binder without displayId hits the phone screen.
        val shellOk = injectViaShell(displayId, x.toInt(), y.toInt(), action)
        if (shellOk) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                downTime = 0L
            }
            publish(nx, ny, action, displayId, InjectPath.Shell, true, "input -d")
            return true
        }

        val binderOk = injectViaBinder(displayId, eventDown, now, x, y, action)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            downTime = 0L
        }
        publish(
            nx,
            ny,
            action,
            displayId,
            if (binderOk) InjectPath.Binder else InjectPath.Shell,
            binderOk,
            if (binderOk) "binder" else "shell+binder failed",
        )
        return binderOk
    }

    /**
     * Mouse hover on the VirtualDisplay — Android draws the system pointer inside the
     * VD buffer, so in 3D the cursor head-tracks with the panel (unlike a screen overlay).
     */
    fun hoverMove(
        displayId: Int,
        normalizedX: Float,
        normalizedY: Float,
        widthPx: Int = AppSurfaceSession.DEFAULT_WIDTH,
        heightPx: Int = AppSurfaceSession.DEFAULT_HEIGHT,
    ): Boolean {
        val nx = normalizedX.coerceIn(0f, 1f)
        val ny = normalizedY.coerceIn(0f, 1f)
        val x = nx * widthPx
        val y = ny * heightPx
        if (displayId < 0) {
            publish(nx, ny, MotionEvent.ACTION_HOVER_MOVE, displayId, InjectPath.NoTarget, false, "no display")
            return false
        }
        if (!gateway.isElevated()) {
            publish(nx, ny, MotionEvent.ACTION_HOVER_MOVE, displayId, InjectPath.LoggedOnly, false, "grant Shizuku")
            return false
        }
        val ok = injectMouseHover(displayId, x, y)
        if (ok) {
            if (!loggedHoverOk) {
                loggedHoverOk = true
                Log.i(TAG, "hover ok display=$displayId ($x,$y) ${widthPx}x$heightPx")
            }
        } else {
            Log.w(TAG, "hover failed display=$displayId ($x,$y)")
        }
        publish(
            nx,
            ny,
            MotionEvent.ACTION_HOVER_MOVE,
            displayId,
            if (ok) InjectPath.Binder else InjectPath.Shell,
            ok,
            if (ok) "hover" else "hover failed",
        )
        return ok
    }

    @Volatile private var loggedHoverOk = false

    /**
     * Move the OS mouse pointer on [displayId] without clicking. Used to keep the
     * phone pointer off the display edges so Bluetooth motion is not clamped to
     * the handset size.
     */
    fun warpMouse(
        displayId: Int,
        x: Float,
        y: Float,
    ): Boolean {
        if (displayId < 0) return false
        if (!gateway.isElevated()) return false
        if (injectMouseHover(displayId, x, y)) return true
        val xi = x.toInt().coerceAtLeast(0)
        val yi = y.toInt().coerceAtLeast(0)
        val mouseSource =
            gateway.execShell(
                arrayOf(
                    "input",
                    "mouse",
                    "-d",
                    displayId.toString(),
                    "motionevent",
                    "MOVE",
                    xi.toString(),
                    yi.toString(),
                ),
            )
        if (mouseSource.isSuccess) return true
        val fallback =
            gateway.execShell(
                arrayOf(
                    "input",
                    "-d",
                    displayId.toString(),
                    "motionevent",
                    "MOVE",
                    xi.toString(),
                    yi.toString(),
                ),
            )
        return fallback.isSuccess
    }

    /** Explicit click — shell `input -d <id> tap x y` (correct Samsung syntax). */
    fun tap(
        displayId: Int,
        normalizedX: Float,
        normalizedY: Float,
        widthPx: Int = AppSurfaceSession.DEFAULT_WIDTH,
        heightPx: Int = AppSurfaceSession.DEFAULT_HEIGHT,
    ): Boolean {
        val nx = normalizedX.coerceIn(0f, 1f)
        val ny = normalizedY.coerceIn(0f, 1f)
        if (displayId < 0) {
            publish(nx, ny, MotionEvent.ACTION_UP, displayId, InjectPath.NoTarget, false, "no display")
            return false
        }
        if (!gateway.isElevated()) {
            publish(nx, ny, MotionEvent.ACTION_UP, displayId, InjectPath.LoggedOnly, false, "grant Shizuku")
            return false
        }
        // Tap at exact cursor UV (do not inset — inset made click miss the visible cursor).
        val x = (nx * widthPx).toInt().coerceIn(0, (widthPx - 1).coerceAtLeast(0))
        val y = (ny * heightPx).toInt().coerceIn(0, (heightPx - 1).coerceAtLeast(0))
        downTime = 0L
        endScrollGesture()
        val ok = shellTap(displayId, x, y)
        if (!ok) {
            // Fallback: DOWN/UP via shell motionevent
            injectViaShell(displayId, x, y, MotionEvent.ACTION_DOWN)
            injectViaShell(displayId, x, y, MotionEvent.ACTION_UP)
        }
        publish(
            nx,
            ny,
            MotionEvent.ACTION_UP,
            displayId,
            InjectPath.Shell,
            ok,
            if (ok) "tap -d $displayId ($x,$y)" else "tap failed d=$displayId ($x,$y)",
        )
        Log.i(TAG, "tap display=$displayId nx=$nx ny=$ny -> ($x,$y) ok=$ok ${widthPx}x$heightPx")
        return ok
    }

    private var scrollAccV = 0f
    private var scrollAccH = 0f
    private var scrollGesture = false
    private var scrollDisplayId = -1
    private var scrollDownTime = 0L
    private var scrollFingerX = 0f
    private var scrollFingerY = 0f
    private var scrollWidth = AppSurfaceSession.DEFAULT_WIDTH
    private var scrollHeight = AppSurfaceSession.DEFAULT_HEIGHT

    /**
     * Two-finger / wheel scroll at the cursor.
     *
     * Shizuku `input swipe` is ~200ms per call and was emitting 1px moves after the
     * last sensitivity pass. Drive a continuous touch drag over the binder instead.
     */
    fun scroll(
        displayId: Int,
        normalizedX: Float,
        normalizedY: Float,
        vScroll: Float,
        hScroll: Float,
        widthPx: Int = AppSurfaceSession.DEFAULT_WIDTH,
        heightPx: Int = AppSurfaceSession.DEFAULT_HEIGHT,
    ): Boolean {
        val nx = normalizedX.coerceIn(0f, 1f)
        val ny = normalizedY.coerceIn(0f, 1f)
        if (displayId < 0) {
            publish(nx, ny, MotionEvent.ACTION_MOVE, displayId, InjectPath.NoTarget, false, "no display")
            return false
        }
        if (!gateway.isElevated()) {
            publish(nx, ny, MotionEvent.ACTION_MOVE, displayId, InjectPath.LoggedOnly, false, "grant Shizuku")
            return false
        }
        synchronized(scrollLock) {
            scrollAccV += vScroll
            scrollAccH += hScroll
            val wheel = kotlin.math.abs(vScroll) >= 0.75f || kotlin.math.abs(hScroll) >= 0.75f
            val pxPerUnit = if (wheel) 84f else 52f
            var dyPx = scrollAccV * pxPerUnit
            var dxPx = scrollAccH * pxPerUnit
            if (kotlin.math.abs(dyPx) < 8f && kotlin.math.abs(dxPx) < 8f) {
                scheduleScrollEnd()
                return true
            }
            scrollAccV = 0f
            scrollAccH = 0f
            dyPx = dyPx.coerceIn(-160f, 160f)
            dxPx = dxPx.coerceIn(-160f, 160f)

            val margin = 28
            val cx =
                (nx * widthPx).coerceIn(margin.toFloat(), (widthPx - 1 - margin).toFloat())
            val cy =
                (ny * heightPx).coerceIn(margin.toFloat(), (heightPx - 1 - margin).toFloat())
            val now = SystemClock.uptimeMillis()
            if (!scrollGesture || scrollDisplayId != displayId) {
                endScrollGestureLocked()
                scrollDownTime = now
                scrollFingerX = cx
                scrollFingerY = cy
                scrollDisplayId = displayId
                scrollWidth = widthPx
                scrollHeight = heightPx
                if (!injectTouch(displayId, scrollDownTime, now, scrollFingerX, scrollFingerY, MotionEvent.ACTION_DOWN)) {
                    return shellSwipeFallback(displayId, cx, cy, dxPx, dyPx, widthPx, heightPx, nx, ny)
                }
                scrollGesture = true
            }
            scrollFingerX =
                (scrollFingerX - dxPx).coerceIn(margin.toFloat(), (widthPx - 1 - margin).toFloat())
            scrollFingerY =
                (scrollFingerY - dyPx).coerceIn(margin.toFloat(), (heightPx - 1 - margin).toFloat())
            val moved =
                injectTouch(
                    displayId,
                    scrollDownTime,
                    now,
                    scrollFingerX,
                    scrollFingerY,
                    MotionEvent.ACTION_MOVE,
                )
            if (!moved) {
                endScrollGestureLocked()
                return shellSwipeFallback(displayId, cx, cy, dxPx, dyPx, widthPx, heightPx, nx, ny)
            }
            publish(nx, ny, MotionEvent.ACTION_MOVE, displayId, InjectPath.Binder, true, "drag-scroll")
            Log.i(TAG, "drag-scroll d=$displayId finger=(${scrollFingerX.toInt()},${scrollFingerY.toInt()}) d=(${dxPx.toInt()},${dyPx.toInt()})")
            scheduleScrollEnd()
            return true
        }
    }

    fun endScrollGesture() {
        synchronized(scrollLock) {
            endScrollGestureLocked()
        }
    }

    private fun scheduleScrollEnd() {
        scrollHandler.removeCallbacks(endScrollRunnable)
        scrollHandler.postDelayed(endScrollRunnable, 90)
    }

    private fun endScrollGestureLocked() {
        scrollHandler.removeCallbacks(endScrollRunnable)
        if (!scrollGesture) return
        val now = SystemClock.uptimeMillis()
        injectTouch(
            scrollDisplayId,
            scrollDownTime,
            now,
            scrollFingerX,
            scrollFingerY,
            MotionEvent.ACTION_UP,
        )
        scrollGesture = false
        scrollDisplayId = -1
        scrollAccV = 0f
        scrollAccH = 0f
    }

    private fun injectTouch(
        displayId: Int,
        downTime: Long,
        eventTime: Long,
        x: Float,
        y: Float,
        action: Int,
    ): Boolean {
        if (injectViaBinder(displayId, downTime, eventTime, x, y, action)) return true
        return injectViaShell(displayId, x.toInt(), y.toInt(), action)
    }

    private fun shellSwipeFallback(
        displayId: Int,
        cx: Float,
        cy: Float,
        dxPx: Float,
        dyPx: Float,
        widthPx: Int,
        heightPx: Int,
        nx: Float,
        ny: Float,
    ): Boolean {
        val margin = 28
        val x2 = (cx - dxPx).toInt().coerceIn(margin, widthPx - 1 - margin)
        val y2 = (cy - dyPx).toInt().coerceIn(margin, heightPx - 1 - margin)
        val swipe =
            gateway.execShell(
                arrayOf(
                    "input",
                    "-d",
                    displayId.toString(),
                    "swipe",
                    cx.toInt().toString(),
                    cy.toInt().toString(),
                    x2.toString(),
                    y2.toString(),
                    "60",
                ),
            )
        val ok = swipe.isSuccess
        publish(
            nx,
            ny,
            MotionEvent.ACTION_MOVE,
            displayId,
            InjectPath.Shell,
            ok,
            if (ok) "swipe-scroll" else "scroll failed",
        )
        if (ok) {
            Log.i(TAG, "swipe-scroll fallback -d $displayId (${cx.toInt()},${cy.toInt()})->($x2,$y2)")
        }
        return ok
    }

    /**
     * Forward a hardware key to the VirtualDisplay. Copies [source] — the framework
     * recycles the original after dispatch.
     */
    fun injectKey(displayId: Int, source: KeyEvent): Boolean {
        if (displayId < 0 || !gateway.isElevated()) return false
        val copy =
            KeyEvent(
                source.downTime,
                source.eventTime,
                source.action,
                source.keyCode,
                source.repeatCount,
                source.metaState,
                source.deviceId,
                source.scanCode,
                source.flags,
                source.source,
            )
        if (injectKeyBinder(displayId, copy)) {
            Log.i(TAG, "key binder d=$displayId code=${copy.keyCode} action=${copy.action}")
            return true
        }
        // Shell keyevent is DOWN+UP — only fire on UP to avoid double characters.
        if (source.action != KeyEvent.ACTION_UP) return true
        val result =
            gateway.execShell(
                arrayOf("input", "-d", displayId.toString(), "keyevent", source.keyCode.toString()),
            )
        val ok = result.isSuccess
        if (ok) {
            Log.i(TAG, "key shell -d $displayId code=${source.keyCode}")
        } else {
            Log.w(TAG, "key inject failed d=$displayId code=${source.keyCode}: ${result.exceptionOrNull()?.message}")
        }
        return ok
    }

    private fun injectKeyBinder(displayId: Int, event: KeyEvent): Boolean {
        if (!ensureInputManager()) return false
        val manager = inputManager ?: return false
        val method = injectMethod ?: return false
        return try {
            if (!applyDisplayId(event, displayId)) {
                Log.w(TAG, "key event missing displayId=$displayId")
            }
            val result = method.invoke(manager, event, 0)
            result !is Boolean || result
        } catch (t: Throwable) {
            Log.w(TAG, "binder key inject failed", t)
            false
        }
    }

    /** Clamp normalized UV into a safe inset so edge gestures don't fire Back. */
    private fun insetPoint(
        nx: Float,
        ny: Float,
        widthPx: Int,
        heightPx: Int,
    ): Pair<Int, Int> {
        val marginX = (widthPx * 0.12f).toInt().coerceAtLeast(48)
        val marginY = (heightPx * 0.12f).toInt().coerceAtLeast(48)
        val x = (nx * widthPx).toInt().coerceIn(marginX, (widthPx - 1 - marginX).coerceAtLeast(marginX))
        val y = (ny * heightPx).toInt().coerceIn(marginY, (heightPx - 1 - marginY).coerceAtLeast(marginY))
        return x to y
    }

    private fun injectScrollBinder(
        displayId: Int,
        x: Float,
        y: Float,
        vScroll: Float,
        hScroll: Float,
    ): Boolean {
        if (!ensureInputManager()) return false
        val manager = inputManager ?: return false
        val method = injectMethod ?: return false
        var event: MotionEvent? = null
        return try {
            val now = SystemClock.uptimeMillis()
            event =
                obtainPointerEvent(
                    downTime = now,
                    eventTime = now,
                    action = MotionEvent.ACTION_SCROLL,
                    x = x,
                    y = y,
                    displayId = displayId,
                    toolType = MotionEvent.TOOL_TYPE_MOUSE,
                    source = InputDevice.SOURCE_MOUSE,
                    buttonState = 0,
                    pressure = 0f,
                    vScroll = vScroll,
                    hScroll = hScroll,
                ) ?: return false
            val result = method.invoke(manager, event, 0)
            result !is Boolean || result
        } catch (t: Throwable) {
            Log.w(TAG, "binder scroll failed", t)
            false
        } finally {
            event?.recycle()
        }
    }

    private fun shellTap(displayId: Int, x: Int, y: Int): Boolean {
        // Samsung/AOSP: `input [-d DISPLAY_ID] tap x y` — NOT `--display`.
        val attempts =
            listOf(
                arrayOf("input", "-d", displayId.toString(), "tap", x.toString(), y.toString()),
                arrayOf("input", "touchscreen", "-d", displayId.toString(), "tap", x.toString(), y.toString()),
            )
        for (cmd in attempts) {
            val result = gateway.execShell(cmd)
            if (result.isSuccess) {
                Log.i(TAG, "shell tap ok: ${cmd.joinToString(" ")}")
                return true
            }
            Log.w(TAG, "shell tap fail (${cmd.joinToString(" ")}): ${result.exceptionOrNull()?.message}")
        }
        return false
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
        val result =
            gateway.execShell(
                arrayOf(
                    "input",
                    "-d",
                    displayId.toString(),
                    "motionevent",
                    motion,
                    x.toString(),
                    y.toString(),
                ),
            )
        return result.isSuccess.also {
            if (it) {
                Log.i(TAG, "shell -d $displayId $motion ($x,$y)")
            } else {
                Log.w(TAG, "shell -d $displayId $motion failed: ${result.exceptionOrNull()?.message}")
            }
        }
    }

    private fun publish(
        nx: Float,
        ny: Float,
        action: Int,
        displayId: Int,
        path: InjectPath,
        delivered: Boolean,
        detail: String,
    ) {
        _last.value = InjectedPointer(nx, ny, action, displayId, path, delivered, detail)
    }

    private fun ensureInputManager(): Boolean {
        if (inputManager != null && injectMethod != null) return true
        return try {
            val raw = SystemServiceHelper.getSystemService("input")
            val binder = ShizukuBinderWrapper(raw)
            val stubClass = Class.forName("android.hardware.input.IInputManager\$Stub")
            val asInterface = stubClass.getMethod("asInterface", IBinder::class.java)
            val manager = asInterface.invoke(null, binder)
            val method =
                manager.javaClass.methods.first { m ->
                    m.name == "injectInputEvent" &&
                        m.parameterTypes.size >= 2 &&
                        InputEvent::class.java.isAssignableFrom(m.parameterTypes[0])
                }
            inputManager = manager
            injectMethod = method
            Log.i(TAG, "IInputManager ready via Shizuku")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "IInputManager setup failed — will use shell", t)
            inputManager = null
            injectMethod = null
            false
        }
    }

    private fun injectMouseHover(
        displayId: Int,
        x: Float,
        y: Float,
    ): Boolean {
        if (!ensureInputManager()) return false
        val manager = inputManager ?: return false
        val method = injectMethod ?: return false
        var event: MotionEvent? = null
        return try {
            val now = SystemClock.uptimeMillis()
            event =
                obtainPointerEvent(
                    downTime = now,
                    eventTime = now,
                    action = MotionEvent.ACTION_HOVER_MOVE,
                    x = x,
                    y = y,
                    displayId = displayId,
                    toolType = MotionEvent.TOOL_TYPE_MOUSE,
                    source = InputDevice.SOURCE_MOUSE,
                    buttonState = 0,
                    pressure = 0f,
                ) ?: return false
            val result = method.invoke(manager, event, 0)
            result !is Boolean || result
        } catch (t: Throwable) {
            Log.w(TAG, "hover inject failed", t)
            false
        } finally {
            event?.recycle()
        }
    }

    private fun injectViaBinder(
        displayId: Int,
        downTime: Long,
        eventTime: Long,
        x: Float,
        y: Float,
        action: Int,
    ): Boolean {
        if (!ensureInputManager()) return false
        val manager = inputManager ?: return false
        val method = injectMethod ?: return false
        var event: MotionEvent? = null
        return try {
            event =
                obtainPointerEvent(
                    downTime = downTime,
                    eventTime = eventTime,
                    action = action,
                    x = x,
                    y = y,
                    displayId = displayId,
                    toolType = MotionEvent.TOOL_TYPE_FINGER,
                    source = InputDevice.SOURCE_TOUCHSCREEN,
                    buttonState = 0,
                    pressure =
                        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                            0f
                        } else {
                            1f
                        },
                )
            if (event == null) {
                Log.e(TAG, "refusing binder inject without displayId — would hit phone screen")
                return false
            }
            val result = method.invoke(manager, event, 0)
            result !is Boolean || result
        } catch (t: Throwable) {
            Log.w(TAG, "binder inject failed", t)
            inputManager = null
            injectMethod = null
            false
        } finally {
            event?.recycle()
        }
    }

    /**
     * Build a MotionEvent already tagged with [displayId].
     * Android 16 / SDK 36 dropped [InputEvent.mDisplayId]; bake id via the API-29
     * [MotionEvent.obtain] overload (scrcpy-compatible), then verify/set as fallback.
     */
    private fun obtainPointerEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        displayId: Int,
        toolType: Int,
        source: Int,
        buttonState: Int,
        pressure: Float,
        vScroll: Float = 0f,
        hScroll: Float = 0f,
    ): MotionEvent? {
        val props =
            MotionEvent.PointerProperties().apply {
                id = 0
                this.toolType = toolType
            }
        val coords =
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                this.pressure = pressure
                size = if (toolType == MotionEvent.TOOL_TYPE_MOUSE) 0f else 0.2f
                if (vScroll != 0f) setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
                if (hScroll != 0f) setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
            }
        // API 34+/35 stubs: obtain(..., source, displayId, flags, idBits)
        val withDisplay: MotionEvent? =
            try {
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    action,
                    1,
                    arrayOf(props),
                    arrayOf(coords),
                    0,
                    buttonState,
                    1f,
                    1f,
                    0,
                    0,
                    source,
                    displayId,
                    0,
                    0,
                )
            } catch (t: Throwable) {
                Log.w(TAG, "MotionEvent.obtain(displayId) unavailable", t)
                null
            }
        if (withDisplay != null) {
            // SDK 35+ stubs removed InputEvent.get/setDisplayId from the public surface;
            // the obtain(..., displayId, flags, idBits) path is the supported bake-in.
            applyDisplayId(withDisplay, displayId) // best-effort; ignore result
            return withDisplay
        }
        val legacy =
            MotionEvent.obtain(
                downTime,
                eventTime,
                action,
                1,
                arrayOf(props),
                arrayOf(coords),
                0,
                buttonState,
                1f,
                1f,
                0,
                0,
                source,
                0,
            )
        if (!applyDisplayId(legacy, displayId)) {
            legacy.recycle()
            return null
        }
        return legacy
    }

    enum class InjectPath {
        Idle,
        Binder,
        Shell,
        LoggedOnly,
        NoTarget,
    }

    data class InjectedPointer(
        val nx: Float,
        val ny: Float,
        val action: Int,
        val displayId: Int,
        val path: InjectPath,
        val delivered: Boolean,
        val detail: String,
    )

    companion object {
        private const val TAG = "InputInjector"

        @Volatile private var loggedDisplayIdFailure = false

        private fun readDisplayId(event: InputEvent): Int =
            try {
                InputEvent::class.java
                    .getMethod("getDisplayId")
                    .invoke(event) as Int
            } catch (_: Throwable) {
                -1
            }

        /**
         * Tag an [InputEvent] with a target display. Prefer verifying getDisplayId
         * after [MotionEvent.obtain] baked the id. Android 16 removed `mDisplayId`.
         */
        private fun applyDisplayId(event: InputEvent, displayId: Int): Boolean {
            if (readDisplayId(event) == displayId) return true
            val attempts: List<() -> Unit> =
                listOf(
                    {
                        InputEvent::class.java
                            .getMethod("setDisplayId", Int::class.javaPrimitiveType)
                            .invoke(event, displayId)
                        Unit
                    },
                    {
                        val m =
                            InputEvent::class.java.getDeclaredMethod(
                                "setDisplayId",
                                Int::class.javaPrimitiveType,
                            )
                        m.isAccessible = true
                        m.invoke(event, displayId)
                        Unit
                    },
                )
            for (attempt in attempts) {
                try {
                    attempt()
                    if (readDisplayId(event) == displayId) return true
                } catch (_: Throwable) {
                }
            }
            if (!loggedDisplayIdFailure) {
                loggedDisplayIdFailure = true
                Log.e(
                    TAG,
                    "cannot set displayId=$displayId (event=${readDisplayId(event)}); " +
                        "prefer MotionEvent.obtain(..., displayId, flags, idBits)",
                )
            }
            return readDisplayId(event) == displayId
        }
    }
}
