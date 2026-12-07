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

        if (intent.getBooleanExtra(EXTRA_NUMERICAL, false)) {
            context.startActivity(
                Intent(context, ListHabitsActivity::class.java).apply {
                    action = ListHabitsActivity.ACTION_EDIT
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    putExtra("habit", habitId)
                    putExtra("timestamp", timestamp)
                }
            )
        } else {
            val habitUri = intent.data
            if (habitUri == null) {
                Log.e(TAG, "Boolean collection click missing habit URI")
                return
            }
            context.sendBroadcast(
                Intent(context, WidgetReceiver::class.java).apply {
                    action = WidgetReceiver.ACTION_TOGGLE_REPETITION
                    data = habitUri
                    putExtra("timestamp", timestamp)
                }
            )
        }
    }

    companion object {
        const val EXTRA_HABIT_ID = "habit"
        const val EXTRA_TIMESTAMP = "timestamp"
        const val EXTRA_NUMERICAL = "numerical"
        private const val TAG = "CollectionWidgetClick"
    }
}
