package com.parentalcontrol.child

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.net.URI

/** VPN-free allow-list browser. Filtering applies inside this managed browser only. */
class ManagedBrowserActivity : AppCompatActivity() {
    private lateinit var store: ConfigStore
    private lateinit var address: EditText
    private lateinit var web: WebView
    private lateinit var message: TextView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ConfigStore(applicationContext)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 18, 16, 12); setBackgroundColor(Color.rgb(241,246,249)) }
        root.addView(TextView(this).apply { text = "HOME SAFETY  •  MANAGED BROWSER"; textSize = 18f; setTextColor(Color.rgb(16,42,67)); setPadding(0,0,0,12) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        address = EditText(this).apply { hint = "https://example.com"; singleLine = true; setTextColor(Color.BLACK) }
        row.addView(address, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(this).apply { text = "GO"; setOnClickListener { openAddress() } })
        root.addView(row)
        message = TextView(this).apply { text = "Default policy: BLOCK ALL. Parent-approved domains only."; textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0,8,0,8) }
        root.addView(message)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return true
                return !isAllowed(url.host ?: "")
            }
            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: android.net.http.SslError?) { handler?.cancel() }
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                val host = try { URI(url ?: "").host ?: "" } catch (_: Exception) { "" }
                if (host.isNotBlank() && !isAllowed(host)) { view?.stopLoading(); view?.loadUrl("about:blank"); message.text = "BLOCKED: $host is not on the parent's allow-list." }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(TextView(this).apply { text = "This allow-list applies to Home Safety Managed Browser. Other browsers must be blocked separately in App Management."; textSize = 11f; setTextColor(Color.GRAY); setPadding(0,10,0,0) })
        setContentView(root)
    }

    private fun openAddress() {
        var raw = address.text.toString().trim()
        if (raw.isBlank()) return
        if (!raw.contains("://")) raw = "https://$raw"
        val host = try { URI(raw).host ?: "" } catch (_: Exception) { "" }
        if (!isAllowed(host)) { message.text = "BLOCKED: $host is not on the parent's allow-list."; web.loadUrl("about:blank"); return }
        message.text = "Allowed: $host"
        web.loadUrl(raw)
    }

    private fun isAllowed(host: String): Boolean {
        if (!store.browsingFilterEnabled) return false
        val normalized = host.lowercase().trimEnd('.')
        return normalized.isNotBlank() && store.getAllowedDomains().any { d -> normalized == d || normalized.endsWith(".$d") }
    }
}
