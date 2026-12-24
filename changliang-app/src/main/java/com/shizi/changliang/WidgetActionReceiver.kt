package com.shizi.changliang

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!Settings.System.canWrite(context)) {
            val launch = Intent(context, MainActivity::class.java)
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
                    KeepAliveController.start(context, KeepAlivePolicy.MODE_ALWAYS)
                }
            }
        }
    }
}