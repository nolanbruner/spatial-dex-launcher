package com.spatialdex.launcher.media

import android.content.Context
import android.net.Uri
import com.spatialdex.launcher.R

enum class PanelVideoKind {
    BundledRaw,
    ContentUri,
}

data class PanelVideoSource(
    val uri: Uri,
    val kind: PanelVideoKind,
) {
    companion object {
        fun bundled(context: Context): PanelVideoSource {
            val pkg = context.packageName
            return PanelVideoSource(
                uri = Uri.parse("android.resource://$pkg/${R.raw.spatial_m2_sample}"),
                kind = PanelVideoKind.BundledRaw,
            )
        }

        fun testPattern(context: Context): PanelVideoSource {
            val pkg = context.packageName
            return PanelVideoSource(
                uri = Uri.parse("android.resource://$pkg/${R.raw.spatial_m2_test_pattern}"),
                kind = PanelVideoKind.BundledRaw,
            )
        }
    }
}