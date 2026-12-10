package com.sam.ultron

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            val prefs = context.getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("enabled", false)) {
                val serviceIntent = Intent(context, UltronService::class.java)
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        }
    }
}
