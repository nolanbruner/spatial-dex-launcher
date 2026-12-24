package com.spatialdex.launcher.spatial

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.domain.PanelGeometryMode
import com.spatialdex.launcher.domain.ViewReferenceFrame
import com.spatialdex.launcher.media.PanelVideoPlayer

class SpatialPresentation(
    context: Context,
    private val presentationDisplay: Display,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
    private val panelVideoPlayer: PanelVideoPlayer,
    private val panelGeometryMode: PanelGeometryMode,
    private val onPanelModeChanged: (PanelContentMode) -> Unit,
) : Presentation(context, presentationDisplay), SurfaceHolder.Callback, GlassesPresentation {

    private lateinit var surfaceView: SurfaceView
    private var filamentScene: FilamentScene? = null
    // Vsync for the presentation display; falls back to main when per-display API is unavailable.
    private val choreographer: Choreographer = choreographerForDisplay(presentationDisplay)
    private var frameLoopActive = false
    private var renderGeneration = 0

    private val frameCallback =
        object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!frameLoopActive) return
                filamentScene?.onFrame(frameTimeNanos)
                choreographer.postFrameCallback(this)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        surfaceView = SurfaceView(context)
        setContentView(surfaceView)
        surfaceView.holder.addCallback(this)
        Log.i(TAG, "Presentation on display id=${presentationDisplay.displayId} name=${presentationDisplay.name}")
    }

    override fun onStop() {
        stopFrameLoop()
        super.onStop()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val generationAtPost = renderGeneration
        surfaceView.post {
            if (generationAtPost != renderGeneration || !isShowing) return@post
            try {
                if (filamentScene == null) {
                    filamentScene =
                        FilamentScene(
                            surfaceView,
                            presentationDisplay,
                            poseProvider,
                            viewReference,
                            panelGeometryMode = panelGeometryMode,
                            onPanelModeChanged = onPanelModeChanged,
                        ).also {
                            it.bindPanelVideoPlayer(panelVideoPlayer)
                        }
                    startFrameLoop()
                }
                filamentScene?.onSurfaceResize(width, height)
                Log.i(TAG, "Filament surface ${width}x$height on display ${presentationDisplay.displayId}")
            } catch (t: Throwable) {
                Log.e(TAG, "Filament init failed on presentation display", t)
            }
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        renderGeneration++
        stopFrameLoop()
        destroyFilamentScene()
    }

    override fun pauseRendering() {
        renderGeneration++
        stopFrameLoop()
        filamentScene?.detachVideoSurface()
        destroyFilamentScene()
    }

    override fun activatePanelVideo() {
        filamentScene?.requestVideoActivation()
    }

    override fun wasVideoPanelActive(): Boolean =
        filamentScene?.panelContentMode() == PanelContentMode.VideoOes

    private fun destroyFilamentScene() {
        val scene = filamentScene ?: return
        filamentScene = null
        try {
            scene.detachVideoSurface()
            scene.destroy()
        } catch (t: Throwable) {
            Log.e(TAG, "Filament destroy failed", t)
        }
    }

    private fun startFrameLoop() {
        if (frameLoopActive) return
        frameLoopActive = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun stopFrameLoop() {
        frameLoopActive = false
        choreographer.removeFrameCallback(frameCallback)
    }

    companion object {
        private const val TAG = "SpatialPresentation"

        private fun choreographerForDisplay(display: Display): Choreographer {
            return runCatching {
                val method =
                    Choreographer::class.java.getMethod(
                        "getInstanceForDisplay",
                        Display::class.java,
                    )
                method.invoke(null, display) as Choreographer
            }.getOrElse {
                Choreographer.getInstance()
            }
        }
    }
}