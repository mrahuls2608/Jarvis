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
 * screen off.
 *
 * - Always on: [CommandListener], offline, doesn't touch your music, knows only commands.
 * - For a name ("Who should I call?") or after "Jarvis", the phone's own recogniser listens
 *   once, because it's much better at names. Music ducks only for those few seconds.
 * - Every reply is spoken (through the car speakers, like navigation) and shown in the chat.
 *
 * Nothing it hears is saved.
 */
class DrivingService : Service(), TextToSpeech.OnInitListener {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var audio: AudioManager
    private val assistant get() = JarvisSession.assistant(this)
    private lateinit var commands: CommandListener
    private lateinit var bluetooth: BluetoothMic
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var oneShot: SpeechRecognizer? = null
    private var mode = Mode.STARTING
    private var stopping = false
    private var focusRequest: AudioFocusRequest? = null
    private val afterSpeech = mutableMapOf<String, Reply>()
    private var utteranceCounter = 0
    private var wasInCall = false
    private var modelReady = false
    private var modelFailed = false
    /** After "stop": ignore everything except "start", and keep no chat. */
    private var standby = false

    private enum class Mode { STARTING, COMMANDS, SPEAKING, ONE_SHOT, IN_CALL }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        bluetooth = BluetoothMic(audio)
        startInForeground()
        // Keep the CPU awake while driving mode is on, so listening carries on with the screen off.
        wakeLock = getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "jarvis:driving")
            .apply { setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L) }
        isRunning = true
        JarvisSession.setState(JarvisState.THINKING)
        commands = CommandListener(this,
            onCommand = { text -> handler.post { onCommandHeard(text) } },
            onLevel = { v -> JarvisSession.level(v); Diag.level(v) },
            onPartial = { text -> JarvisSession.live(text) },
            onProblem = { msg -> handler.post { reportProblem(msg) } },
            onNotACommand = { handler.post { if (!standby && mode == Mode.COMMANDS) JarvisSession.hint("I heard you, but that's not a command I know. Say \"help\".") } })
        JarvisSession.wakeWord(this) // load your wake word
        // The offline listener loads in the background. It's used while music plays (it never
        // pauses your music) or always if you turn it on; otherwise the phone's recogniser.
        commands.prepare(
            onReady = {
                modelReady = true; Diag.model = "Ready"
                builtForWake = CommandParser.wakeWord
                if (wantOffline() && mode != Mode.SPEAKING && mode != Mode.IN_CALL) listenForCommands()
            },
            onFailed = {
                modelFailed = true; Diag.model = "Failed: $it"
                if (waitingForModel) { waitingForModel = false; listenForCommands() }
                if (JarvisSession.useOfflineListener(this)) {
                    reportProblem("Offline listening isn't working on this phone ($it), so I'll use the phone's recogniser.")
                }
            })
        handler.post { maybeGreet() }
        // Google's voice engine starts speaking much faster than most phone makers' engines.
        val google = "com.google.android.tts"
        val hasGoogle = runCatching { packageManager.getPackageInfo(google, 0) }.isSuccess
        tts = if (hasGoogle) TextToSpeech(this, this, google) else TextToSpeech(this, this)
        if (JarvisSession.useBluetoothMic(this)) bluetooth.connect()
        handler.postDelayed(watchdog, 2000)
        // Full version: say who messaged you (not the message itself until you ask).
        JarvisNotificationListener.onNewMessage = { sentence -> handler.post { announceMessage(sentence) } }
    }

    private fun announceMessage(sentence: String) {
        if (stopping || standby || inCall()) return
        val who = sentence.substringBefore(":")
        if (mode == Mode.COMMANDS) {
            say(Reply("New $who. Say read messages to hear it."))
        } else JarvisSession.hint("New $who. Say “read messages”.")
    }

    /** Debug builds only (the emulator check); your installed app never logs what it hears. */
    private fun dbg(msg: String) {
        if (BuildConfig.DEBUG) android.util.Log.i("JarvisDbg", msg)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        dbg("onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_STOP -> {
                JarvisSession.add(false, "Driving mode off. Drive safe.")
                stopSelf()
            }
            ACTION_TEXT -> intent.getStringExtra(EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { onTyped(it) }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        dbg("onDestroy")
        stopping = true
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        JarvisNotificationListener.onNewMessage = null
        JarvisNotificationListener.forgetMessages()
        commands.destroy()
        runCatching { wakeLock?.release() }
        wakeLock = null
        oneShot?.destroy()
        oneShot = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        releaseFocus()
        bluetooth.disconnect()
        afterSpeech.clear()
        JarvisSession.level(0f)
        JarvisSession.live("")
        JarvisSession.recording = true
        JarvisSession.setState(JarvisState.OFF)
        super.onDestroy()
    }

    // ---------- Start-up ----------

    private var greeted = false
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    private fun screenOn() = getSystemService(android.os.PowerManager::class.java).isInteractive

    private fun online(): Boolean {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
    /** True while the offline listener (not the phone's recogniser) is the one listening. */
    private var offlineActive = false

    /** Offline listener if it's ready and either you chose it or music is playing. */
    private fun wantOffline() = modelReady &&
        (JarvisSession.useOfflineListener(this) || musicPlaying || !screenOn() || !online())

    /**
     * Music is (or was just) playing. Sticky on purpose: the phone's recogniser pauses music while
     * it listens, so "is music playing right now" would flip back and forth and cause the
     * play-pause-play loop. Cleared only once the offline listener sees ~6 s without music.
     */
    private var musicPlaying = false
    private var quietTicks = 0
    private var builtForWake = CommandParser.wakeWord
    private var idleTicks = 0
    private var musicOffTicks = 0
    private var ttsInitDone = false

    /**
     * Starts listening the moment the listener is ready: a short beep instead of a spoken
     * greeting, so there's no wait for the voice engine.
     */
    private fun maybeGreet() {
        if (greeted || stopping) return
        greeted = true
        JarvisSession.add(false, "Driving mode on. I'm listening.")
        beep()
        listenForCommands()
    }

    private fun beep() {
        try {
            val tone = android.media.ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 150)
            handler.postDelayed({ tone.release() }, 400)
        } catch (e: Exception) {
        }
    }

    override fun onInit(status: Int) {
        val engine = tts
        ttsInitDone = true
        if (status != TextToSpeech.SUCCESS || engine == null) {
            Diag.voice = "Failed to start (status $status)"
            reportProblem("The phone's voice engine didn't start, so I can't speak. Install \"Speech Services by Google\" from the Play Store.")
            JarvisSession.voiceMissing = true
            JarvisSession.add(false, "I can't speak yet: this phone has no voice engine. Tap \"Install voice\" in Finish setup.")
            maybeGreet()
            return
        }
        val preferred = listOf(Locale("en", "IN"), Locale.US, Locale.UK, Locale.ENGLISH)
        val locale = preferred.firstOrNull { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }
        if (locale == null) {
            JarvisSession.voiceMissing = true
            JarvisSession.add(false, "The voice engine has no English voice. Tap \"Install voice\" in Finish setup.")
        } else {
            engine.language = locale
            // Use a voice that is already on the phone: network voices can take a minute to start.
            try {
                engine.voices?.filter {
                    it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                        !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
                }?.sortedWith(compareBy({ it.locale.country != locale.country }, { it.quality < 300 }))
                    ?.firstOrNull()?.let { engine.voice = it }
            } catch (e: Exception) {
            }
            JarvisSession.voiceMissing = false
        }
        Diag.voice = "Ready: ${engine.defaultEngine}, " + (runCatching { engine.voice?.name }.getOrNull() ?: "default voice") +
            (if (locale == null) " — NO English voice" else "")
        engine.setSpeechRate(1.15f)
        // Same channel as Google Maps directions: goes to the car speakers and ducks the music.
        engine.setAudioAttributes(speechAttributes)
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
        ttsReady = locale != null
        maybeGreet()
    }

    private val handsFreeAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun currentSpeechAttributes() = if (bluetooth.active) handsFreeAttributes else speechAttributes

    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    // ---------- Speaking ----------

    /** Shows the reply in the chat and speaks it. */
    private fun say(reply: Reply) {
        reply.speech?.let { JarvisSession.add(false, it) }
        speak(reply)
    }

    private fun speak(reply: Reply) {
        val text = reply.speech
        if (text != null) Diag.lastSpoken = if (tts == null || !ttsReady) "“$text” (NOT spoken: voice engine not ready)" else "“$text”"
        val engine = tts
        if (text == null || engine == null || !ttsReady) {
            afterReply(reply)
            return
        }
        mode = Mode.SPEAKING
        commands.pause()
        cancelOneShot()
        JarvisSession.setState(JarvisState.SPEAKING)
        // With the Bluetooth mic on, the car is in hands-free mode: speak on that channel.
        engine.setAudioAttributes(currentSpeechAttributes())
        requestFocus()
        val id = "u${utteranceCounter++}"
        afterSpeech[id] = reply
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        if (result != TextToSpeech.SUCCESS) {
            finishedSpeaking(id)
            return
        }
        // Safety net: if the voice engine never says it finished, carry on anyway.
        handler.postDelayed({ finishedSpeaking(id) }, 2500L + text.length * 90L)
    }

    private fun finishedSpeaking(id: String) {
        val reply = afterSpeech.remove(id) ?: return
        // Done speaking: leave Speaking mode, or listening would never start again.
        if (mode == Mode.SPEAKING) mode = Mode.COMMANDS
        releaseFocus()
        afterReply(reply)
    }

    private fun afterReply(reply: Reply) {
        if (stopping) return
        when (reply.standby) {
            true -> {
                standby = true
                JarvisSession.clear()          // forget the conversation
                JarvisSession.recording = false
            }
            false -> {
                standby = false
                JarvisSession.recording = true
            }
            null -> {}
        }
        reply.afterSpeech?.invoke()
        if (reply.stopDrivingMode) {
            stopSelf()
            return
        }
        // After "Yes?" the offline listener is enough (it knows every command). The phone's
        // recogniser is only needed for a contact name or a new wake word.
        val listen = if (reply.listen == Listen.ANYTHING && modelReady && !assistant.isWaitingForWakeWord && JarvisSession.askAi == null) Listen.COMMANDS else reply.listen
        when (listen) {
            Listen.COMMANDS -> handler.postDelayed({ listenForCommands() }, if (reply.afterSpeech != null) 2500 else 50)
            else -> handler.postDelayed({ listenOnce(listen) }, 50)
        }
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(currentSpeechAttributes())
            .build()
        focusRequest = req
        audio.requestAudioFocus(req)
    }

    private fun releaseFocus() {
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    // ---------- Listening ----------

    private var waitingForModel = false
    private val startedAt = android.os.SystemClock.uptimeMillis()

    private fun listenForCommands() {
        if (stopping || mode == Mode.SPEAKING) return
        // Just started and the offline listener is still loading: wait for it (up to 8 s)
        // instead of starting the phone's recogniser, which then fights it for the mic.
        if (!modelReady && !modelFailed && JarvisSession.useOfflineListener(this) &&
            android.os.SystemClock.uptimeMillis() - startedAt < 8000
        ) {
            waitingForModel = true
            Diag.listener = "Waiting for the offline listener to load…"
            mode = Mode.COMMANDS
            JarvisSession.setState(JarvisState.THINKING)
            handler.removeCallbacks(retryListen)
            handler.postDelayed(retryListen, 500)
            return
        }
        waitingForModel = false
        if (inCall()) {
            enterCall()
            return
        }
        if (audio.isMusicActive) musicPlaying = true
        if (musicPlaying && modelFailed && !JarvisSession.useOfflineListener(this)) {
            reportProblem("The offline listener isn't available on this phone, so music may pause briefly while I listen.")
        }
        if (!wantOffline()) {
            // The phone's recogniser, in a loop.
            offlineActive = false
            listenOnce(Listen.COMMANDS)
            return
        }
        cancelOneShot()
        offlineActive = true
        Diag.listener = "Offline listener (works with screen off, no internet)"
        mode = Mode.COMMANDS
        JarvisSession.setState(if (standby) JarvisState.STANDBY else JarvisState.LISTENING)
        updateNotification(when {
            standby -> "Sleeping. Say “${JarvisSession.wakeWord(this).replaceFirstChar { it.uppercase() }} wake up” to wake me"
            assistant.isWaitingForSim -> "Waiting for SIM 1 or SIM 2"
            else -> "Listening"
        })
        commands.start()
    }

    /** While asleep: "start", "wake up", or your own wake word wakes Jarvis. */
    private fun wakesUp(text: String): Boolean {
        val c = CommandParser.parse(text)
        return c == Command.Resume || c == Command.Wake || CommandParser.wakesUp(text)
    }

    /** Heard by the offline listener. */
    private fun onCommandHeard(text: String) {
        dbg("offline heard: $text (mode=$mode standby=$standby)")
        Diag.lastHeard = "“$text” (offline listener)"
        if (mode != Mode.COMMANDS && mode != Mode.IN_CALL) return
        if (standby) {
            // Only "start" counts; everything else is dropped on the spot.
            if (wakesUp(text)) run(Command.Resume)
            return
        }
        // "Only when I say Jarvis": ignore anything not addressed to Jarvis, except the answer
        // to a question Jarvis just asked (SIM 1 / SIM 2 / cancel).
        val addressed = CommandParser.isAddressed(text)
        val answering = assistant.isWaitingForSim || assistant.isWaitingForChoice
        if (JarvisSession.wakeWordOnly(this) && !addressed && !answering) return
        val understood = assistant.understand(listOf(text)) ?: run {
            val again = assistant.notUnderstood()
            if (again != null) say(again) else if (addressed) askAi(text)
            return
        }
        JarvisSession.add(true, understood.first.replaceFirstChar { it.uppercase() })
        run(understood.second)
    }

    private var preferOffline = true
    private var lastPartial = ""
    private val problemsShown = mutableSetOf<String>()

    /** Shows a problem once in the chat (not spoken), so it's visible why Jarvis can't hear. */
    private fun reportProblemDbg(m: String) = dbg("problem: $m")

    private fun reportProblem(msg: String) {
        reportProblemDbg(msg)
        Diag.problem(this, msg)
        if (problemsShown.add(msg)) JarvisSession.add(false, "⚠️ $msg")
        JarvisSession.hint("⚠️ $msg")
    }

    private fun recognizerError(code: Int) = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "microphone error"
        SpeechRecognizer.ERROR_CLIENT -> "client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "no microphone permission"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "needs internet"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "busy, another app is using it"
        SpeechRecognizer.ERROR_SERVER -> "server error"
        12, 13 -> "English offline speech not downloaded"
        else -> "error $code"
    }

    /** One accurate listen with the phone's recogniser: a name, a choice, or anything after "Jarvis". */
    private fun listenOnce(kind: Listen) {
        if (stopping) return
        // Names and free answers: the phone's recogniser is best, but it can't run with the
        // screen off and needs offline English without internet. Then use the offline one.
        if (kind != Listen.COMMANDS && modelReady && !online() && offlineEnglishMissing) {
            listenFree(kind)
            return
        }
        preferOffline = !online()
        Diag.listener = "Phone's recogniser" + (if (preferOffline) " (offline)" else " (online)") +
            (if (kind == Listen.COMMANDS) "" else ", for a " + kind.name.lowercase())
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            say(Reply("I need the Google app for that. Please install or enable it."))
            return
        }
        mode = Mode.ONE_SHOT
        oneShotKind = kind
        commands.release() // free the microphone
        JarvisSession.setState(JarvisState.HEARING)
        updateNotification("Listening…")
        val rec = SpeechRecognizer.createSpeechRecognizer(this)
        oneShot = rec
        lastPartial = ""
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                heard.firstOrNull()?.let { JarvisSession.live(it) }
                cancelOneShot()
                handler.post { onOneShotResult(kind, heard) }
            }

            override fun onError(error: Int) {
                cancelOneShot()
                handler.post {
                    val offlineMissing = (error == 12 || error == 13) && preferOffline
                    // Recogniser hiccups (disconnected / busy): just try again, no warning.
                    val transient = error == 11 || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                        error == SpeechRecognizer.ERROR_CLIENT
                    // Offline English not downloaded: quietly switch to normal recognition and retry.
                    if (offlineMissing) { offlineEnglishMissing = true; preferOffline = false }
                    // No internet and no offline English, or anything else went wrong while
                    // waiting for a name: fall back to the offline listener instead of giving up.
                    if (kind != Listen.COMMANDS && modelReady && !transient &&
                        (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_SERVER || error == SpeechRecognizer.ERROR_AUDIO ||
                            error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || (offlineMissing && !online()) ||
                            !screenOn())
                    ) {
                        listenFree(kind)
                        return@post
                    }
                    if (!offlineMissing && !transient && error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        reportProblem("The phone's speech recogniser failed (${recognizerError(error)}).")
                    }
                    if (offlineMissing) {
                        listenOnce(kind)
                    } else if (kind == Listen.COMMANDS) {
                        handler.postDelayed({ listenForCommands() }, if (transient) 400 else 50)
                    } else {
                        say(Reply("Sorry, I didn't catch that."))
                    }
                }
            }

            override fun onRmsChanged(rmsdB: Float) = JarvisSession.level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onEndOfSpeech() {
                JarvisSession.level(0f)
                JarvisSession.setState(JarvisState.THINKING)
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() { JarvisSession.live("…") }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                val heard = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val first = heard.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
                JarvisSession.live(first)
                // Act early only when the words have stayed the same for a moment (you've
                // finished), so a pause mid-sentence doesn't cut you off.
                if (kind != Listen.COMMANDS || standby) return
                lastPartial = first
                handler.removeCallbacks(earlyAct)
                if (CommandParser.canActEarly(first) && assistant.understand(listOf(first)) != null) {
                    earlyWords = first
                    handler.postDelayed(earlyAct, 900)
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            // Always English, whatever the phone's language is (otherwise words come back in another script).
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        handler.postDelayed({
            if (oneShot !== rec) return@postDelayed
            try {
                rec.startListening(intent)
            } catch (e: Exception) {
                cancelOneShot()
                listenForCommands()
            }
        }, 250)
    }

    private fun onOneShotResult(kind: Listen, heard: List<String>) {
        dbg("recogniser heard: $heard kind=$kind")
        Diag.lastHeard = heard.firstOrNull()?.let { "“$it” (phone's recogniser)" } ?: "nothing (phone's recogniser)"
        if (stopping) return
        if (standby) {
            if (heard.any { wakesUp(it) }) run(Command.Resume) else listenForCommands()
            return
        }
        if (heard.isEmpty()) {
            if (kind == Listen.COMMANDS) listenForCommands() else say(Reply("Sorry, I didn't catch that."))
            return
        }
        val understood = when (kind) {
            Listen.NAME -> {
                // A bare name is a call; "cancel" etc. still work.
                assistant.understand(heard)?.takeIf { it.second !is Command.ChooseSim }
                    ?: (heard.first() to Command.Call(CommandParser.nameFrom(heard.first()).ifEmpty { heard.first() }))
            }
            Listen.PLACE -> {
                // "Where to?": whatever you say is the place (unless it's "cancel").
                assistant.understand(heard)?.takeIf { it.second == Command.Cancel || it.second is Command.Navigate }
                    ?: (heard.first() to Command.Navigate(CommandParser.placeFrom(heard.first()).ifEmpty { heard.first() }))
            }
            else -> assistant.understand(heard)
        }
        if (understood == null) {
            assistant.notUnderstood()?.let { again ->
                JarvisSession.add(true, heard.first())
                say(again)
                return
            }
            if (kind == Listen.ANYTHING && askAi(heard.first())) return
            if (kind == Listen.COMMANDS && CommandParser.isAddressed(heard.first()) && askAi(heard.first())) return
            if (kind == Listen.COMMANDS) {
                val said = heard.first()
                if (said.trim().split(Regex("\\s+")).size <= 6 && !JarvisSession.wakeWordOnly(this)) {
                    JarvisSession.add(true, said)
                    say(Reply("Sorry, I heard $said. That's not a command I know."))
                } else {
                    JarvisSession.hint("I heard \"$said\", but that's not a command.")
                    listenForCommands()
                }
            } else say(Reply("Sorry, I didn't catch that. Say help to hear what I can do."))
            return
        }
        JarvisSession.add(true, understood.first.replaceFirstChar { it.uppercase() })
        run(understood.second)
    }

    private val retryListen = Runnable { listenForCommands() }
    private var offlineEnglishMissing = false
    private var oneShotKind = Listen.COMMANDS

    /** Offline, any words: for a name / choice when the phone's recogniser can't be used. */
    private fun listenFree(kind: Listen) {
        cancelOneShot()
        mode = Mode.ONE_SHOT
        offlineActive = true
        JarvisSession.setState(JarvisState.HEARING)
        updateNotification("Listening…")
        Diag.listener = "Offline listener, any words (for a " + kind.name.lowercase() + ")"
        val timeout = Runnable { commands.cancelFree() }
        commands.listenFreeOnce { text ->
            handler.post {
                handler.removeCallbacks(timeout)
                if (mode != Mode.ONE_SHOT) return@post
                if (text.isNotBlank()) JarvisSession.live(text)
                onOneShotResult(kind, if (text.isBlank()) emptyList() else listOf(text))
            }
        }
        handler.postDelayed(timeout, 7000)
    }

    private var earlyWords = ""
    private val earlyAct = Runnable {
        if (oneShot != null && mode == Mode.ONE_SHOT && !standby && earlyWords == lastPartial) {
            val w = earlyWords
            cancelOneShot()
            onOneShotResult(Listen.COMMANDS, listOf(w))
        }
    }

    private fun cancelOneShot() {
        handler.removeCallbacks(earlyAct)
        oneShot?.let {
            it.cancel()
            it.destroy()
        }
        oneShot = null
    }

    /** Typed in the chat while driving mode is on: same as saying it. */
    private fun onTyped(text: String) {
        if (standby && !wakesUp(text)) {
            run(Command.Resume)
            return
        }
        val understood = assistant.understand(listOf(text))
        if (understood == null) {
            if (askAi(text, typed = true)) return
            JarvisSession.add(true, text)
            say(Reply("I didn't get that. Say help to hear what I can do."))
            return
        }
        JarvisSession.add(true, text)
        run(understood.second)
    }

    /**
     * A question with no command for it goes to the AI, if the React Native app turned it on.
     * Returns false when AI is off (the caller says "not a command" as before).
     */
    private fun askAi(raw: String, typed: Boolean = false): Boolean {
        val ai = JarvisSession.askAi ?: return false
        val question = CommandParser.normalize(raw).ifEmpty { return false }
        if (question.split(" ").size < 2) return false
        if (!typed) JarvisSession.add(true, raw.trim().replaceFirstChar { it.uppercase() })
        else JarvisSession.add(true, raw.trim())
        JarvisSession.setState(JarvisState.THINKING)
        Diag.lastAction = "AI question"
        ai(question) { answer ->
            handler.post {
                if (!isRunning) return@post
                say(Reply(answer?.takeIf { it.isNotBlank() } ?: "Sorry, I couldn't get an answer right now."))
            }
        }
        return true
    }

    private fun run(command: Command) {
        dbg("run $command")
        if (command == Command.Play || command == Command.NextSong || command == Command.PreviousSong) musicPlaying = true
        JarvisSession.setState(JarvisState.THINKING)
        val reply = try {
            assistant.execute(command)
        } catch (e: Exception) {
            Reply("Sorry, that didn't work.")
        } ?: Reply(null)
        say(reply)
    }

    // ---------- Phone calls ----------

    /** A real phone call (not Jarvis's own hands-free mode for the Bluetooth mic). */
    private fun inCall() = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_RINGTONE ||
        (audio.mode == AudioManager.MODE_IN_COMMUNICATION && !bluetooth.active)

    private fun enterCall() {
        if (mode != Mode.IN_CALL) {
            mode = Mode.IN_CALL
            JarvisSession.setState(JarvisState.IN_CALL)
            updateNotification("On a call")
        }
        // Keep listening if the phone allows it: "volume up" then changes the call volume.
        commands.start()
    }

    /** Every 2 s: notices calls starting/ending, and restarts listening if it ever stopped. */
    private val watchdog: Runnable = object : Runnable {
        override fun run() {
            if (stopping) return
            val call = inCall()
            if (call && !wasInCall) {
                // Loud and clear in the car: start every call at full call volume.
                audio.setStreamVolume(
                    AudioManager.STREAM_VOICE_CALL, audio.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0
                )
                if (mode == Mode.COMMANDS) enterCall()
            }
            if (!call && wasInCall && mode == Mode.IN_CALL) listenForCommands()
            wasInCall = call
            // Bluetooth mic: follow the setting, pick up a car/earphones that connect later,
            // and take the mic back after a phone call. Restart listening on the new mic.
            if (!call) {
                val changed = if (JarvisSession.useBluetoothMic(this@DrivingService)) bluetooth.connect()
                    else { val was = bluetooth.active; bluetooth.disconnect(); was }
                if (changed && mode == Mode.COMMANDS) commands.release()
            }
            if ((mode == Mode.COMMANDS || mode == Mode.IN_CALL) && offlineActive) commands.start()
            // Phone recogniser: if nothing is listening and Jarvis isn't talking, start listening again.
            if (!offlineActive && greeted && !call && oneShot == null && mode != Mode.SPEAKING) {
                if (++idleTicks >= 2) { idleTicks = 0; listenForCommands() }
            } else idleTicks = 0
            // Wake word changed: teach the offline listener the new one.
            if (modelReady && CommandParser.wakeWord != builtForWake) {
                builtForWake = CommandParser.wakeWord
                commands.rebuild()
                if (offlineActive && mode == Mode.COMMANDS) commands.start()
            }
            if (audio.isMusicActive) { musicPlaying = true; quietTicks = 0 }
            else if (offlineActive && ++quietTicks >= 3) musicPlaying = false
            // Music stopped and you didn't choose offline: go back to the (more accurate) phone recogniser.
            if (offlineActive && mode == Mode.COMMANDS && !call && !wantOffline()) {
                if (++musicOffTicks >= 2) { musicOffTicks = 0; commands.release(); listenForCommands() }
            } else musicOffTicks = 0
            // Screen turned off or internet lost while the phone's recogniser listens for
            // commands: switch to the offline listener, which keeps working.
            if (!offlineActive && mode == Mode.ONE_SHOT && oneShotKind == Listen.COMMANDS && !call && wantOffline()) {
                cancelOneShot(); listenForCommands()
            }
            if (mode == Mode.SPEAKING && afterSpeech.isEmpty()) mode = Mode.COMMANDS
            handler.postDelayed(this, 2000)
        }
    }

    // ---------- Notification ----------

    private fun buildNotification(status: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, (packageManager.getLaunchIntentForPackage(packageName) ?: Intent()), PendingIntent.FLAG_IMMUTABLE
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
        const val ACTION_TEXT = "com.jarvis.drive.TEXT"
        const val EXTRA_TEXT = "text"
        private const val CHANNEL_ID = "driving"
        private const val NOTIFICATION_ID = 1

        @Volatile var isRunning = false
            private set
    }
}
