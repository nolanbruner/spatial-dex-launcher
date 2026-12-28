package com.spatialdex.launcher.spatial

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

object DisplayDiscovery {
    /**
     * Glasses may appear as [DisplayManager.DISPLAY_CATEGORY_PRESENTATION] or as a non-default
     * display when VITURE Dex / Space is off.
     */
    fun findPresentationDisplay(context: Context): Display? {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .filter { it.isUsable() }
            .maxByOrNull { displayPriority(it) }
            ?.let { return it }
        return dm.displays
            .filter { it.displayId != Display.DEFAULT_DISPLAY && it.isUsable() }
            .maxByOrNull { displayPriority(it) }
    }

  /** Prefer glasses / HDMI over other secondary displays when multiple exist. */
    private fun displayPriority(d: Display): Int {
        var score = 0
        if (d.name.contains("HDMI", ignoreCase = true)) score += 20
        if (d.name.contains("VITURE", ignoreCase = true)) score += 20
        if (d.name.contains("spatial-dex", ignoreCase = true)) score -= 100
        return score
    }

    fun hasSecondaryDisplay(context: Context): Boolean = findPresentationDisplay(context) != null

    fun summarizeDisplays(context: Context): String {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.joinToString(separator = "; ") { d ->
            val mode = d.mode
            val size =
                if (mode != null) "${mode.physicalWidth}x${mode.physicalHeight}" else "no-mode"
            "id=${d.displayId} ${d.name} $size state=${d.state}"
        }
    }

    private fun Display.isUsable(): Boolean {
        // Never route the glasses Presentation onto our own VirtualDisplay.
        if (name.contains("spatial-dex", ignoreCase = true)) return false
        if (state == Display.STATE_OFF) return false
        val mode = mode ?: return false
        return mode.physicalWidth > 0 && mode.physicalHeight > 0
    }
}