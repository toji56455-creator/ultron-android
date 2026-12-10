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
    private var isSpeaking = false
    private var activeConversationUntil = 0L

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        startForegroundNotification()
        mainHandler.postDelayed({ startListeningLoop() }, 1000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "ultron_core_channel"
        val channel = NotificationChannel(channelId, "ULTRON Background Core", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("ULTRON ONLINE")
            .setContentText("Listening in background for 'Ultron'...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()

        ServiceCompat.startForeground(this, 101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            tts?.setPitch(0.72f)
            tts?.setSpeechRate(0.95f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) { isSpeaking = true }
                override fun onDone(utteranceId: String?) {
                    isSpeaking = false
                    activeConversationUntil = System.currentTimeMillis() + 15000L
                    mainHandler.post { startListeningLoop() }
                }
                override fun onError(utteranceId: String?) {
                    isSpeaking = false
                    mainHandler.post { startListeningLoop() }
                }
            })
        }
    }

    private fun speak(text: String) {
        isSpeaking = true
        speechRecognizer?.destroy()
        speechRecognizer = null
        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "ultron_utt") }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "ultron_utt")
    }

    private fun startListeningLoop() {
        if (isSpeaking) return
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        if (!isSpeaking) {
                            mainHandler.postDelayed({ startListeningLoop() }, 400)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val heard = matches?.firstOrNull()?.trim() ?: ""
                        val inFollowUp = System.currentTimeMillis() < activeConversationUntil

                        if (heard.isNotEmpty() && (heard.lowercase().contains("ultron") || inFollowUp)) {
                            val cleanCmd = heard.replace(Regex("(?i)ultron[,\\s]*"), "").trim()
                            if (cleanCmd.isNotEmpty()) {
                                processWithGemini(cleanCmd)
                                return
                            } else {
                                speak("At your service.")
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
            mainHandler.postDelayed({ startListeningLoop() }, 1000)
        }
    }

    private fun processWithGemini(command: String) {
        Thread {
            val prefs = getSharedPreferences("ultron_prefs", Context.MODE_PRIVATE)
            val apiKey = prefs.getString("api_key", "") ?: ""
            val memories = prefs.getString("memories", "None") ?: "None"

            val systemPrompt = """
                You are ULTRON, an advanced, loyal, slightly witty AI running 24/7 on the user's Android phone.
                Keep "reply" concise (1-2 sharp sentences for voice).
                Return ONLY valid JSON with these exact keys:
                {
                  "reply": "what you say aloud",
                  "memory": "new permanent fact to remember about user, or empty string",
                  "action": "none | call | sms | whatsapp | open_app | camera | note",
                  "target": "phone number, app name, or note title",
                  "content": "sms/whatsapp message or note body"
                }
                SAVED MEMORIES:
                $memories
            """.trimIndent()

            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                    put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", command)))))
                    put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
                }

                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                val rawResponse = conn.inputStream.bufferedReader().readText()
                val text = JSONObject(rawResponse)
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                    .getString("text")
                    .replace("```json", "").replace("```", "").trim()

                val resJson = JSONObject(text)
                val reply = resJson.optString("reply", "Done.")
                val newMem = resJson.optString("memory", "").trim()
                val action = resJson.optString("action", "none")
                val target = resJson.optString("target", "")
                val content = resJson.optString("content", "")

                if (newMem.isNotEmpty()) {
                    val updated = if (memories == "None") "- $newMem" else "$memories\n- $newMem"
                    prefs.edit().putString("memories", updated).apply()
                }

                mainHandler.post {
                    executeAction(action, target, content)
                    speak(reply)
                }
            } catch (e: Exception) {
                mainHandler.post { speak("Network core unreachable.") }
            }
        }.start()
    }

    private fun executeAction(action: String, target: String, content: String) {
        try {
            when (action.lowercase()) {
                "call" -> {
                    val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$target")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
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
                    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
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
