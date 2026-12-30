package com.spatialdex.launcher.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Material 3 XR accessibility tokens
 * (@see https://m3.material.io/foundations/xr/design/accessibility)
 */
object XrTokens {
    /** Interactive target ≥ 56×56 dp */
    val MinTarget: Dp = 56.dp

    /** Visual affordance ≥ 48×48 dp */
    val MinAffordance: Dp = 48.dp

    /** Target offset between interactive elements */
    val TargetGap: Dp = 4.dp

    /** Minimum body text for passthrough legibility */
    val BodyMin: TextUnit = 14.sp

    /** Spatial panel corner radius — Material XR default is 32dp */
    val PanelCorner: Dp = 32.dp

    /** Gap between a spatial panel and its toolbar orbiter */
    val OrbiterOffset: Dp = 20.dp

    /** App icon on the desktop grid */
    val AppIcon: Dp = 56.dp

    /** Preferred touch/dwell pad height — tall enough that chrome below doesn’t crowd it */
    val TrackpadHeight: Dp = 280.dp

    /** Compact glasses search pill */
    val SearchHeight: Dp = 56.dp
    val SearchMaxWidth: Dp = 420.dp

    /** Circular launcher icon on the glasses home */
    val HomeIcon: Dp = 72.dp
    val HomeIconCell: Dp = 112.dp

    /** Compact bottom action pill */
    val HomeAction: Dp = 56.dp

    /** Glasses Presentation Compose density. Phone dpi makes 1920x1080 feel cramped. */
    const val GlassesDensityDpi: Int = 240

    /** Dim the spatial environment just enough for icon contrast */
    const val HomeScrimAlpha: Float = 0.16f
}
