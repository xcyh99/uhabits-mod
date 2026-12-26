package org.isoron.uhabits.widgets

import android.content.Context

class UnmarkedStreakWidgetProvider : BaseWidgetProvider() {
    // Use the same goAsync-backed lifetime as the boot-restored history/check-in collections.
    override val keepUpdateBroadcastAlive: Boolean = true
    override fun getWidgetFromId(context: Context, id: Int): BaseWidget {
        val habits = getHabitsFromWidgetId(id)
        return if (habits.size == 1) {
            UnmarkedStreakWidget(context, id, habits[0])
        } else {
            StackWidget(context, id, StackWidgetType.UNMARKED_STREAKS, habits)
        }
    }
}
