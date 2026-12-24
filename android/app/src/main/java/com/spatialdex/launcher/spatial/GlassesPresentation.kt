package com.spatialdex.launcher.spatial

/** Content shown on the glasses HDMI display: plain 2D video or the 3DoF Filament scene. */
interface GlassesPresentation {
    fun pauseRendering()

    fun activatePanelVideo()

    fun wasVideoPanelActive(): Boolean
}
