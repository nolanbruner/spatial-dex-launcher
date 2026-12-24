package com.spatialdex.launcher.domain

enum class MediaPlaybackPhase {
    Idle,
    Buffering,
    Playing,
    Paused,
    Ended,
    Error,
}

data class MediaPlaybackState(
    val phase: MediaPlaybackPhase = MediaPlaybackPhase.Idle,
    val title: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null,
)