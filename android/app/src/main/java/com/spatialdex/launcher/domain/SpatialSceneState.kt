package com.spatialdex.launcher.domain

data class SpatialSceneState(
    val presentationActive: Boolean = false,
    val filamentReady: Boolean = false,
    val panelMode: PanelContentMode = PanelContentMode.PlaceholderSolid,
    val panelTransform: FloatArray = FloatArray(16) { i -> if (i % 5 == 0) 1f else 0f },
    val lastFrameNs: Long = 0L,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as SpatialSceneState
        return presentationActive == other.presentationActive &&
            filamentReady == other.filamentReady &&
            panelMode == other.panelMode &&
            panelTransform.contentEquals(other.panelTransform) &&
            lastFrameNs == other.lastFrameNs
    }

    override fun hashCode(): Int {
        var result = presentationActive.hashCode()
        result = 31 * result + filamentReady.hashCode()
        result = 31 * result + panelMode.hashCode()
        result = 31 * result + panelTransform.contentHashCode()
        result = 31 * result + lastFrameNs.hashCode()
        return result
    }
}