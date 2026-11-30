package com.jarvis.app

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*
import java.util.*

class JarvisService : Service(), TextToSpeech.OnInitListener {
    private var rec: SpeechRecognizer? = null
    private lateinit var tts: TextToSpeech
    private lateinit var cmds: CommandHandler
    private lateinit var am: AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val history = mutableListOf<Pair<String, String>>()
    private var awaiting = false
    private var speaking = false
    private var alive = true
    private var mutedMusic = false
    private val wake = listOf("jarvis", "jarvish", "jervis", "jarwis", "जार्विस", "जारविस", "जर्विस")

    private fun mute() {
        try {
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_MUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_MUTE, 0)
            if (!mutedMusic && !am.isMusicActive) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                mutedMusic = true
            }
        } catch (e: Exception) {}
    }

    private fun unmute() {
        try {
            am.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, AudioManager.ADJUST_UNMUTE, 0)
            am.adjustStreamVolume(AudioManager.STREAM_SYSTEM, AudioManager.ADJUST_UNMUTE, 0)
            if (mutedMusic) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                mutedMusic = false
            }
        } catch (e: Exception) {}
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        am = getSystemService(AudioManager::class.java)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("jarvis", "Jarvis", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, "jarvis").setContentTitle("Jarvis sun raha hai")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        cmds = CommandHandler(this)
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        tts.language = Locale("hi", "IN")
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { speaking = false; listen() }
            @Deprecated("x") override fun onError(id: String?) { speaking = false; listen() }
        })
        speak("Jarvis taiyar hai.")
    }

    private fun speak(t: String) {
        speaking = true
        unmute()
        main.post { rec?.cancel() }
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u")
    }

    private fun listen(delay: Long = 300) {
        main.postDelayed({
            if (!alive || speaking) return@postDelayed
            if (rec == null) {
                rec = SpeechRecognizer.createSpeechRecognizer(this)
                rec?.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(r: Bundle?) {
                        val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (t.isNullOrBlank()) listen() else process(t)
                    }
                    override fun onError(e: Int) {
                        if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) rec?.cancel()
                        listen(600)
                    }
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(t: Int, p: Bundle?) {}
                })
            }
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            mute()
            rec?.startListening(i)
        }, delay)
    }

    private fun process(text: String) {
        val low = text.lowercase()
        if (awaiting) { awaiting = false; execute(text); return }
        val w = wake.firstOrNull { low.contains(it) }
        if (w == null) { listen(); return }
        val cmd = low.substringAfter(w).trim()
        if (cmd.isEmpty()) { awaiting = true; speak("Ji boliye.") } else execute(cmd)
    }

    private fun execute(cmd: String) {
        if (Regex("(band ho|stop jarvis|exit)").containsMatchIn(cmd.lowercase())) {
            alive = false; speak("Theek hai, bye."); main.postDelayed({ stopSelf() }, 2000); return
        }
        scope.launch {
            val reply = cmds.tryHandle(cmd) ?: run {
                history.add("user" to cmd)
                if (history.size > 11) { history.removeAt(0); history.removeAt(0) }
                val key = getSharedPreferences("jarvis", MODE_PRIVATE).getString("key", "") ?: ""
                val ans = ClaudeClient.ask(key, history)
                history.add("assistant" to ans); ans
            }
            speak(reply)
        }
    }

    override fun onDestroy() {
        alive = false; unmute(); scope.cancel(); rec?.destroy(); tts.shutdown(); super.onDestroy()
    }
}
