package org.isoron.uhabits.longlight

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class KeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> KeepAliveController.handleBootCompleted(context)
            KeepAliveController.ACTION_REFRESH -> KeepAliveController.refreshOrExpire(context)
        }
    }
}