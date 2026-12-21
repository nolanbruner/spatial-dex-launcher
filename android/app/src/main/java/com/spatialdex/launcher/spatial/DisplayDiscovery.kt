package com.spatialdex.launcher.spatial

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

object DisplayDiscovery {
    fun findPresentationDisplay(context: Context): Display? {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displays = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        if (displays.isNotEmpty()) return displays[0]
        return dm.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    fun hasSecondaryDisplay(context: Context): Boolean = findPresentationDisplay(context) != null
}