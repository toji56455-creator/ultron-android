package com.sam.ultron

import android.Manifest
import android.app.Activity
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.Gravity
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var coreView: UltronCoreView
    private lateinit var statusText: TextView
    private lateinit var memText: TextView

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                val intent = Intent(this, UltronService::class.java).apply {
                    putExtra("manual_cmd", spoken)
                }
                ContextCompat.startForegroundService(this, intent)
            }
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val st = intent?.getStringExtra("state") ?: "STANDBY"
            val log = intent?.getStringExtra("log") ?: ""
            coreView.state = try {
                UltronCoreView.CoreState.valueOf(st)
            } catch (_: Exception) {
                UltronCoreView.CoreState.STANDBY
            }
            if (log.isNotEmpty()) statusText.text = log
            val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
            memText.text = prefs.getString("memories", "No memories stored yet, Sam sir.")
        }
    }

    private fun neonBox(fillHex: String, strokeHex: String, radiusDp: Float = 14f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            setStroke(3, Color.parseColor(strokeHex))
            cornerRadius = radiusDp * resources.displayMetrics.density
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#05060A"))
            setPadding(44, 48, 44, 48)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val header = TextView(this).apply {
            text = "U L T R O N  //  M A R K - X"
            textSize = 20f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF1E3C"))
            gravity = Gravity.CENTER
        }

        val subHeader = TextView(this).apply {
            text = "NEURAL INTERFACE • SAM SIR EDITION"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#00E5FF"))
            gravity = Gravity.CENTER
            setPadding(0, 6, 0, 12)
        }

        // Interactive 3D Animated Ultron Core (Tap to speak directly)
        coreView = UltronCoreView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (260 * resources.displayMetrics.density).toInt()
            )
            setOnClickListener {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to ULTRON, Sam sir...")
                }
                try { speechLauncher.launch(intent) } catch (_: Exception) {}
            }
        }

        val tapHint = TextView(this).apply {
            text = "[ TAP 3D CORE TO SPEAK • OR SAY 'ULTRON' 24/7 ]"
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#7A869A"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 14)
        }

        statusText = TextView(this).apply {
            text = prefs.getString("last_log", "CORE STANDBY — AWAITING ACTIVATION")
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#00E5FF"))
            background = neonBox("#0B101B", "#00E5FF", 12f)
            setPadding(28, 22, 28, 22)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val apiInput = EditText(this).apply {
            hint = "Paste Gemini API Key (AQ... or AIza...)"
            setHintTextColor(Color.parseColor("#5C667A"))
            setTextColor(Color.WHITE)
            typeface = Typeface.MONOSPACE
            textSize = 13f
            background = neonBox("#0E111A", "#2B3548", 12f)
            setPadding(30, 28, 30, 28)
            setText(prefs.getString("api_key", ""))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 24 }
        }

        val permBtn = Button(this).apply {
            text = "1. INITIALIZE PERMISSIONS & BATTERY SHIELD"
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            textSize = 12f
            setTextColor(Color.parseColor("#00E5FF"))
            background = neonBox("#0A1622", "#00E5FF", 12f)
            setPadding(24, 28, 24, 28)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 20 }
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
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    })
                }
            }
        }

        val startBtn = Button(this).apply {
            text = "2. ACTIVATE ULTRON CORE"
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            textSize = 14f
            setTextColor(Color.WHITE)
            background = neonBox("#380610", "#FF1E3C", 12f)
            setPadding(24, 32, 24, 32)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 16 }
            setOnClickListener {
                val key = apiInput.text.toString().trim()
                if (key.isEmpty() || key.startsWith("curl")) {
                    Toast.makeText(this@MainActivity, "Paste ONLY your API key, Sam sir.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                prefs.edit().putString("api_key", key).putBoolean("enabled", true).apply()
                val intent = Intent(this@MainActivity, UltronService::class.java).apply {
                    putExtra("service_action", "ACTIVATE_GREETING")
                }
                ContextCompat.startForegroundService(this@MainActivity, intent)
            }
        }

        val memHeader = TextView(this).apply {
            text = "// NEURAL MEMORY BANK"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF1E3C"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 32 }
        }

        memText = TextView(this).apply {
            text = prefs.getString("memories", "No memories stored yet, Sam sir.")
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            background = neonBox("#0B0E17", "#1E293B", 12f)
            setPadding(26, 22, 26, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 10 }
        }

        val wipeBtn = Button(this).apply {
            text = "PURGE MEMORY BANK"
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextColor(Color.parseColor("#FF6B81"))
            background = neonBox("#1A080C", "#661424", 10f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
            setOnClickListener {
                prefs.edit().remove("memories").apply()
                memText.text = "Memory bank purged, Sam sir."
            }
        }

        root.addView(header)
        root.addView(subHeader)
        root.addView(coreView)
        root.addView(tapHint)
        root.addView(statusText)
        root.addView(apiInput)
        root.addView(permBtn)
        root.addView(startBtn)
        root.addView(memHeader)
        root.addView(memText)
        root.addView(wipeBtn)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#05060A"))
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter("com.sam.ultron.STATE_UPDATE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
        val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
        memText.text = prefs.getString("memories", "No memories stored yet, Sam sir.")
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(stateReceiver) } catch (_: Exception) {}
    }
}
