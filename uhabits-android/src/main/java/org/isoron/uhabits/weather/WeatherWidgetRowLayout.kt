package org.isoron.uhabits.weather

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import android.widget.RemoteViews

/** A widget row with a RemoteViews-callable height setter. */
@RemoteViews.RemoteView
class WeatherWidgetRowLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    @android.view.RemotableViewMethod
    fun setWidgetRowHeight(heightPx: Int) {
        val params = layoutParams ?: return
        val safeHeight = heightPx.coerceAtLeast(1)
        if (params.height != safeHeight) {
            params.height = safeHeight
            layoutParams = params
        }
    }
}
