package com.ultron.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val prefs = getSharedPreferences("ultron", MODE_PRIVATE)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }.also { col.addView(it) }
        fun label(t: String) = col.addView(TextView(this).apply { text = t; setPadding(0, 24, 0, 0) })
        fun field(key: String, hint: String, secret: Boolean = false): EditText {
            val e = EditText(this).apply {
                this.hint = hint; setText(prefs.getString(key, ""))
                inputType = InputType.TYPE_CLASS_TEXT or
                    (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI)
            }
            col.addView(e, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            return e
        }

        col.addView(TextView(this).apply { text = "ULTRON"; textSize = 32f; setTextColor(0xFFCC0000.toInt()) })
        col.addView(TextView(this).apply { text = "Say \"Ultron, ...\" once it's running. Free brain: add at least one key." })

        label("NVIDIA key (free at build.nvidia.com, starts nvapi-)")
        val nvKey = field("nv_key", "nvapi-...", true)
        val nvModel = field("nv_model", "model id (default ${Brain.DEF_NV})")
        label("OpenRouter key (free at openrouter.ai, starts sk-or-)")
        val orKey = field("or_key", "sk-or-...", true)
        val orModel = field("or_model", "model id (default ${Brain.DEF_OR})")
        label("Optional: local Ollama on this phone (Termux)")
        val localUrl = field("local_url", "http://127.0.0.1:11434/v1")
        val localModel = field("local_model", "model (default ${Brain.DEF_LOCAL})")

        btn("1. Save settings") {
            prefs.edit()
                .putString("nv_key", nvKey.text.toString().trim()).putString("nv_model", nvModel.text.toString().trim())
                .putString("or_key", orKey.text.toString().trim()).putString("or_model", orModel.text.toString().trim())
                .putString("local_url", localUrl.text.toString().trim()).putString("local_model", localModel.text.toString().trim())
                .apply()
            toast("Saved")
        }
        btn("2. Grant permissions") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS,
                Manifest.permission.POST_NOTIFICATIONS, "com.android.alarm.permission.SET_ALARM"), 1)
        }
        btn("3. Allow display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("4. Allow system settings (brightness)") {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        btn("5. Enable ULTRON accessibility (hands)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btn("6. Battery: set to Unrestricted") { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        btn("START ULTRON") { startForegroundService(Intent(this, UltronService::class.java)); toast("ULTRON online") }
        btn("Stop") { stopService(Intent(this, UltronService::class.java)) }
        setContentView(ScrollView(this).apply { addView(col) })
    }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
}
