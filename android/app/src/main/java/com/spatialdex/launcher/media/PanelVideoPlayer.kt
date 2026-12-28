package com.spatialdex.launcher.media

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import com.spatialdex.launcher.domain.MediaPlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PanelVideoPlayer(context: Context) {
    private val appContext = context.applicationContext ?: context
    private var handlerThread = HandlerThread("PanelVideoPlayer").apply { start() }
    private var worker = Handler(handlerThread.looper)
    private var player: ExoPlayer? = null
    private var attachedSurface: Surface? = null
    private var pendingPlay = false
    private var loopOnEnd = true
    private var released = false

    private val _state = MutableStateFlow(MediaPlaybackState())
    val state: StateFlow<MediaPlaybackState> = _state.asStateFlow()

    private val listener =
        object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val phase =
                    when (playbackState) {
                        Player.STATE_BUFFERING -> MediaPlaybackPhase.Buffering
                        Player.STATE_READY ->
                            if (player?.isPlaying == true) MediaPlaybackPhase.Playing else MediaPlaybackPhase.Paused
                        Player.STATE_ENDED -> MediaPlaybackPhase.Ended
                        Player.STATE_IDLE -> MediaPlaybackPhase.Idle
                        else -> _state.value.phase
                    }
                publishPhase(phase)
                if (playbackState == Player.STATE_ENDED && loopOnEnd) {
                    player?.seekTo(0)
                    player?.play()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player?.playbackState == Player.STATE_READY) {
                    publishPhase(if (isPlaying) MediaPlaybackPhase.Playing else MediaPlaybackPhase.Paused)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "ExoPlayer error", error)
                _state.value =
                    _state.value.copy(
                        phase = MediaPlaybackPhase.Error,
                        errorMessage = error.message?.take(200) ?: "Playback failed",
                    )
            }
        }

    fun prepare(context: Context, source: PanelVideoSource) {
        postToWorker {
            if (released) return@postToWorker
            try {
                ensurePlayer()
                val item = MediaItem.fromUri(source.uri)
                player?.setMediaItem(item)
                player?.prepare()
                val label =
                    if (source.uri.lastPathSegment?.contains("test_pattern") == true) {
                        "SMPTE test pattern"
                    } else {
                        "Sample clip"
                    }
                _state.value =
                    _state.value.copy(
                        title = label,
                        phase = MediaPlaybackPhase.Buffering,
                        errorMessage = null,
                    )
            } catch (t: Throwable) {
                Log.e(TAG, "prepare failed for ${source.uri}", t)
                _state.value =
                    MediaPlaybackState(
                        phase = MediaPlaybackPhase.Error,
                        title = "Sample clip",
                        errorMessage = t.message?.take(200) ?: "Invalid media source",
                    )
            }
        }
    }

    fun play() {
        postToWorker {
            if (released) return@postToWorker
            ensurePlayer()
            if (attachedSurface == null) {
                pendingPlay = true
                _state.value = _state.value.copy(phase = MediaPlaybackPhase.Buffering)
                return@postToWorker
            }
            pendingPlay = false
            player?.let { p ->
                if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                    p.prepare()
                }
                p.play()
            }
        }
    }

    fun pause() {
        postToWorker {
            pendingPlay = false
            player?.pause()
        }
    }

    fun stop() {
        postToWorker {
            pendingPlay = false
            player?.stop()
            player?.clearMediaItems()
            _state.value = MediaPlaybackState(title = _state.value.title)
        }
    }

    fun attachSurface(surface: Surface?) {
        postToWorker {
            attachedSurface = surface
            player?.setVideoSurface(surface)
            if (surface != null && pendingPlay) {
                pendingPlay = false
                player?.play()
            }
        }
    }

    /** Detaches the surface and waits, so the caller can release it without the decoder still writing. */
    fun detachSurfaceBlocking() {
        ensureWorker()
        if (Looper.myLooper() == worker.looper) {
            attachedSurface = null
            player?.clearVideoSurface()
            return
        }
        val done = CountDownLatch(1)
        val posted =
            postToWorker {
                attachedSurface = null
                player?.clearVideoSurface()
                done.countDown()
            }
        if (posted && !done.await(DETACH_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            Log.w(TAG, "detachSurfaceBlocking timed out")
        }
    }

    fun release() {
        postToWorker {
            if (released) return@postToWorker
            released = true
            player?.release()
            player = null
            attachedSurface = null
            handlerThread.quitSafely()
        }
    }

    @Synchronized
    private fun ensureWorker() {
        if (released) return
        if (handlerThread.isAlive) return
        handlerThread = HandlerThread("PanelVideoPlayer").apply { start() }
        worker = Handler(handlerThread.looper)
        player = null
        Log.w(TAG, "PanelVideoPlayer worker restarted")
    }

    private fun postToWorker(block: () -> Unit): Boolean {
        ensureWorker()
        if (released) return false
        return worker.post(block)
    }

    private fun ensurePlayer() {
        if (player != null) return
        player =
            ExoPlayer.Builder(appContext)
                .setLooper(worker.looper)
                .build()
                .also {
                    it.volume = 0f
                    it.addListener(listener)
                }
    }

    private fun publishPhase(phase: MediaPlaybackPhase) {
        val p = player
        _state.value =
            _state.value.copy(
                phase = phase,
                positionMs = p?.currentPosition ?: _state.value.positionMs,
                durationMs = if ((p?.duration ?: 0L) > 0) p!!.duration else _state.value.durationMs,
            )
    }

    companion object {
        const val TAG = "PanelVideoPlayer"
        private const val DETACH_TIMEOUT_MS = 500L
    }
}