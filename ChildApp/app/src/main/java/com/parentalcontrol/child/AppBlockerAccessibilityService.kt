package com.parentalcontrol.child

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.os.Handler
import android.os.Looper

class AppBlockerAccessibilityService : AccessibilityService() {

    private lateinit var configStore: ConfigStore
    private var lastForegroundPackage: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val usageTicker = object : Runnable {
        override fun run() {
            lastForegroundPackage?.let { pkg ->
                if (!configStore.alwaysAllowedPackages().contains(pkg)) {
                    configStore.recordUsageMinute(pkg)
                    checkTimeLimit(pkg)
                }
            }
            handler.postDelayed(this, 60_000L) // tick once per minute
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        configStore = ConfigStore(applicationContext)
        handler.postDelayed(usageTicker, 60_000L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        lastForegroundPackage = pkg

        if (configStore.alwaysAllowedPackages().contains(pkg)) return

        val rules = configStore.getAppRules()
        // Default-allow at the app level unless the parent explicitly blocked it.
        // (Website filtering is enforced only inside ManagedBrowserActivity (no VPN).)
        val allowed = rules[pkg] ?: true
        if (!allowed) {
            sendToHome()
            return
        }
        checkTimeLimit(pkg)
    }

    private fun checkTimeLimit(pkg: String) {
        val limits = configStore.getAppTimeLimits()
        val limitMinutes = limits[pkg] ?: return // 0 entries mean "no limit set"
        if (limitMinutes <= 0) return
        val used = configStore.getUsageMinutesToday(pkg)
        if (used >= limitMinutes) {
            sendToHome()
        }
    }

    private fun sendToHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun onInterrupt() { /* no-op */ }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(usageTicker)
    }
}
