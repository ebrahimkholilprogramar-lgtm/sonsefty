package com.parentalcontrol.child

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Holds the last configuration pushed from the parent PC app.
 * Lives in encrypted local storage on the child device, so enforcement
 * (app blocking, website default-block) keeps running even if the parent's
 * PC application is later uninstalled — only the parent's own device-admin
 * PIN on THIS phone can change or remove it.
 */
class ConfigStore(context: Context) {

    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            "child_config_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        // Generate once, before the first screen is rendered. Never rotate on app restart.
        if (prefs.getString("pairing_key", null).isNullOrBlank()) {
            val random = SecureRandom()
            val key = (0 until 8).joinToString("") { random.nextInt(10).toString() }
            val editor = prefs.edit()
            editor.putString("pairing_key", key)
            editor.commit()
        }
    }

    // --- Pairing ---
    var pairingKey: String
        get() = prefs.getString("pairing_key", "") ?: ""
        set(value) {
            prefs.edit().putString("pairing_key", value).apply()
        }

    var pairedWithParentId: String
        get() = prefs.getString("paired_parent_id", "") ?: ""
        set(value) {
            val editor = prefs.edit()
            editor.putString("paired_parent_id", value)
            editor.commit()
        }

    // --- Parent password (hashed, never stored in plain text) ---
    fun setParentPassword(plainPassword: String) {
        prefs.edit().putString("parent_password_hash", sha256(plainPassword)).apply()
    }

    fun checkParentPassword(attempt: String): Boolean {
        val stored = prefs.getString("parent_password_hash", null) ?: return false
        return stored == sha256(attempt)
    }

    fun hasParentPassword(): Boolean = prefs.contains("parent_password_hash")

    // --- App allow/deny list: package name -> allowed(true)/blocked(false) ---
    fun setAppRules(rules: Map<String, Boolean>) {
        val obj = JSONObject()
        rules.forEach { (pkg, allowed) -> obj.put(pkg, allowed) }
        val editor = prefs.edit()
        editor.putString("app_rules", obj.toString())
        editor.commit()
    }

    fun getAppRules(): Map<String, Boolean> {
        val raw = prefs.getString("app_rules", "{}") ?: "{}"
        val obj = JSONObject(raw)
        val map = mutableMapOf<String, Boolean>()
        obj.keys().forEach { key -> map[key] = obj.getBoolean(key) }
        return map
    }

    /** Always-allowed system essentials so the phone itself never becomes unusable. */
    fun alwaysAllowedPackages(): Set<String> = setOf(
        "com.android.settings",
        "com.android.systemui",
        "com.android.phone",
        "com.android.dialer",
        "com.android.contacts",
        "com.parentalcontrol.child"
    )

    // --- Per-app daily time limits, in minutes. 0 or absent = no specific limit ---
    fun setAppTimeLimits(limits: Map<String, Int>) {
        val obj = JSONObject()
        limits.forEach { (pkg, minutes) -> obj.put(pkg, minutes) }
        val editor = prefs.edit()
        editor.putString("app_time_limits", obj.toString())
        editor.commit()
    }

    fun getAppTimeLimits(): Map<String, Int> {
        val raw = prefs.getString("app_time_limits", "{}") ?: "{}"
        val obj = JSONObject(raw)
        val map = mutableMapOf<String, Int>()
        obj.keys().forEach { key -> map[key] = obj.getInt(key) }
        return map
    }

    // --- Website allow-list (domains). Default policy = block everything not listed. ---
    fun setAllowedDomains(domains: List<String>) {
        val arr = JSONArray()
        domains.mapNotNull { raw ->
            val value = raw.trim().lowercase().removePrefix("https://").removePrefix("http://")
                .substringBefore('/').substringBefore(':').removePrefix("www.").trim('.')
            value.takeIf { it.isNotBlank() && it.contains('.') && it.none { ch -> ch.isWhitespace() } }
        }.distinct().forEach { arr.put(it) }
        val editor = prefs.edit()
        editor.putString("allowed_domains", arr.toString())
        editor.commit()
    }

    fun getAllowedDomains(): List<String> {
        val raw = prefs.getString("allowed_domains", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return (0 until arr.length()).map { arr.getString(it) }
    }

    var browsingFilterEnabled: Boolean
        get() = prefs.getBoolean("browsing_filter_enabled", true)
        set(value) {
            val editor = prefs.edit()
            editor.putBoolean("browsing_filter_enabled", value)
            editor.commit()
        }

    // --- Usage tracking: package -> minutes used today ---
    fun recordUsageMinute(pkg: String) {
        val today = todayKey()
        val key = "usage_${today}_$pkg"
        val current = prefs.getInt(key, 0)
        prefs.edit().putInt(key, current + 1).apply()
    }

    fun getUsageMinutesToday(pkg: String): Int {
        val key = "usage_${todayKey()}_$pkg"
        return prefs.getInt(key, 0)
    }

    private fun todayKey(): String {
        val cal = java.util.Calendar.getInstance()
        return "${cal.get(java.util.Calendar.YEAR)}${cal.get(java.util.Calendar.DAY_OF_YEAR)}"
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
