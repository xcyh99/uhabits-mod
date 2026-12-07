/*
 * Routes collection-widget checkmark taps to the correct action for each habit.
 * A RemoteViews collection has one PendingIntent template, so numerical and
 * boolean habits must be dispatched after the clicked item is identified.
 */
package org.isoron.uhabits.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import org.isoron.uhabits.HabitsApplication
import org.isoron.uhabits.activities.habits.list.ListHabitsActivity

class CollectionWidgetClickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getLongExtra(EXTRA_HABIT_ID, -1L)
        val timestamp = intent.getLongExtra(EXTRA_TIMESTAMP, -1L)
        if (habitId <= 0L || timestamp < 0L) {
            Log.e(TAG, "Collection click missing habit id or timestamp")
            return
        }

        val app = context.applicationContext as HabitsApplication
        val habit = app.component.habitList.getById(habitId)
        if (habit == null) {
            Log.e(TAG, "Collection click refers to missing habit: $habitId")
            return
        }

        if (habit.isNumerical) {
            context.startActivity(
                Intent(context, ListHabitsActivity::class.java).apply {
                    action = ListHabitsActivity.ACTION_EDIT
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    putExtra("habit", habitId)
                    putExtra("timestamp", timestamp)
                }
            )
        } else {
            context.sendBroadcast(
                Intent(context, WidgetReceiver::class.java).apply {
                    action = WidgetReceiver.ACTION_TOGGLE_REPETITION
                    data = Uri.parse(habit.uriString)
                    putExtra("timestamp", timestamp)
                }
            )
        }
    }

    companion object {
        const val EXTRA_HABIT_ID = "habit"
        const val EXTRA_TIMESTAMP = "timestamp"
        private const val TAG = "CollectionWidgetClick"
    }
}
