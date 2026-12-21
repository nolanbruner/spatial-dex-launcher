package com.spatialdex.launcher.domain

enum class ConnectionPhase {
    Disconnected,
    AwaitingPermission,
    Opening,
    Ready,
    Error,
}