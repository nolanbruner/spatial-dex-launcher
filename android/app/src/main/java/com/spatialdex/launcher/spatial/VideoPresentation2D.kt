package com.spatialdex.launcher.spatial

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import com.spatialdex.launcher.domain.PanelContentMode
import com.spatialdex.launcher.media.PanelVideoPlayer

/** Fullscreen video on the glasses display; ExoPlayer renders straight into the SurfaceView. */
class VideoPresentation2D(
    context: Context,
    private val presentationDisplay: Display,
    private val panelVideoPlayer: PanelVideoPlayer,
    private val onPanelModeChanged: (PanelContentMode) -> Unit,
) : Presentation(context, presentationDisplay), SurfaceHolder.Callback, GlassesPresentation {

    private lateinit var surfaceView: SurfaceView
    private var surfaceAttached = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        surfaceView = SurfaceView(context)
        val root =
            FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                addView(
                    surfaceView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
            }
        setContentView(root)
        surfaceView.holder.addCallback(this)
        Log.i(TAG, "2D presentation on display id=${presentationDisplay.displayId} name=${presentationDisplay.name}")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        panelVideoPlayer.attachSurface(holder.surface)
        surfaceAttached = true
        onPanelModeChanged(PanelContentMode.Video2D)
        Log.i(TAG, "2D video surface attached")
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Log.i(TAG, "2D surface ${width}x$height on display ${presentationDisplay.displayId}")
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        detach()
    }

    override fun pauseRendering() {
        detach()
    }

    override fun activatePanelVideo() = Unit

    override fun wasVideoPanelActive(): Boolean =
        surfaceAttached && panelVideoPlayer.state.value.phase == MediaPlaybackPhase.Playing

    private fun detach() {
        if (!surfaceAttached) return
        surfaceAttached = false
        panelVideoPlayer.detachSurfaceBlocking()
        onPanelModeChanged(PanelContentMode.PlaceholderSolid)
    }

    companion object {
        private const val TAG = "VideoPresentation2D"
    }
}
