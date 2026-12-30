package com.spatialdex.launcher.spatial

import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Stream
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler

/**
 * Shared Filament external-OES panel slot. ExoPlayer and VirtualDisplay both produce into [surface].
 * Mesh UVs already apply the Android OES orientation convention; [uvTransform] is kept for future matc.
 */
class ExternalPanelSurface private constructor(
    val surfaceTexture: SurfaceTexture,
    val surface: Surface,
    val filamentStream: Stream,
    val filamentTexture: Texture,
    @Volatile var ready: Boolean = false,
) {
    private val transformScratch = FloatArray(16)

    /** Copy of [SurfaceTexture.getTransformMatrix] after the last [updateIfNeeded] call. */
    val uvTransform: FloatArray = FloatArray(16) { i -> if (i % 5 == 0) 1f else 0f }

    fun updateIfNeeded() {
        if (!ready) return
        try {
            surfaceTexture.updateTexImage()
            surfaceTexture.getTransformMatrix(transformScratch)
            System.arraycopy(transformScratch, 0, uvTransform, 0, 16)
        } catch (t: IllegalStateException) {
            // Filament Stream owns the GL attach; updateTexImage from the UI thread can fail.
            // Sampling still advances via Filament's ASurfaceTexture path.
            Log.v(TAG, "updateTexImage skipped: ${t.message}")
        }
    }

    fun release(engine: Engine) {
        ready = false
        surface.release()
        surfaceTexture.release()
        engine.destroyStream(filamentStream)
        engine.destroyTexture(filamentTexture)
    }

    companion object {
        private const val TAG = "ExternalPanelSurface"
        const val DEFAULT_BUFFER_WIDTH = 1280
        const val DEFAULT_BUFFER_HEIGHT = 720

        fun create(
            engine: Engine,
            materialInstance: MaterialInstance,
            samplerName: String = "videoTexture",
            bufferWidth: Int = DEFAULT_BUFFER_WIDTH,
            bufferHeight: Int = DEFAULT_BUFFER_HEIGHT,
        ): ExternalPanelSurface {
            val firstFrame = java.util.concurrent.atomic.AtomicBoolean(false)
            val surfaceTexture =
                SurfaceTexture(0).also {
                    it.detachFromGLContext()
                    // Required for VirtualDisplay (ExoPlayer sets this itself).
                    it.setDefaultBufferSize(bufferWidth, bufferHeight)
                    it.setOnFrameAvailableListener {
                        if (firstFrame.compareAndSet(false, true)) {
                            Log.i(TAG, "first OES frame ${bufferWidth}x$bufferHeight")
                        }
                    }
                }
            val surface = Surface(surfaceTexture)
            val stream = Stream.Builder().stream(surfaceTexture).build(engine)
            val texture =
                Texture.Builder()
                    .sampler(Texture.Sampler.SAMPLER_EXTERNAL)
                    .format(Texture.InternalFormat.RGB8)
                    .build(engine)
            texture.setExternalStream(engine, stream)
            val sampler =
                TextureSampler(
                    TextureSampler.MinFilter.LINEAR,
                    TextureSampler.MagFilter.LINEAR,
                    TextureSampler.WrapMode.CLAMP_TO_EDGE,
                )
            materialInstance.setParameter(samplerName, texture, sampler)
            return ExternalPanelSurface(surfaceTexture, surface, stream, texture, ready = true)
        }
    }
}
