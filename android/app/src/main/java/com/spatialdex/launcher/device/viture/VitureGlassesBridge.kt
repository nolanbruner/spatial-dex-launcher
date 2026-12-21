package com.spatialdex.launcher.device.viture

import com.spatialdex.launcher.domain.HeadPoseSnapshot
import com.spatialdex.launcher.domain.PoseSource

object VitureGlassesBridge {
    init {
        System.loadLibrary("viture_jni")
    }

    fun sdkLabel(): String = nativeSdkLabel()

    fun create(productId: Int, fd: Int): Boolean = nativeCreate(productId, fd)

    fun initialize(): VitureResult = nativeSdkInitialize().toResult()

    fun start(): VitureResult = nativeStart().toResult()

    fun elevateImuThreadPriority(): Int = nativeElevateImuThreadPriority()

    fun openImuPoseStream(): VitureResult = nativeOpenImu().toResult()

    fun closeImuPoseStream(): VitureResult = nativeCloseImu().toResult()

    fun readPose(mock: Boolean): HeadPoseSnapshot {
        val arr = nativeGetPose()
        if (arr.size < 8 || arr[7] < 0.5f) return HeadPoseSnapshot.Stale
        return HeadPoseSnapshot(
            rollDeg = arr[0],
            pitchDeg = arr[1],
            yawDeg = arr[2],
            qw = arr[3],
            qx = arr[4],
            qy = arr[5],
            qz = arr[6],
            timestampNs = nativeGetPoseTimestampNs(),
            source = if (mock) PoseSource.Mock else PoseSource.LiveSdk,
        )
    }

    fun getBrightness(): Int = nativeGetBrightness()

    fun setBrightness(level: Int): VitureResult = nativeSetBrightness(level).toResult()

    fun recenterDof(): VitureResult = nativeRecenterDof().toResult()

    fun stop(): VitureResult = nativeStop().toResult()

    fun shutdown(): VitureResult = nativeShutdown().toResult()

    fun destroy() {
        nativeDestroy()
    }

    private fun Int.toResult(): VitureResult =
        when {
            this == 0 -> VitureResult.Success
            this < 0 -> VitureResult.ErrorCode(this)
            else -> VitureResult.Success
        }

    private external fun nativeSdkLabel(): String
    private external fun nativeCreate(productId: Int, fd: Int): Boolean
    private external fun nativeInitialize(): Int
    private external fun nativeSdkInitialize(): Int
    private external fun nativeStart(): Int
    private external fun nativeElevateImuThreadPriority(): Int
    private external fun nativeOpenImu(): Int
    private external fun nativeCloseImu(): Int
    private external fun nativeGetPose(): FloatArray
    private external fun nativeGetPoseTimestampNs(): Long
    private external fun nativeGetBrightness(): Int
    private external fun nativeSetBrightness(level: Int): Int
    private external fun nativeRecenterDof(): Int
    private external fun nativeStop(): Int
    private external fun nativeShutdown(): Int
    private external fun nativeDestroy()
}