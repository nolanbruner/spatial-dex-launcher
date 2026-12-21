package com.spatialdex.launcher.domain

data class GlassesConnection(
    val usbAttached: Boolean = false,
    val permissionGranted: Boolean = false,
    val productId: Int? = null,
    val sdkHandleAlive: Boolean = false,
    val displayAvailable: Boolean = false,
    val connectionPhase: ConnectionPhase = ConnectionPhase.Disconnected,
) {
    val isReady: Boolean = connectionPhase == ConnectionPhase.Ready && sdkHandleAlive
}