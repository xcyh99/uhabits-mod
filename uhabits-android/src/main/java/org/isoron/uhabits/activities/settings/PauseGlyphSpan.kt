package org.isoron.uhabits.activities.settings

import android.graphics.Canvas
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan

/** Keeps the original glyph advance while drawing shorter bars closer to the digits. */
internal class PauseGlyphSpan : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        paint.measureText("‖").toInt()

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val oldStyle = paint.style
        val barHeight = paint.textSize * 0.58f
        val barWidth = (paint.textSize * 0.075f).coerceAtLeast(1f)
        val gap = paint.textSize * 0.12f
        val left = x + paint.textSize * 0.025f
        val centerY = y - paint.textSize * 0.30f
        paint.style = Paint.Style.FILL
        canvas.drawRect(left, centerY - barHeight / 2f, left + barWidth, centerY + barHeight / 2f, paint)
        val secondLeft = left + barWidth + gap
        canvas.drawRect(secondLeft, centerY - barHeight / 2f, secondLeft + barWidth, centerY + barHeight / 2f, paint)
        paint.style = oldStyle
    }
}

internal fun withPauseGlyph(value: CharSequence): CharSequence {
    val text = value.toString()
    val index = text.lastIndexOf('‖')
    if (index < 0) return value
    return SpannableString(value).apply {
        setSpan(PauseGlyphSpan(), index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
