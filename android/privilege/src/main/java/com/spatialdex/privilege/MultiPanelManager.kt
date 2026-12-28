package com.spatialdex.privilege

import android.content.Context
import android.util.Log
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Budgeted multi-window slots for the VR desktop. Focus steals input target.
 */
class MultiPanelManager(
    private val context: Context,
    private val gateway: PrivilegeGateway,
    private val injector: InputInjector,
    private val maxPanels: Int = AppSurfaceSession.MAX_CONCURRENT,
) {
    private val sessions = LinkedHashMap<String, AppSurfaceSession>()

    private val _slots = MutableStateFlow<List<PanelSlot>>(emptyList())
    val slots: StateFlow<List<PanelSlot>> = _slots.asStateFlow()

    private val _focusedId = MutableStateFlow<String?>(null)
    val focusedId: StateFlow<String?> = _focusedId.asStateFlow()

    fun canOpenMore(): Boolean = sessions.size < maxPanels

    fun openSlot(
        slotId: String,
        surface: Surface,
        width: Int = AppSurfaceSession.DEFAULT_WIDTH,
        height: Int = AppSurfaceSession.DEFAULT_HEIGHT,
        densityDpi: Int = AppSurfaceSession.DEFAULT_DPI,
    ): AppSurfaceSession? {
        sessions[slotId]?.let { existing ->
            return try {
                existing.attachSurface(surface)
                if (_focusedId.value == null) _focusedId.value = slotId
                publish()
                Log.i(
                    TAG,
                    "openSlot reuse $slotId displayId=${existing.state.value.displayId}",
                )
                existing
            } catch (t: Throwable) {
                Log.w(TAG, "openSlot reuse failed slot=$slotId — recreating", t)
                closeSlot(slotId)
                null
            } ?: openSlot(slotId, surface, width, height, densityDpi)
        }
        if (sessions.size >= maxPanels) {
            Log.w(TAG, "openSlot refused: already ${sessions.size}/$maxPanels")
            return null
        }
        val w = width.coerceAtLeast(320)
        val h = height.coerceAtLeast(240)
        val session = AppSurfaceSession(context, gateway, w, h, densityDpi)
        return try {
            session.attachSurface(surface)
            sessions[slotId] = session
            if (_focusedId.value == null) _focusedId.value = slotId
            publish()
            Log.i(TAG, "openSlot $slotId displayId=${session.state.value.displayId} ${w}x$h@$densityDpi")
            session
        } catch (t: Throwable) {
            Log.e(TAG, "openSlot failed slot=$slotId", t)
            lastOpenError = t.message ?: t.javaClass.simpleName
            null
        }
    }

    @Volatile
    var lastOpenError: String? = null
        private set

    fun closeSlot(slotId: String) {
        sessions.remove(slotId)?.detachSurface()
        if (_focusedId.value == slotId) {
            _focusedId.value = sessions.keys.firstOrNull()
        }
        publish()
    }

    /** Drop the producer surface but keep the VirtualDisplay for remount. */
    fun unbindSlot(slotId: String) {
        sessions[slotId]?.unbindSurface()
        publish()
    }

    fun focus(slotId: String) {
        if (sessions.containsKey(slotId)) {
            _focusedId.value = slotId
            publish()
        }
    }

    fun launchOnFocused(app: LaunchableApp): Boolean {
        val id = _focusedId.value ?: return false
        return sessions[id]?.launch(app) == true
    }

    fun launchOn(slotId: String, app: LaunchableApp): Boolean {
        val ok = sessions[slotId]?.launch(app) == true
        publish()
        return ok
    }

    fun injectOnFocused(nx: Float, ny: Float, action: Int): Boolean {
        val id = _focusedId.value ?: return false
        val session = sessions[id] ?: return false
        val st = session.state.value
        val displayId = st.displayId
        return injector.inject(displayId, nx, ny, action, st.widthPx, st.heightPx)
    }

    /** System mouse pointer inside the VD (panel-locked in 3D). */
    fun hoverOnFocused(nx: Float, ny: Float): Boolean {
        val id = _focusedId.value ?: return false
        val session = sessions[id] ?: return false
        val st = session.state.value
        return injector.hoverMove(st.displayId, nx, ny, st.widthPx, st.heightPx)
    }

    /** Focused VirtualDisplay pixel size for relative mouse scaling. */
    fun focusedSizePx(): Pair<Int, Int> {
        val id = _focusedId.value ?: return AppSurfaceSession.DEFAULT_WIDTH to AppSurfaceSession.DEFAULT_HEIGHT
        val st = sessions[id]?.state?.value
        return (st?.widthPx ?: AppSurfaceSession.DEFAULT_WIDTH) to
            (st?.heightPx ?: AppSurfaceSession.DEFAULT_HEIGHT)
    }

    /** Reliable click (shell tap) on the focused VirtualDisplay. */
    fun tapOnFocused(nx: Float, ny: Float): Boolean {
        val id = _focusedId.value ?: return false
        val session = sessions[id] ?: return false
        val st = session.state.value
        return injector.tap(st.displayId, nx, ny, st.widthPx, st.heightPx)
    }

    fun scrollOnFocused(nx: Float, ny: Float, vScroll: Float, hScroll: Float): Boolean {
        val id = _focusedId.value ?: return false
        val session = sessions[id] ?: return false
        val st = session.state.value
        return injector.scroll(st.displayId, nx, ny, vScroll, hScroll, st.widthPx, st.heightPx)
    }

    fun focusedDisplayId(): Int {
        val id = _focusedId.value ?: return -1
        return sessions[id]?.state?.value?.displayId ?: -1
    }

    fun injectKeyOnFocused(event: android.view.KeyEvent): Boolean {
        val displayId = focusedDisplayId()
        if (displayId < 0) return false
        return injector.injectKey(displayId, event)
    }

    fun releaseAll() {
        sessions.keys.toList().forEach { closeSlot(it) }
    }

    private fun publish() {
        _slots.value =
            sessions.map { (id, session) ->
                val st = session.state.value
                PanelSlot(
                    id = id,
                    displayId = st.displayId,
                    packageName = st.packageName,
                    label = st.label,
                    focused = id == _focusedId.value,
                    errorMessage = st.errorMessage,
                )
            }
    }

    companion object {
        private const val TAG = "MultiPanelManager"
    }
}

data class PanelSlot(
    val id: String,
    val displayId: Int,
    val packageName: String,
    val label: String,
    val focused: Boolean,
    val errorMessage: String? = null,
)
