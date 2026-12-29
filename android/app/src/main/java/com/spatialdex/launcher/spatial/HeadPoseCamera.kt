package com.spatialdex.launcher.spatial

import com.google.android.filament.Camera
import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PoseSource
import com.spatialdex.launcher.domain.ViewReferenceFrame
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * World-locked 3DoF: camera follows head so the panel stays fixed in world space.
 *
 * Filament / OpenGL: +Y up, camera looks down -Z.
 * Pose euler (after [ViewReferenceFrame] recenter) is applied yaw→pitch→roll with
 * the same signs as the SDK (no blanket negation). Recenter zeros via offsets only.
 */
object HeadPoseCamera {
    private const val EYE_DIST = 0.05
    private const val PANEL_Z = -2.6

    data class ViewPose(
        val ex: Double,
        val ey: Double,
        val ez: Double,
        val fx: Double,
        val fy: Double,
        val fz: Double,
        val ux: Double,
        val uy: Double,
        val uz: Double,
    )

    fun viewPose(
        raw: HeadPoseSnapshot,
        viewReference: ViewReferenceFrame,
    ): ViewPose {
        if (raw.source == PoseSource.Stale) {
            return ViewPose(0.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0)
        }
        val pose = viewReference.apply(raw)
        // Pitch: +SDK nose-up → +local pitch (look up). Roll kept as reported.
        // Yaw: use SDK sign directly (negating made left/right feel swapped).
        val yaw = Math.toRadians(pose.yawDeg.toDouble())
        val pitch = Math.toRadians(pose.pitchDeg.toDouble())
        val roll = Math.toRadians(pose.rollDeg.toDouble())

        // Basis: forward (-Z), up (+Y).
        var fx = 0.0
        var fy = 0.0
        var fz = -1.0
        var ux = 0.0
        var uy = 1.0
        var uz = 0.0

        // Yaw around +Y.
        run {
            val s = sin(yaw)
            val c = cos(yaw)
            val nfx = c * fx + s * fz
            val nfz = -s * fx + c * fz
            fx = nfx
            fz = nfz
            val nux = c * ux + s * uz
            val nuz = -s * ux + c * uz
            ux = nux
            uz = nuz
        }

        // Pitch around local right (forward × up).
        run {
            val rx = uy * fz - uz * fy
            val ry = uz * fx - ux * fz
            val rz = ux * fy - uy * fx
            val r = normalize(rx, ry, rz)
            val rotatedF = rotateAround(fx, fy, fz, r[0], r[1], r[2], pitch)
            fx = rotatedF[0]
            fy = rotatedF[1]
            fz = rotatedF[2]
            val rotatedU = rotateAround(ux, uy, uz, r[0], r[1], r[2], pitch)
            ux = rotatedU[0]
            uy = rotatedU[1]
            uz = rotatedU[2]
        }

        // Roll around forward.
        run {
            val f = normalize(fx, fy, fz)
            fx = f[0]
            fy = f[1]
            fz = f[2]
            val rotatedU = rotateAround(ux, uy, uz, fx, fy, fz, roll)
            ux = rotatedU[0]
            uy = rotatedU[1]
            uz = rotatedU[2]
        }

        val f = normalize(fx, fy, fz)
        fx = f[0]
        fy = f[1]
        fz = f[2]
        // Orthonormalize up.
        val fDotU = ux * fx + uy * fy + uz * fz
        val u = normalize(ux - fx * fDotU, uy - fy * fDotU, uz - fz * fDotU)
        ux = u[0]
        uy = u[1]
        uz = u[2]

        val ex = -fx * EYE_DIST
        val ey = -fy * EYE_DIST
        val ez = -fz * EYE_DIST
        return ViewPose(ex, ey, ez, fx, fy, fz, ux, uy, uz)
    }

    fun applyWorldLock(
        camera: Camera,
        raw: HeadPoseSnapshot,
        viewReference: ViewReferenceFrame,
    ) {
        val pose = viewPose(raw, viewReference)
        camera.lookAt(
            pose.ex,
            pose.ey,
            pose.ez,
            pose.ex + pose.fx,
            pose.ey + pose.fy,
            pose.ez + pose.fz,
            pose.ux,
            pose.uy,
            pose.uz,
        )
    }

    private fun normalize(x: Double, y: Double, z: Double): DoubleArray {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-6)
        return doubleArrayOf(x / len, y / len, z / len)
    }

    /** Rodrigues rotation of v around unit axis a by angle radians. */
    private fun rotateAround(
        vx: Double,
        vy: Double,
        vz: Double,
        ax: Double,
        ay: Double,
        az: Double,
        angle: Double,
    ): DoubleArray {
        val s = sin(angle)
        val c = cos(angle)
        val dot = ax * vx + ay * vy + az * vz
        val cx = ay * vz - az * vy
        val cy = az * vx - ax * vz
        val cz = ax * vy - ay * vx
        return doubleArrayOf(
            vx * c + cx * s + ax * dot * (1.0 - c),
            vy * c + cy * s + ay * dot * (1.0 - c),
            vz * c + cz * s + az * dot * (1.0 - c),
        )
    }
}
