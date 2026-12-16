package com.jarvis.drive

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Driving mode. Runs in the foreground (with a notification) so it keeps listening with the
 * screen off. Loop: listen -> understand -> act/speak -> listen again.
 * What it hears is never saved: the last few lines are kept in memory only, for the screen.
 */
class DrivingService : Service(), RecognitionListener, TextToSpeech.OnInitListener {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private lateinit var assistant: Assistant
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var speaking = false
    private var stopping = false
    private var focusRequest: AudioFocusRequest? = null
    private val afterSpeech = mutableMapOf<String, Reply>()
    private var utteranceCounter = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        assistant = Assistant(AndroidPhone(this), AndroidMedia(this), AndroidNavigation(this))
        startInForeground()
        isRunning = true
        post("Driving mode starting…")
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopping = true
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        releaseFocus()
        afterSpeech.clear()
        post("Driving mode off")
        super.onDestroy()
    }

    // ---------- Voice output ----------

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            post("Text-to-speech isn't available on this phone")
            scheduleListen(0)
            return
        }
        engine.language = Locale.getDefault().takeIf {
            engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE
        } ?: Locale.ENGLISH
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) {
                handler.post { finishedSpeaking(utteranceId) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) {
                handler.post { finishedSpeaking(utteranceId) }
            }

            override fun onError(utteranceId: String, errorCode: Int) {
                handler.post { finishedSpeaking(utteranceId) }
            }
        })
        ttsReady = true
        speak(Reply("Driving mode on. I'm listening."))
    }

    private fun speak(reply: Reply) {
        val text = reply.speech
        post("Jarvis: ${text ?: "(done)"}")
        val engine = tts
        if (text == null || engine == null || !ttsReady) {
            afterReply(reply)
            return
        }
        stopListening()
        speaking = true
        requestFocus()
        val id = "u${utteranceCounter++}"
        afterSpeech[id] = reply
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
    }

    private fun finishedSpeaking(id: String) {
        val reply = afterSpeech.remove(id) ?: return
        speaking = false
        releaseFocus()
        afterReply(reply)
    }

    private fun afterReply(reply: Reply) {
        reply.afterSpeech?.invoke()
        if (reply.stopDrivingMode) {
            stopSelf()
            return
        }
        // After placing a call, give the phone a moment to switch into the call.
        scheduleListen(if (reply.afterSpeech != null) 3000 else 250)
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            ).build()
        focusRequest = req
        audio.requestAudioFocus(req)
    }

    private fun releaseFocus() {
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    // ---------- Voice input ----------

    private fun scheduleListen(delayMs: Long) {
        handler.removeCallbacks(listenRunnable)
        handler.postDelayed(listenRunnable, delayMs)
    }

    private val listenRunnable = Runnable { startListening() }

    private fun inCall() = audio.mode == AudioManager.MODE_IN_CALL ||
        audio.mode == AudioManager.MODE_IN_COMMUNICATION || audio.mode == AudioManager.MODE_RINGTONE

    private fun startListening() {
        if (stopping || speaking || listening) return
        if (inCall()) {
            // The microphone belongs to the phone call; try again when it ends.
            updateNotification("Paused during call")
            scheduleListen(2000)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            post("Speech recognition isn't available. Install or enable the Google app.")
            scheduleListen(10_000)
            return
        }
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        listening = true
        updateNotification(if (assistant.isWaitingForSim) "Waiting for SIM 1 or SIM 2" else "Listening")
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            listening = false
            resetRecognizer()
            scheduleListen(1000)
        }
    }

    private fun stopListening() {
        handler.removeCallbacks(listenRunnable)
        if (listening) {
            recognizer?.cancel()
            listening = false
        }
    }

    private fun resetRecognizer() {
        recognizer?.destroy()
        recognizer = null
    }

    override fun onResults(results: Bundle?) {
        listening = false
        val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
        if (heard.isNotEmpty()) post("You: ${heard.first()}")
        val reply = try {
            assistant.handle(heard)
        } catch (e: Exception) {
            Reply("Sorry, that didn't work.")
        }
        if (reply == null) scheduleListen(100) else speak(reply)
    }

    override fun onError(error: Int) {
        listening = false
        when (error) {
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                post("Microphone permission is missing. Open Jarvis to allow it.")
                stopSelf()
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                resetRecognizer(); scheduleListen(800)
            }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> {
                resetRecognizer(); scheduleListen(2000)
            }
            else -> scheduleListen(150) // silence / no match: just listen again
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    // ---------- Notification ----------

    private fun buildNotification(status: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, DrivingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle("Jarvis driving mode")
            .setContentText(status)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Driving mode", NotificationManager.IMPORTANCE_LOW)
        )
        val n = buildNotification("Starting")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private var lastStatus = ""
    private fun updateNotification(status: String) {
        if (status == lastStatus || stopping) return
        lastStatus = status
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(status))
    }

    companion object {
        const val ACTION_STOP = "com.jarvis.drive.STOP"
        private const val CHANNEL_ID = "driving"
        private const val NOTIFICATION_ID = 1

        @Volatile var isRunning = false
            private set

        /** The screen shows the last few lines. Memory only; gone when the app closes. */
        val recentLines = ArrayDeque<String>()
        var onUpdate: (() -> Unit)? = null

        private fun post(line: String) {
            Handler(Looper.getMainLooper()).post {
                recentLines.addLast(line)
                while (recentLines.size > 8) recentLines.removeFirst()
                onUpdate?.invoke()
            }
        }
    }
}
