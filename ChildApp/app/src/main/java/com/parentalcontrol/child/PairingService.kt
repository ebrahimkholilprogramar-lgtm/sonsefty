package com.parentalcontrol.child

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.os.Build
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.IBinder
import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import java.security.SecureRandom

/**
 * Runs entirely on the home WiFi (mDNS/NSD discovery + a local TCP socket).
 * No Google account, no cloud server, no internet access required.
 * Starts on boot (see BootReceiver) so it keeps enforcing the last saved
 * config even if the parent's PC app is closed or uninstalled.
 */
class PairingService : Service() {

    private val PORT = 8743
    private lateinit var configStore: ConfigStore
    private lateinit var nsdManager: NsdManager
    private var serverSocket: ServerSocket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    override fun onCreate() {
        super.onCreate()
        configStore = ConfigStore(applicationContext)
        createServiceNotification()
        nsdManager = getSystemService(NSD_SERVICE) as NsdManager
        startServer()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    private fun generatePairingKey(): String {
        // 8-digit random code, unique per device, shown once on first setup.
        val random = SecureRandom()
        return (0 until 8).joinToString("") { random.nextInt(10).toString() }
    }

    private fun startServer() {
        thread(start = true, name = "pairing-server") {
            try {
                serverSocket = ServerSocket(PORT)
                registerNsdService(PORT)
                while (true) {
                    val client = serverSocket!!.accept()
                    thread { handleClient(client) }
                }
            } catch (e: Exception) {
                // Socket closed / service stopping
            }
        }
    }

    private fun registerNsdService(port: Int) {
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "HomeSafety-${android.os.Build.MODEL}"
            serviceType = "_homesafety._tcp."
            setPort(port)
        }
        registrationListener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, registrationListener)
    }

    /**
     * Simple line-based JSON protocol:
     *  PAIR        {"pairing_key": "..."}                       -> confirms pairing, stores parent id
     *  SET_CONFIG  {"pairing_key","app_rules","time_limits",
     *               "allowed_domains","parent_password"}        -> requires correct pairing_key
     *  GET_STATUS  {"pairing_key"}                               -> returns current enforcement status
     * All requests must include the correct pairing_key (shown once on the
     * child's screen during first-time setup) so a random device on the WiFi
     * can't push configuration.
     */
    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 15000
            val reader = socket.getInputStream().bufferedReader()
            val writer = socket.getOutputStream().bufferedWriter()
            val line = reader.readLine() ?: return
            val request = JSONObject(line)

            val command = request.optString("command")
            val key = request.optString("pairing_key")
            if (key != configStore.pairingKey) {
                writer.write(JSONObject(mapOf("ok" to false, "error" to "invalid_pairing_key")).toString())
                writer.newLine(); writer.flush(); return
            }

            val response = when (command) {
                "PAIR" -> {
                    configStore.pairedWithParentId = request.optString("parent_id", "parent")
                    JSONObject(mapOf("ok" to true, "message" to "paired"))
                }
                "SET_CONFIG" -> applyConfig(request)
                "SET_PROTECTION" -> applyProtection(request)
                "GET_STATUS" -> buildStatus()
                "GET_APPS" -> buildInstalledApps()
                "RESET_PAIRING" -> resetPairing(request)
                else -> JSONObject(mapOf("ok" to false, "error" to "unknown_command"))
            }
            writer.write(response.toString())
            writer.newLine()
            writer.flush()
        } catch (e: Exception) {
            // ignore malformed/dropped connections
        } finally {
            try { socket.close() } catch (e: Exception) {}
        }
    }


    private fun resetPairing(request: JSONObject): JSONObject {
        // Only the currently paired parent can rotate the key.
        // The request has already passed the per-device secret pairing-key check.
        // Either authorized parent controller (PC or mobile) can rotate that key.
        if (configStore.pairedWithParentId.isBlank()) {
            return JSONObject(mapOf("ok" to false, "error" to "not_paired"))
        }
        val newKey = generatePairingKey()
        configStore.pairingKey = newKey
        configStore.pairedWithParentId = ""
        return JSONObject(mapOf("ok" to true, "pairing_key" to newKey, "paired" to false))
    }

    private fun buildInstalledApps(): JSONObject {
        val pm = packageManager
        val apps = pm.getInstalledApplications(0)
            .map { info ->
                JSONObject().put("package", info.packageName)
                    .put("label", pm.getApplicationLabel(info).toString())
                    .put("allowed", configStore.getAppRules()[info.packageName] ?: true)
            }.sortedBy { it.optString("label").lowercase() }
        return JSONObject().put("ok", true).put("apps", org.json.JSONArray(apps))
    }

    private fun applyConfig(request: JSONObject): JSONObject {
        val appRulesJson = request.optJSONObject("app_rules")
        if (appRulesJson != null) {
            val map = mutableMapOf<String, Boolean>()
            appRulesJson.keys().forEach { k -> map[k] = appRulesJson.getBoolean(k) }
            configStore.setAppRules(map)
        }
        val timeLimitsJson = request.optJSONObject("time_limits")
        if (timeLimitsJson != null) {
            val map = mutableMapOf<String, Int>()
            timeLimitsJson.keys().forEach { k -> map[k] = timeLimitsJson.getInt(k) }
            configStore.setAppTimeLimits(map)
        }
        val domainsArr = request.optJSONArray("allowed_domains")
        if (domainsArr != null) {
            val list = (0 until domainsArr.length()).map { domainsArr.getString(it) }
            configStore.setAllowedDomains(list)
        }
        val newPassword = request.optString("parent_password", "")
        if (newPassword.isNotEmpty()) {
            configStore.setParentPassword(newPassword)
        }
        // Website allow-list is enforced by ManagedBrowserActivity. Never start a VPN.
        if (request.has("browsing_filter_enabled")) {
            configStore.browsingFilterEnabled = request.optBoolean("browsing_filter_enabled", true)
        }
        return JSONObject(mapOf("ok" to true, "message" to "config_applied"))
    }


    private fun createServiceNotification() {
        val channelId = "home_safety_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "Home Safety protection",
                NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }.setContentTitle("Home Safety")
            .setContentText("Parent connection service is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
        startForeground(8743, notification)
    }

    private fun applyProtection(request: JSONObject): JSONObject {
        val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = ComponentName(this, ChildDeviceAdminReceiver::class.java)
        if (!dpm.isDeviceOwnerApp(packageName)) {
            return JSONObject(mapOf("ok" to false,
                "error" to "device_owner_required",
                "message" to "Provision this app as Device Owner before enabling uninstall protection or remote hide."))
        }
        if (request.has("uninstall_protection")) {
            dpm.setUninstallBlocked(admin, packageName,
                request.optBoolean("uninstall_protection", false))
        }
        if (request.has("hide_icon")) {
            val launcher = ComponentName(this, MainActivity::class.java)
            val state = if (request.optBoolean("hide_icon", false))
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            packageManager.setComponentEnabledSetting(launcher, state,
                android.content.pm.PackageManager.DONT_KILL_APP)
        }
        return JSONObject(mapOf("ok" to true,
            "uninstall_protection" to dpm.isUninstallBlocked(admin, packageName),
            "hide_icon" to request.optBoolean("hide_icon", false)))
    }

    private fun buildStatus(): JSONObject {
        return JSONObject(
            mapOf(
                "ok" to true,
                "paired" to configStore.pairedWithParentId.isNotEmpty(),
                "app_rules_count" to configStore.getAppRules().size,
                "allowed_domains_count" to configStore.getAllowedDomains().size,
                "browsing_filter_enabled" to configStore.browsingFilterEnabled
            )
        )
    }

    override fun onDestroy() {
        try { serverSocket?.close() } catch (e: Exception) {}
        registrationListener?.let { nsdManager.unregisterService(it) }
        super.onDestroy()
    }
}
