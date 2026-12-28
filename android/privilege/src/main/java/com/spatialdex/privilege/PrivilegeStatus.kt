package com.spatialdex.privilege

enum class PrivilegeTier {
    Unprivileged,
    ShizukuGranted,
    ShizukuDenied,
}

data class PrivilegeStatus(
    val tier: PrivilegeTier = PrivilegeTier.Unprivileged,
    val message: String = "Running without elevated privilege",
)