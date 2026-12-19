package com.ultron.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONArray
import java.util.Locale
import java.util.concurrent.Executors

/** Always-on listener: wake word -> instant local commands or free cloud brain -> actions -> spoken reply. */
class UltronService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private lateinit var tts: TextToSpeech
    private lateinit var actions: Actions
    private var rec: SpeechRecognizer? = null
    private var awaitingCommand = false
    private var pending: Plan? = null          // risky plan waiting for "yes"
    private var busy = false
    private var running = true
    private val history = ArrayDeque<Pair<String, String>>()
    // tolerant of mis-hearings: "ultron", "altron", "all tron", "ultra..."
    private val wake = Regex("\\b(ultron|altron|all ?tron|ultra\\w*|ultr\\w+)\\b", RegexOption.IGNORE_CASE)
    private val yes = setOf("yes", "yeah", "yep", "confirm", "do it", "go ahead", "sure", "ok", "okay", "proceed")

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("ultron", "ULTRON", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "ultron").setContentTitle("ULTRON is listening")
            .setContentText("Say \"Ultron, ...\"").setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        actions = Actions(this)
        tts = TextToSpeech(this) {
            if (it == TextToSpeech.SUCCESS) { tts.language = Locale.getDefault(); tts.setPitch(0.6f); tts.setSpeechRate(0.95f) }
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onError(id: String?) { resume() }
            override fun onDone(id: String?) { resume() }
        })
        listen()
    }

    override fun onStartCommand(i: Intent?, f: Int, s: Int): Int = START_STICKY

    override fun onDestroy() {
        running = false
        rec?.destroy(); tts.shutdown(); io.shutdownNow()
        super.onDestroy()
    }

    private fun resume() { busy = false; main.post { listen() } }

    private fun listen() {
        if (!running || busy) return
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    handle(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onError(e: Int) {
                    main.postDelayed({ listen() }, if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 300)
                }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)   // offline recognition when the language pack is installed
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName))
        }
    }

    private fun handle(text: String) {
        if (text.isBlank()) { listen(); return }
        val low = text.lowercase().trim(' ', '.', '!', ',')

        pending?.let { p ->                                   // approval gate
            pending = null
            if (yes.any { low == it || low.startsWith("$it ") }) {
                busy = true
                io.execute { try { actions.run(p.actions) } catch (_: Exception) {}; main.post { speak("Done.") } }
            } else speak("Cancelled.")
            return
        }
        if (awaitingCommand) { awaitingCommand = false; run(text); return }
        val m = wake.find(text)
        if (m == null) { listen(); return }
        val cmd = text.substring(m.range.last + 1).trim(' ', ',', '.', '!')
        if (cmd.isEmpty()) { awaitingCommand = true; speak("Yes?") } else run(cmd)
    }

    private fun risky(arr: JSONArray): Boolean {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("type")
            if (t == "call" || t == "sms" || (t == "global" && o.optString("action") == "lock")) return true
        }
        return false
    }

    private fun run(cmd: String) {
        busy = true
        io.execute {
            val local = Local.match(cmd)
            val plan = local ?: try {
                Brain.think(getSharedPreferences("ultron", MODE_PRIVATE), Redact.clean(cmd), history.toList())
            } catch (e: Exception) { Plan("Sorry, I couldn't reach my brain.", JSONArray()) }
            history.addLast(cmd to plan.say); if (history.size > 8) history.removeFirst()

            if (risky(plan.actions)) {
                pending = plan
                main.post { speak((plan.say.ifBlank { "I'm about to do something sensitive." }) + " Say yes to confirm.") }
            } else {
                try { actions.run(plan.actions) } catch (_: Exception) {}
                main.post { if (plan.say.isBlank()) resume() else speak(plan.say) }
            }
        }
    }

    private fun speak(t: String) {
        busy = true
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u")
    }
}
