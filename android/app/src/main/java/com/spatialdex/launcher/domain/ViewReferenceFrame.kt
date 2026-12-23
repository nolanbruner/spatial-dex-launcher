package com.spatialdex.launcher.domain

data class ViewReferenceFrame(
    val offsetYawDeg: Float = 0f,
    val offsetPitchDeg: Float = 0f,
    val offsetRollDeg: Float = 0f,
) {
    fun captureRecenterFrom(pose: HeadPoseSnapshot): ViewReferenceFrame =
        copy(
            offsetYawDeg = -pose.yawDeg,
            offsetPitchDeg = -pose.pitchDeg,
            offsetRollDeg = -pose.rollDeg,
        )

    fun apply(pose: HeadPoseSnapshot): HeadPoseSnapshot {
        val roll = pose.rollDeg + offsetRollDeg
        val pitch = pose.pitchDeg + offsetPitchDeg
        val yaw = pose.yawDeg + offsetYawDeg
        return HeadPoseSnapshot.quaternionFromEulerDeg(roll, pitch, yaw)
            .copy(timestampNs = pose.timestampNs, source = pose.source)
    }

    /** Yaw/pitch offsets for camera compensation (degrees). */
    fun cameraYawPitch(): Pair<Float, Float> =
        Pair(-offsetYawDeg, -offsetPitchDeg)
}