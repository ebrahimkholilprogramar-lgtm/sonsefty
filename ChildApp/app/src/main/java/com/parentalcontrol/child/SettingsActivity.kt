package com.parentalcontrol.child

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * As requested: the phone itself cannot change rules — all configuration is
 * pushed from the parent's PC app only. This screen is read-only: it shows
 * the child/parent what is currently enforced, after the password check.
 */
class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val configStore = ConfigStore(applicationContext)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        root.addView(TextView(this).apply { text = "Current protection status"; textSize = 20f })

        val rules = configStore.getAppRules()
        val blockedCount = rules.values.count { !it }
        root.addView(TextView(this).apply {
            text = "\nApps blocked: $blockedCount of ${rules.size} configured\n" +
                    "Allowed websites: ${configStore.getAllowedDomains().size} domains (all others blocked by default)\n" +
                    "Browsing filter: ${if (configStore.browsingFilterEnabled) "ON" else "OFF"}\n\n" +
                    "To change any of these settings, use the Home Safety parent app on the family PC."
        })

        setContentView(root)
    }
}
