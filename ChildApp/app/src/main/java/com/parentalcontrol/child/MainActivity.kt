package com.parentalcontrol.child

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var store: ConfigStore
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store=ConfigStore(applicationContext)
        val bg=Color.rgb(241,246,249); val green=Color.rgb(20,125,100); val ink=Color.rgb(16,42,67)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(24,34,24,28); setBackgroundColor(bg) }
        root.addView(TextView(this).apply { text="HOME SAFETY"; textSize=25f; setTextColor(ink); typeface=Typeface.DEFAULT_BOLD })
        root.addView(TextView(this).apply { text="CHILD DEVICE PROTECTION"; textSize=11f; setTextColor(Color.GRAY); setPadding(0,4,0,22) })
        val connected=store.pairedWithParentId.isNotBlank()
        val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(22,22,22,22); background=rounded(Color.WHITE,22) }
        card.addView(TextView(this).apply { text=if(connected) "●  PARENT CONNECTED" else "●  WAITING FOR PARENT"; textSize=13f; setTextColor(if(connected)green else Color.rgb(190,115,30)); typeface=Typeface.DEFAULT_BOLD })
        card.addView(TextView(this).apply { text="Your secure pairing key"; textSize=13f; setTextColor(Color.DKGRAY); setPadding(0,22,0,5) })
        card.addView(TextView(this).apply { text=store.pairingKey; textSize=34f; letterSpacing=0.16f; gravity=Gravity.CENTER; setTextColor(ink); typeface=Typeface.MONOSPACE; setPadding(0,12,0,14) })
        card.addView(Button(this).apply { text="Copy pairing key"; isAllCaps=false; setOnClickListener { val cb=getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager; cb.setPrimaryClip(ClipData.newPlainText("Home Safety pairing key",store.pairingKey)); Toast.makeText(this@MainActivity,"Pairing key copied",Toast.LENGTH_SHORT).show() } })
        card.addView(TextView(this).apply { text="Keep this code private. It stays the same until the parent resets pairing."; textSize=12f; setTextColor(Color.GRAY); setPadding(0,12,0,0) })
        root.addView(card)
        val protection=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(18,16,18,16); background=rounded(Color.WHITE,20) }
        val rules=store.getAppRules(); val blocked=rules.values.count{!it}
        protection.addView(TextView(this).apply { text="PROTECTION OVERVIEW"; textSize=13f; typeface=Typeface.DEFAULT_BOLD; setTextColor(ink) })
        protection.addView(TextView(this).apply { text="Apps blocked: $blocked\nAllowed domains: ${store.getAllowedDomains().size}\nWebsite filter: ${if(store.browsingFilterEnabled)"ON" else "OFF"}"; textSize=14f; setTextColor(Color.DKGRAY); setPadding(0,12,0,0) })
        val lp=LinearLayout.LayoutParams(-1,-2); lp.topMargin=16; root.addView(protection,lp)
        root.addView(Button(this).apply { text="Activate device protection"; isAllCaps=false; setOnClickListener { requestDeviceAdmin() } },LinearLayout.LayoutParams(-1,-2).apply{topMargin=18})
        root.addView(Button(this).apply { text="Open managed browser"; isAllCaps=false; setOnClickListener { startActivity(Intent(this@MainActivity, ManagedBrowserActivity::class.java)) } })
        root.addView(Button(this).apply { text="Enable app blocking accessibility"; isAllCaps=false; setOnClickListener { startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) } })
        root.addView(Button(this).apply { text="Parent settings  •  password required"; isAllCaps=false; setOnClickListener { startActivity(Intent(this@MainActivity,PasswordPromptActivity::class.java)) } })
        root.addView(TextView(this).apply { text="Home Safety • Local family protection"; gravity=Gravity.CENTER; textSize=11f; setTextColor(Color.GRAY); setPadding(0,22,0,0) })
        setContentView(ScrollView(this).apply { addView(root) })
        if(android.os.Build.VERSION.SDK_INT>=26) startForegroundService(Intent(this,PairingService::class.java)) else startService(Intent(this,PairingService::class.java))
    }
    private fun rounded(color:Int,radius:Int)=GradientDrawable().apply{setColor(color);cornerRadius=radius.toFloat()}
    private fun requestDeviceAdmin() {
        val comp=ComponentName(this,ChildDeviceAdminReceiver::class.java)
        val intent=Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply { putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,comp); putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,"Activate Home Safety device protection.") }
        startActivity(intent)
    }
}
