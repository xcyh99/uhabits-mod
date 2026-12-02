package org.isoron.uhabits.widgets

import android.content.Context

class UnmarkedStreakWidgetProvider : BaseWidgetProvider() {
    override fun getWidgetFromId(context: Context, id: Int): BaseWidget {
        val habits = getHabitsFromWidgetId(id)
        return if (habits.size == 1) {
            UnmarkedStreakWidget(context, id, habits[0])
        } else {
            StackWidget(context, id, StackWidgetType.UNMARKED_STREAKS, habits)
        }
    }
}
