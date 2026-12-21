package com.spatialdex.launcher.domain

enum class PoseSource {
    LiveSdk,
    Mock,
    Stale,
}

data class HeadPoseSnapshot(
    val rollDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val yawDeg: Float = 0f,
    val qw: Float = 1f,
    val qx: Float = 0f,
    val qy: Float = 0f,
    val qz: Float = 0f,
    val timestampNs: Long = 0L,
    val source: PoseSource = PoseSource.Stale,
) {
    companion object {
        val Stale = HeadPoseSnapshot(source = PoseSource.Stale)
    }
}