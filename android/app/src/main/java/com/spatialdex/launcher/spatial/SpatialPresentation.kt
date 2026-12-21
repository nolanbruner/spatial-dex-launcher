package com.spatialdex.launcher.spatial

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Choreographer
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.ViewReferenceFrame

class SpatialPresentation(
    context: Context,
    display: Display,
    private val poseProvider: () -> HeadPoseSnapshot,
    private val viewReference: () -> ViewReferenceFrame,
) : Presentation(context, display), SurfaceHolder.Callback {

    private lateinit var surfaceView: SurfaceView
    private var filamentScene: FilamentScene? = null
    private val choreographer = Choreographer.getInstance()
    private var frameLoopActive = false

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
        window?.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        surfaceView = SurfaceView(context)
        setContentView(surfaceView)
        surfaceView.holder.addCallback(this)
    }

    override fun onStop() {
        stopFrameLoop()
        super.onStop()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        filamentScene = FilamentScene(surfaceView, poseProvider, viewReference)
        startFrameLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopFrameLoop()
        filamentScene?.destroy()
        filamentScene = null
    }

    fun pauseRendering() {
        stopFrameLoop()
        filamentScene?.destroy()
        filamentScene = null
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
}