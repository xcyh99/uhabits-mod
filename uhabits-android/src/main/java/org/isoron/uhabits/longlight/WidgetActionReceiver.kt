package org.isoron.uhabits.longlight

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import org.isoron.uhabits.activities.settings.LongLightActivity

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!Settings.System.canWrite(context)) {
            val launch = Intent(context, LongLightActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            return
        }
        when (intent?.action) {
            "com.shizi.changliang.ACTION_STOP" -> KeepAliveController.stop(context)
            "com.shizi.changliang.ACTION_TOGGLE" -> {
                if (KeepAliveController.isActive(context)) {
                    KeepAliveController.stop(context)
                } else {
                    val lastMode = KeepAliveController.lastMode(context)
                    val lastDuration = KeepAliveController.lastDurationMillis(context)
                    if (lastMode == KeepAlivePolicy.MODE_TIMER) {
                        KeepAliveController.start(
                            context,
                            KeepAlivePolicy.MODE_TIMER,
                            lastDuration.coerceAtLeast(60_000L)
                        )
                    } else {
                        KeepAliveController.start(context, KeepAlivePolicy.MODE_ALWAYS)
                    }
                }
            }
        }
    }
}