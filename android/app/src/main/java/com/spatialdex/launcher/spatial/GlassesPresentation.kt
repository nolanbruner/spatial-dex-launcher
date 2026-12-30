package com.spatialdex.launcher.spatial

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface

/** Content shown on the glasses HDMI display: plain 2D video or the 3DoF Filament scene. */
interface GlassesPresentation {
    fun pauseRendering()

    /**
     * Mouse / keyboard may land on the HDMI Presentation instead of the phone Activity.
     * Return true to consume.
     */
    fun setInputHandlers(
        pointer: ((MotionEvent) -> Boolean)? = null,
        key: ((KeyEvent) -> Boolean)? = null,
    ) = Unit

    fun activatePanelVideo()

    fun activateAppSurface(
        onAttach: (Surface) -> Unit,
        onDetach: () -> Unit,
    ) = Unit

    /** Drawn above panel content on the glasses Presentation (not inside the VirtualDisplay). */
    fun setCursor(
        normalizedX: Float,
        normalizedY: Float,
        show: Boolean,
        pressed: Boolean = false,
    ) = Unit

    fun wasVideoPanelActive(): Boolean

    fun bindDesktopHome(
        apps: List<com.spatialdex.privilege.LaunchableApp>,
        visible: Boolean,
        onLaunchApp: (com.spatialdex.privilege.LaunchableApp) -> Unit,
        onHome: () -> Unit,
        onApps: () -> Unit,
        onRecenter: () -> Unit,
        onBack: () -> Unit = {},
        onSwitchView: () -> Unit = {},
        onCloseLauncher: () -> Unit = {},
        viewLabel: String = "View",
        canCloseLauncher: Boolean = false,
        emptyBackdrop: Boolean = false,
        statusLine: String? = null,
        searchQuery: String = "",
        onSearchQueryChange: (String) -> Unit = {},
        onSearchActivated: () -> Unit = {},
    ) = Unit

    fun hoverDesktopHome(normalizedX: Float, normalizedY: Float) = Unit

    fun desktopToolbarVisible(): Boolean = false

    fun clickDesktopHome(normalizedX: Float, normalizedY: Float) = Unit

    fun scrollDesktopHome(
        normalizedX: Float,
        normalizedY: Float,
        vScroll: Float,
        hScroll: Float,
    ) = Unit

    /** True when a glasses tap should hit the home launcher or hover toolbar. */
    fun desktopOverlayConsumesClick(normalizedX: Float, normalizedY: Float): Boolean = false

    fun focusDesktopLibrary() = Unit

    fun clearDesktopLibraryFocus() = Unit

    fun handleDesktopHomeKey(event: KeyEvent): Boolean = false
}
