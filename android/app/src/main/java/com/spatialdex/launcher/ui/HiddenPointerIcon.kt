package com.spatialdex.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.PointerIcon
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.input.pointer.PointerIcon as ComposePointerIcon

/**
 * Invisible mouse pointer used while the glasses desktop owns the Bluetooth mouse.
 * TYPE_NULL is the platform hide icon; a transparent bitmap is the fallback.
 */
object HiddenPointerIcon {
    @Volatile private var bitmap: Bitmap? = null
    @Volatile private var androidIcon: PointerIcon? = null

    fun android(context: Context): PointerIcon {
        androidIcon?.let { return it }
        val icon =
            try {
                PointerIcon.getSystemIcon(context, PointerIcon.TYPE_NULL)
            } catch (_: Throwable) {
                val bmp =
                    Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.TRANSPARENT)
                    }
                bitmap = bmp
                PointerIcon.create(bmp, 0f, 0f)
            }
        androidIcon = icon
        return icon
    }

    fun compose(context: Context): ComposePointerIcon = ComposePointerIcon(android(context))

    fun applyToTree(view: View?, hide: Boolean) {
        val root = view ?: return
        val icon = if (hide) android(root.context) else null
        root.pointerIcon = icon
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyToTree(root.getChildAt(i), hide)
            }
        }
    }
}
