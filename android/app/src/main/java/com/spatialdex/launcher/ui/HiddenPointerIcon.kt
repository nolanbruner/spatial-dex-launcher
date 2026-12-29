package com.spatialdex.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.input.pointer.PointerIcon

/** Invisible mouse pointer used while the glasses desktop owns the Bluetooth mouse. */
object HiddenPointerIcon {
    @Volatile private var bitmap: Bitmap? = null
    @Volatile private var androidIcon: android.view.PointerIcon? = null

    fun android(context: Context): android.view.PointerIcon {
        androidIcon?.let { return it }
        val bmp =
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).also {
                it.eraseColor(Color.TRANSPARENT)
            }
        bitmap = bmp
        return android.view.PointerIcon.create(bmp, 0f, 0f).also { androidIcon = it }
    }

    fun compose(context: Context): PointerIcon = PointerIcon(android(context))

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
