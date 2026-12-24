package com.spatialdex.launcher.spatial

import android.graphics.SurfaceTexture
import android.view.Surface
import com.google.android.filament.Stream
import com.google.android.filament.Texture

/**
 * ExoPlayer consumer surface wired to Filament external OES sampling.
 */
class OesVideoSurface(
    val surfaceTexture: SurfaceTexture,
    val surface: Surface,
    val filamentStream: Stream,
    val filamentTexture: Texture,
    @Volatile var ready: Boolean = false,
)