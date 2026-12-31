package com.parentalcontrol.child

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            if (android.os.Build.VERSION.SDK_INT >= 26) context.startForegroundService(Intent(context, PairingService::class.java)) else context.startService(Intent(context, PairingService::class.java))
            // No VPN is started on boot. The managed browser reads the persisted
            // allow-list directly from ConfigStore whenever it is opened.
        }
    }
}
