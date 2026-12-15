package org.isoron.uhabits.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.view.View

/**
 * Renders digital-clock smart rows through the same mature day-count digit renderer.
 * AppWidget RemoteViews cannot host arbitrary custom Views, so the shared renderer is
 * measured and drawn into a bitmap which is installed into the ImageView row.
 */
internal object DigitalClockSmartRenderer {
    fun render(
        context: Context,
        text: String,
        widthPx: Int,
        heightPx: Int,
        color: Int,
        fontFamily: String,
        maxTextSizePx: Float,
        widthScale: Float,
        letterSpacingEm: Float
    ): Bitmap {
        val view = DaysSinceLastCheckinView(context).apply {
            habitName = ""
            footerText = ""
            activeColor = color
            footerColor = Color.TRANSPARENT
            cardBackgroundColor = Color.TRANSPARENT
            backgroundAlpha = 0
            defaultFootprintWidth = widthPx / resources.displayMetrics.density
            defaultFootprintHeight = heightPx / resources.displayMetrics.density
            numberTextOverride = text
            upperSpacingRatioOverride = 0f
            lowerSpacingRatioOverride = 0f
            numberSizeLimitOverride = maxTextSizePx.coerceAtLeast(1f)
            numberTypefaceOverride = Typeface.create(fontFamily, Typeface.NORMAL)
            digitSpacingWeightOverride = 0f
            digitWidthScaleOverride = widthScale.coerceIn(0.5f, 5f)
            horizontalPaddingOverride = 0f
            letterSpacingOverride = letterSpacingEm.coerceIn(-0.5f, 0.5f)
            numberOutlineEnabledOverride = false
            numberOutlineWidthOverride = 0f
            stableDigitHeightOverride = true
            stableDynamicLayoutOverride = true
        }
        val width = widthPx.coerceAtLeast(1)
        val height = heightPx.coerceAtLeast(1)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        view.refresh()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            view.draw(Canvas(bitmap))
        }
    }
}
