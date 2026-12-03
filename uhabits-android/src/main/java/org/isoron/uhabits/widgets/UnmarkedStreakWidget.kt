package org.isoron.uhabits.widgets

import android.app.PendingIntent
import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.getToday
import org.isoron.uhabits.activities.common.views.StreakChart
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.views.WidgetTheme
import org.isoron.uhabits.widgets.views.GraphWidgetView

class UnmarkedStreakWidget(
    context: Context,
    id: Int,
    private val habit: Habit,
    stacked: Boolean = false
) : BaseWidget(context, id, stacked) {
    override val defaultHeight: Int = 200
    override val defaultWidth: Int = 200

    override fun getOnClickPendingIntent(context: Context): PendingIntent =
        pendingIntentFactory.showHabit(habit)

    override fun refreshData(view: View) {
        val widgetView = view as GraphWidgetView
        widgetView.setBackgroundAlpha(preferedBackgroundAlpha)
        if (preferedBackgroundAlpha >= 255) widgetView.setShadowAlpha(0x4f)
        (widgetView.dataView as StreakChart).apply {
            setWidgetMode(true)
            setHighlightCurrentStreak(true)
            setDarkTheme(isDarkWidgetTheme)
            setColor(WidgetTheme(isDarkWidgetTheme).color(habit.color).toInt())
            val rowLimit = maxStreakCount.coerceAtLeast(0)
            val allUnmarked = habit.streaks.getLongestUnmarkedIncludingCurrent(Int.MAX_VALUE)
            val today = getToday()
            val current = allUnmarked.firstOrNull { it.start <= today && today <= it.end }
            val selected = allUnmarked
                .sortedWith(compareByDescending<org.isoron.uhabits.core.models.Streak> { it.length }
                    .thenByDescending { it.end.daysSince2000 })
                .take(rowLimit)
                .toMutableList()
            if (current != null && selected.none {
                    it.start == current.start && it.end == current.end
                } && rowLimit > 0) {
                if (selected.size >= rowLimit) selected.removeAt(selected.lastIndex)
                selected.add(current)
            }
            setStreaks(selected.sortedWith(
                compareBy<org.isoron.uhabits.core.models.Streak> { it.length }
                    .thenBy { it.end.daysSince2000 }
            ))
        }
    }

    override fun buildView(): View {
        return GraphWidgetView(context, StreakChart(context)).apply {
            setTitle(habit.name)
            applyWidgetTitleColor(this)
            layoutParams = LayoutParams(MATCH_PARENT, MATCH_PARENT)
        }
    }
}
