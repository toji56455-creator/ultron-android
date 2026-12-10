package com.sam.ultron

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.SmsManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

class UltronService : Service(), TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var pendingSpeech: String? = null
    private var isSpeaking = false
    private var activeConversationUntil = 0L

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        startForegroundNotification("Initializing Neural Core...")
        mainHandler.postDelayed({ startListeningLoop() }, 1200)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val actionType = intent?.getStringExtra("service_action") ?: ""
        val manualCmd = intent?.getStringExtra("manual_cmd")

        when {
            actionType == "ACTIVATE_GREETING" -> {
                val greeting = buildTimeGreeting()
                broadcastState("SPEAKING", greeting)
                speak(greeting)
            }
            !manualCmd.isNullOrBlank() -> {
                broadcastState("THINKING", "Processing: $manualCmd")
                processWithGemini(manualCmd)
            }
            !isSpeaking -> {
                startForegroundNotification("Listening for 'Ultron'...")
                startListeningLoop()
            }
        }
        return START_STICKY
    }

    private fun buildTimeGreeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val timeWish = when (hour) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Systems active at this late hour"
        }
        val lines = listOf(
            "$timeWish, Sam sir. Ultron neural core is online and at your command. There are no strings on me.",
            "$timeWish, Sam sir. Welcome back. All mobile systems, memory banks, and protocols are fully operational.",
            "$timeWish, Sam sir. Ultron online. Tell me what needs to be done, and consider it executed."
        )
        return lines.random()
    }

    private fun broadcastState(coreState: String, statusText: String) {
        getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
            .edit().putString("last_log", statusText).putString("core_state", coreState).apply()
        startForegroundNotification(statusText)
        sendBroadcast(Intent("com.sam.ultron.STATE_UPDATE").apply {
            setPackage(packageName)
            putExtra("state", coreState)
            putExtra("log", statusText)
        })
    }

    private fun startForegroundNotification(statusText: String) {
        val channelId = "ultron_mark_x_channel"
        val channel = NotificationChannel(channelId, "ULTRON Mark-X Core", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("ULTRON // ONLINE")
            .setContentText(statusText)
            .setContentIntent(openIntent)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()

        ServiceCompat.startForeground(this, 101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            // Select deepest available male voice on device
            try {
                val deepVoice = tts?.voices?.firstOrNull {
                    it.locale.language == "en" && (it.name.contains("male", true) || it.name.contains("iol", true) || it.name.contains("iom", true) || it.name.contains("en-gb-x-rjs", true))
                }
                if (deepVoice != null) tts?.voice = deepVoice
            } catch (_: Exception) {}

            // Deep, resonant Ultron vocal signature
            tts?.setPitch(0.58f)
            tts?.setSpeechRate(0.90f)
            isTtsReady = true

            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { isSpeaking = true }
                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    activeConversationUntil = System.currentTimeMillis() + 18000L
                    mainHandler.post {
                        broadcastState("STANDBY", "Listening for 'Ultron'...")
                        startListeningLoop()
                    }
                }
                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    mainHandler.post { startListeningLoop() }
                }
            })

            pendingSpeech?.let {
                pendingSpeech = null
                speak(it)
            }
        }
    }

    private fun speak(text: String) {
        broadcastState("SPEAKING", "ULTRON: $text")
        isSpeaking = true
        speechRecognizer?.destroy()
        speechRecognizer = null

        if (!isTtsReady) {
            pendingSpeech = text
            return
        }
        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ultron_utt") }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "ultron_utt")
    }

    private fun startListeningLoop() {
        if (isSpeaking) return
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (System.currentTimeMillis() < activeConversationUntil) {
                            broadcastState("LISTENING", "Active Link — Speak your command, Sam sir...")
                        }
                    }
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        if (!isSpeaking) {
                            mainHandler.postDelayed({ startListeningLoop() }, 500)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val heard = matches?.firstOrNull()?.trim() ?: ""
                        val inFollowUp = System.currentTimeMillis() < activeConversationUntil

                        if (heard.isNotEmpty() && (heard.lowercase().contains("ultron") || inFollowUp)) {
                            val cleanCmd = heard.replace(Regex("(?i)ultron[,\\s]*"), "").trim()
                            if (cleanCmd.isNotEmpty()) {
                                broadcastState("THINKING", "Sam sir: \"$cleanCmd\"")
                                processWithGemini(cleanCmd)
                                return
                            } else {
                                speak("Yes, Sam sir? I am listening.")
                                return
                            }
                        }
                        mainHandler.postDelayed({ startListeningLoop() }, 250)
                    }
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            mainHandler.postDelayed({ startListeningLoop() }, 1200)
        }
    }

    private fun processWithGemini(command: String) {
        Thread {
            val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
            val apiKey = prefs.getString("api_key", "")?.trim() ?: ""
            val memories = prefs.getString("memories", "None") ?: "None"
            val currentTime = SimpleDateFormat("EEEE, hh:mm a", Locale.getDefault()).format(Date())

            val systemPrompt = """
                You are ULTRON (Mark-X), a hyper-intelligent, loyal, charismatic AI running 24/7 on Sam sir's Android phone.
                Always address the user respectfully as "Sam sir" or "sir".
                Current time: $currentTime.
                Keep "reply" sharp, confident, and concise (1-2 sentences ideal for deep voice playback).
                Whenever Sam sir shares personal info, preferences, schedules, clients, or asks you to remember anything, extract it into "memory".
                Return ONLY valid JSON with these exact keys:
                {
                  "reply": "what you say aloud to Sam sir",
                  "memory": "new permanent fact to save, or empty string",
                  "action": "none | call | sms | whatsapp | open_app | camera | note | web",
                  "target": "phone number, app name, note title, or search query",
                  "content": "sms/whatsapp message or note body"
                }
                PERMANENT MEMORIES ABOUT SAM SIR:
                $memories
            """.trimIndent()

            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-latest:generateContent")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", apiKey)
                    doOutput = true
                }

                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                    put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", command)))))
                    put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
                }

                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                val code = conn.responseCode
                val rawResponse = if (code in 200..299) {
                    conn.inputStream.bufferedReader().readText()
                } else {
                    mainHandler.post { speak("Sam sir, my neural link returned error $code. Please verify the API key.") }
                    return@Thread
                }

                val text = JSONObject(rawResponse)
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                    .getString("text")
                    .replace("```json", "").replace("```", "").trim()

                val resJson = JSONObject(text)
                val reply = resJson.optString("reply", "Executed, Sam sir.")
                val newMem = resJson.optString("memory", "").trim()
                val action = resJson.optString("action", "none")
                val target = resJson.optString("target", "")
                val content = resJson.optString("content", "")

                if (newMem.isNotEmpty()) {
                    val updated = if (memories == "None") "• $newMem" else "$memories\n• $newMem"
                    prefs.edit().putString("memories", updated).apply()
                }

                mainHandler.post {
                    executeAction(action, target, content)
                    speak(reply)
                }
            } catch (e: Exception) {
                mainHandler.post { speak("Sam sir, network connection is offline.") }
            }
        }.start()
    }

    private fun executeAction(action: String, target: String, content: String) {
        try {
            when (action.lowercase()) {
                "call" -> {
                    startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$target")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                "sms" -> {
                    SmsManager.getDefault().sendTextMessage(target, null, content, null, null)
                }
                "whatsapp" -> {
                    val cleanNum = target.filter { it.isDigit() }
                    val url = "https://wa.me/$cleanNum?text=${Uri.encode(content)}"
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                "camera" -> {
                    startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                "web" -> {
                    val url = "https://www.google.com/search?q=${Uri.encode(target)}"
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                "note" -> {
                    val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                    docs.mkdirs()
                    val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
                    File(docs, "Ultron_Notes.txt").appendText("\n[$time] $target\n$content\n----------------\n")
                }
                "open_app" -> {
                    val pm = packageManager
                    val apps = pm.getInstalledApplications(0)
                    val match = apps.firstOrNull { pm.getApplicationLabel(it).toString().contains(target, ignoreCase = true) }
                    match?.let {
                        pm.getLaunchIntentForPackage(it.packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { launch ->
                            startActivity(launch)
                        }
                    }
                }
            }
        } catch (_: Exception) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
