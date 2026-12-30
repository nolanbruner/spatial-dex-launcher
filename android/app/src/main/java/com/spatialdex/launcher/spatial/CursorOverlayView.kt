package com.spatialdex.launcher.spatial

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * Pointer drawn in the Presentation window layer above the content [android.view.SurfaceView].
 * A View (not a second SurfaceView) so z-order stays above VirtualDisplay / Filament surfaces.
 *
 * TODO: after the spatial home redesign, jump the cursor from an open app to the header
 * instead of leaving it floating over empty home space. Keep the cursor until that pass.
 */
class CursorOverlayView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : View(context, attrs) {
        private val ring =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 5f
                color = 0xFFFFFFFF.toInt()
            }
        private val fill =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xF0288BFF.toInt()
            }
        private val hot =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = 0xFFFFFFFF.toInt()
            }

        @Volatile private var nx = 0.5f
        @Volatile private var ny = 0.5f
        @Volatile private var visibleCursor = false
        @Volatile private var pressed = false

        init {
            // Keep this View composited above the SurfaceView hole-punch.
            elevation = 64f
            translationZ = 64f
            isClickable = false
            isFocusable = false
            setWillNotDraw(false)
            // Transparent hit-test; we only paint the dot.
            setBackgroundColor(0x00000000)
        }

        fun setCursor(
            normalizedX: Float,
            normalizedY: Float,
            show: Boolean,
            isPressed: Boolean = false,
        ) {
            nx = normalizedX.coerceIn(0f, 1f)
            ny = normalizedY.coerceIn(0f, 1f)
            visibleCursor = show
            pressed = isPressed
            visibility = if (show) VISIBLE else INVISIBLE
            if (show) bringToFront()
            postInvalidateOnAnimation()
        }

        override fun onDraw(canvas: Canvas) {
            if (!visibleCursor || width <= 0 || height <= 0) return
            val tipX = nx * width
            val tipY = ny * height
            val s = (minOf(width, height) * 0.038f).coerceIn(28f, 52f) * if (pressed) 1.12f else 1f
            val path =
                android.graphics.Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(tipX, tipY + s * 1.15f)
                    lineTo(tipX + s * 0.32f, tipY + s * 0.82f)
                    lineTo(tipX + s * 0.52f, tipY + s * 1.28f)
                    lineTo(tipX + s * 0.72f, tipY + s * 1.18f)
                    lineTo(tipX + s * 0.50f, tipY + s * 0.74f)
                    lineTo(tipX + s * 0.92f, tipY + s * 0.74f)
                    close()
                }
            canvas.drawPath(path, fill)
            canvas.drawPath(path, ring)
        }
    }
