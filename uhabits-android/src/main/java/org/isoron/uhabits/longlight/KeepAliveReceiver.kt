package org.isoron.uhabits.longlight

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class KeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                // A reboot is a hard stop for a user-enabled keep-screen-on session.
                // Never replay the persisted ON mode after boot: restore the original
                // screen timeout, cancel its alarm, stop the foreground service and
                // refresh the widget to show OFF.
                KeepAliveController.stop(context)
            }
            KeepAliveController.ACTION_REFRESH -> KeepAliveController.refreshOrExpire(context)
        }
    }
}
