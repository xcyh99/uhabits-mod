package com.shizi.alwayson

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.provider.Settings.System.SCREEN_OFF_TIMEOUT

class AlwaysOnRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences(AlwaysOnService.PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(AlwaysOnService.KEY_ACTIVE, false)) return
        val oldTimeout = prefs.getInt("original_timeout", -1)
        if (oldTimeout > 0 && Settings.System.canWrite(context)) {
            runCatching { Settings.System.putInt(context.contentResolver, SCREEN_OFF_TIMEOUT, oldTimeout) }
            prefs.edit()
                .putBoolean(AlwaysOnService.KEY_ACTIVE, false)
                .remove("original_timeout")
                .apply()
            AlwaysOnWidgetProvider.updateAll(context)
        }
    }
}
