package com.parentalcontrol.child

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PasswordPromptActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val configStore = ConfigStore(applicationContext)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }

        root.addView(TextView(this).apply { text = "Enter parent password"; textSize = 18f })

        val passwordField = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(passwordField)

        root.addView(Button(this).apply {
            text = "Unlock"
            setOnClickListener {
                if (!configStore.hasParentPassword()) {
                    Toast.makeText(this@PasswordPromptActivity, "No password set yet — set it from the parent PC app first.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                if (configStore.checkParentPassword(passwordField.text.toString())) {
                    startActivity(Intent(this@PasswordPromptActivity, SettingsActivity::class.java))
                    finish()
                } else {
                    Toast.makeText(this@PasswordPromptActivity, "Incorrect password", Toast.LENGTH_SHORT).show()
                }
            }
        })

        setContentView(root)
    }
}
