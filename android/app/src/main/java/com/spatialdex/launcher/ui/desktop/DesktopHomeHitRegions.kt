package com.spatialdex.launcher.ui.desktop

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun contains(
        nx: Float,
        ny: Float,
    ): Boolean = nx in left..right && ny in top..bottom
}

data class DesktopHomeHitRegions(
    val header: NormalizedRect? = null,
    val search: NormalizedRect? = null,
    val library: NormalizedRect? = null,
    val toolbar: NormalizedRect? = null,
) {
    fun hitsInteractive(
        nx: Float,
        ny: Float,
    ): Boolean =
        header?.contains(nx, ny) == true ||
            search?.contains(nx, ny) == true ||
            library?.contains(nx, ny) == true ||
            toolbar?.contains(nx, ny) == true

    fun hitsSearch(
        nx: Float,
        ny: Float,
    ): Boolean = search?.contains(nx, ny) == true

    val isReady: Boolean
        get() = header != null || search != null || library != null || toolbar != null
}
