package com.spatialdex.launcher.spatial

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.ViewReferenceFrame

class SpatialPresentation(
    context: Context,
    private val presentationDisplay: Display,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
) : Presentation(context, presentationDisplay), SurfaceHolder.Callback {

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
        window?.apply {
            setBackgroundDrawableResource(android.R.color.black)
            addFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            )
            WindowCompat.setDecorFitsSystemWindows(this, false)
            WindowInsetsControllerCompat(this, decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        val root =
            FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        surfaceView =
            SurfaceView(context).apply {
                setBackgroundColor(Color.BLACK)
                setZOrderMediaOverlay(false)
            }
        root.addView(
            surfaceView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        setContentView(root)
        surfaceView.holder.setFormat(PixelFormat.OPAQUE)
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
                    filamentScene = FilamentScene(surfaceView, poseProvider, viewReference)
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

    fun pauseRendering() {
        renderGeneration++
        stopFrameLoop()
        destroyFilamentScene()
    }

    private fun destroyFilamentScene() {
        val scene = filamentScene ?: return
        filamentScene = null
        try {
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