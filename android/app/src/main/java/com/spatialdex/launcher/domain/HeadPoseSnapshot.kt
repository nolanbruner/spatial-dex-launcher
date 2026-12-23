package com.spatialdex.launcher.domain

import kotlin.math.cos
import kotlin.math.sin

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

        /** ZYX euler (roll, pitch, yaw) in degrees → quaternion for Filament camera. */
        fun quaternionFromEulerDeg(rollDeg: Float, pitchDeg: Float, yawDeg: Float): HeadPoseSnapshot {
            val roll = Math.toRadians(rollDeg.toDouble())
            val pitch = Math.toRadians(pitchDeg.toDouble())
            val yaw = Math.toRadians(yawDeg.toDouble())
            val cr = cos(roll * 0.5)
            val sr = sin(roll * 0.5)
            val cp = cos(pitch * 0.5)
            val sp = sin(pitch * 0.5)
            val cy = cos(yaw * 0.5)
            val sy = sin(yaw * 0.5)
            return HeadPoseSnapshot(
                rollDeg = rollDeg,
                pitchDeg = pitchDeg,
                yawDeg = yawDeg,
                qw = (cr * cp * cy + sr * sp * sy).toFloat(),
                qx = (sr * cp * cy - cr * sp * sy).toFloat(),
                qy = (cr * sp * cy + sr * cp * sy).toFloat(),
                qz = (cr * cp * sy - sr * sp * cy).toFloat(),
            )
        }

        /** Prefer SDK quaternion when it carries orientation; VITURE pose often updates euler only. */
        fun orientationForCamera(rollDeg: Float, pitchDeg: Float, yawDeg: Float, qw: Float, qx: Float, qy: Float, qz: Float): HeadPoseSnapshot {
            val fromEuler = quaternionFromEulerDeg(rollDeg, pitchDeg, yawDeg)
            val quatNormSq = qx * qx + qy * qy + qz * qz + (qw - 1f) * (qw - 1f)
            return if (quatNormSq > 1e-3f) {
                HeadPoseSnapshot(rollDeg, pitchDeg, yawDeg, qw, qx, qy, qz)
            } else {
                fromEuler
            }
        }
    }
}