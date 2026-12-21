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

    fun apply(pose: HeadPoseSnapshot): HeadPoseSnapshot =
        pose.copy(
            yawDeg = pose.yawDeg + offsetYawDeg,
            pitchDeg = pose.pitchDeg + offsetPitchDeg,
            rollDeg = pose.rollDeg + offsetRollDeg,
        )

    /** Yaw/pitch offsets for camera compensation (degrees). */
    fun cameraYawPitch(): Pair<Float, Float> =
        Pair(-offsetYawDeg, -offsetPitchDeg)
}