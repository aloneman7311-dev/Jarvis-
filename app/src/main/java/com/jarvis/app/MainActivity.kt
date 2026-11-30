package com.jarvis.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {
    private lateinit var key: EditText

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        root.addView(TextView(this).apply { text = "JARVIS"; textSize = 30f })
        key = EditText(this).apply {
            hint = "Claude API key (sk-ant-...)"
            setText(prefs.getString("key", ""))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        root.addView(key)
        fun btn(label: String, f: () -> Unit) = root.addView(Button(this).apply { text = label; setOnClickListener { f() } })
        btn("1. Accessibility ON karo (type/click ke liye)") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btn("2. Display over other apps ON karo") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("3. START Jarvis") {
            prefs.edit().putString("key", key.text.toString().trim()).apply()
            val need = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CALL_PHONE,
                Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS, Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(need, 1)
        }
        btn("STOP Jarvis") { stopService(Intent(this, JarvisService::class.java)) }
        root.addView(TextView(this).apply {
            text = "\nBolo: 'Jarvis chrome kholo', 'Jarvis Rahul ko call karo', 'Jarvis Rahul ko whatsapp pe hello bolo', " +
                "'Jarvis 7 baje alarm lagao', 'Jarvis torch on', 'Jarvis back', 'Jarvis send par click karo', " +
                "'Jarvis type hello kaise ho'. Baaki kuch bhi pucho to Claude jawab dega."
        })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        super.onRequestPermissionsResult(code, p, r)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startForegroundService(Intent(this, JarvisService::class.java))
            Toast.makeText(this, "Jarvis chalu. 'Jarvis' bolo.", Toast.LENGTH_SHORT).show()
        } else Toast.makeText(this, "Mic permission zaruri hai", Toast.LENGTH_LONG).show()
    }
}
