package com.spatialdex.launcher.device.viture

sealed interface VitureResult {
    data object Success : VitureResult
    data class ErrorCode(val code: Int) : VitureResult
    data object InvalidState : VitureResult
}