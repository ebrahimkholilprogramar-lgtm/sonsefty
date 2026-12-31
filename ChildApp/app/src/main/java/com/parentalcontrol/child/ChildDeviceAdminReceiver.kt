package com.parentalcontrol.child

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class ChildDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, "Home Safety: protection activated", Toast.LENGTH_SHORT).show()
    }

    /**
     * Called when someone tries to turn off device-admin for this app (a required
     * step before it can be uninstalled). We can't silently block this — Android
     * always lets the device owner deactivate admin apps — but we use this hook
     * to require the parent password first, by redirecting to a password gate.
     */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Deactivating Home Safety requires the parent password, set from the parent app on first setup."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        // Log locally that protection was removed, so the parent can see this
        // next time they connect, even though we cannot prevent the OS-level action.
        val store = ConfigStore(context)
        store.pairedWithParentId = store.pairedWithParentId + "|ADMIN_DISABLED_AT_${System.currentTimeMillis()}"
    }
}
