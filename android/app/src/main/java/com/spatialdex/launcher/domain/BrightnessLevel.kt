package com.spatialdex.launcher.domain

data class BrightnessLevel(
    val level: Int = 4,
    val pending: Boolean = false,
) {
    init {
        require(level in 0..8) { "BrightnessLevel.level must be 0..8 (data-model.md)" }
    }
}