package com.sam.ultron

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0C0D10"))
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "ULTRON // 24/7 CORE"
            textSize = 22f
            setTextColor(Color.parseColor("#D4AF37"))
            setPadding(0, 0, 0, 12)
        }

        val subtitle = TextView(this).apply {
            text = "Configure once. Close the app. Say 'Ultron' anytime to command your phone."
            textSize = 13f
            setTextColor(Color.parseColor("#9AA0AC"))
            setPadding(0, 0, 0, 36)
        }

        val apiInput = EditText(this).apply {
            hint = "Paste GEMINI_API_KEY here"
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#181A20"))
            setPadding(32, 32, 32, 32)
            setText(prefs.getString("api_key", ""))
        }

        val permBtn = Button(this).apply {
            text = "1. GRANT PERMISSIONS & BATTERY EXEMPTION"
            setBackgroundColor(Color.parseColor("#252830"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val perms = mutableListOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.CALL_PHONE,
                    Manifest.permission.SEND_SMS,
                    Manifest.permission.CAMERA
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    perms.add(Manifest.permission.POST_NOTIFICATIONS)
                }
                ActivityCompat.requestPermissions(this@MainActivity, perms.toTypedArray(), 100)

                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                }
            }
        }

        val startBtn = Button(this).apply {
            text = "2. ACTIVATE 24/7 BACKGROUND ULTRON"
            setBackgroundColor(Color.parseColor("#D4AF37"))
            setTextColor(Color.BLACK)
            setOnClickListener {
                val key = apiInput.text.toString().trim()
                if (key.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Enter Gemini API Key first", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prefs.edit().putString("api_key", key).putBoolean("enabled", true).apply()
                ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, UltronService::class.java))
                Toast.makeText(this@MainActivity, "ULTRON Active 24/7. You can close this app now.", Toast.LENGTH_LONG).show()
            }
        }

        val memView = TextView(this).apply {
            text = "PERMANENT MEMORY:\n" + (prefs.getString("memories", "None yet.") ?: "None yet.")
            textSize = 13f
            setTextColor(Color.parseColor("#CCCCCC"))
            setPadding(0, 40, 0, 20)
        }

        val wipeBtn = Button(this).apply {
            text = "WIPE MEMORY"
            setBackgroundColor(Color.parseColor("#3A1818"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                prefs.edit().remove("memories").apply()
                memView.text = "PERMANENT MEMORY:\nNone yet."
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(apiInput)
        root.addView(Space(this).apply { minimumHeight = 28 })
        root.addView(permBtn)
        root.addView(Space(this).apply { minimumHeight = 20 })
        root.addView(startBtn)
        root.addView(memView)
        root.addView(wipeBtn)

        setContentView(ScrollView(this).apply { addView(root) })
    }
}
