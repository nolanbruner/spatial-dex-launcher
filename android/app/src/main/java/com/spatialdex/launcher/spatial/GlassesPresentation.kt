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
}
