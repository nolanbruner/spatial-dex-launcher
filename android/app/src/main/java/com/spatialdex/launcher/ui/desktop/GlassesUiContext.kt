package com.spatialdex.launcher.ui.desktop

import android.content.Context
import android.content.res.Configuration
import com.spatialdex.launcher.ui.theme.XrTokens

/**
 * HDMI Presentations often inherit phone density. At 480 dpi a 1920x1080 glasses
 * display is only 640x360 dp, so chrome swallows the launcher. Use desktop dpi.
 */
internal fun Context.glassesUiContext(
    dpi: Int = XrTokens.GlassesDensityDpi,
): Context {
    val config = Configuration(resources.configuration)
    if (config.densityDpi == dpi) return this
    config.densityDpi = dpi
    return createConfigurationContext(config)
}
