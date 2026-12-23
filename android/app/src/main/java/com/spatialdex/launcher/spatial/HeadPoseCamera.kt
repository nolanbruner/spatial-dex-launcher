package com.spatialdex.launcher.spatial

import com.google.android.filament.Camera
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PoseSource
import com.spatialdex.launcher.domain.ViewReferenceFrame
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object HeadPoseCamera {
    private const val EYE_DIST = 0.08

    fun applyWorldLock(
        camera: Camera,
        raw: HeadPoseSnapshot,
        viewReference: ViewReferenceFrame,
    ) {
        if (raw.source == PoseSource.Stale) {
            camera.lookAt(0.0, 0.0, 0.0, 0.0, 0.0, -2.6, 0.0, 1.0, 0.0)
            return
        }
        val pose = viewReference.apply(raw)
        val yaw = Math.toRadians(-pose.yawDeg.toDouble())
        val pitch = Math.toRadians(-pose.pitchDeg.toDouble())
        val roll = Math.toRadians(-pose.rollDeg.toDouble())

        var fx = 0.0
        var fy = 0.0
        var fz = -1.0
        var upx = 0.0
        var upy = 1.0
        var upz = 0.0

        val sinY = sin(yaw)
        val cosY = cos(yaw)
        fx = sinY * fz
        fz = cosY * fz
        upx = sinY * upz
        upz = cosY * upz

        val sinP = sin(pitch)
        val cosP = cos(pitch)
        val fy1 = cosP * fy - sinP * fz
        fz = sinP * fy + cosP * fz
        fy = fy1
        val upy1 = cosP * upy - sinP * upz
        upz = sinP * upy + cosP * upz
        upy = upy1

        val sinR = sin(roll)
        val cosR = cos(roll)
        val upx1 = cosR * upx + sinR * upy
        val upy2 = -sinR * upx + cosR * upy
        upx = upx1
        upy = upy2

        val len = sqrt(fx * fx + fy * fy + fz * fz)
        if (len > 1e-6) {
            fx /= len
            fy /= len
            fz /= len
        }

        val ex = -fx * EYE_DIST
        val ey = -fy * EYE_DIST
        val ez = -fz * EYE_DIST
        camera.lookAt(ex, ey, ez, ex + fx, ey + fy, ez + fz, upx, upy, upz)
    }
}