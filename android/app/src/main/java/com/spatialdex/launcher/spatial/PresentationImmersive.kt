package com.spatialdex.launcher.spatial

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Hide phone-style status/nav chrome on the glasses Presentation display. */
internal fun Window.applyImmersivePresentation() {
    addFlags(
        WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        attributes =
            attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
    }
    WindowCompat.setDecorFitsSystemWindows(this, false)
    val controller = WindowInsetsControllerCompat(this, decorView)
    controller.hide(WindowInsetsCompat.Type.systemBars())
    controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    @Suppress("DEPRECATION")
    decorView.systemUiVisibility =
        (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN
        )
}

/** Keep the glasses Presentation from taking the IME away from the phone Activity. */
internal fun Window.keepPhoneImeTarget() {
    addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
}

/** Restore phone status/nav chrome after the glasses session releases the pointer. */
internal fun Window.restorePhoneSystemBars() {
    clearFlags(
        WindowManager.LayoutParams.FLAG_FULLSCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
    )
    WindowCompat.setDecorFitsSystemWindows(this, true)
    val controller = WindowInsetsControllerCompat(this, decorView)
    controller.show(WindowInsetsCompat.Type.systemBars())
    @Suppress("DEPRECATION")
    decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
}
