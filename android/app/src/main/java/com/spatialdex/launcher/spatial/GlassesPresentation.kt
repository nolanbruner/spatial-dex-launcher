package com.spatialdex.launcher.spatial

import android.view.Surface

/** Content shown on the glasses HDMI display: plain 2D video or the 3DoF Filament scene. */
interface GlassesPresentation {
    fun pauseRendering()

    fun activatePanelVideo()

    fun activateAppSurface(
        onAttach: (Surface) -> Unit,
        onDetach: () -> Unit,
    ) = Unit

    fun wasVideoPanelActive(): Boolean
}
