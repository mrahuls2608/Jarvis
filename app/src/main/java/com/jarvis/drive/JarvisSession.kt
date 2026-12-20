package com.jarvis.drive

import android.content.Context
import android.os.Handler
import android.os.Looper

data class ChatMessage(val fromUser: Boolean, val text: String, val time: Long = System.currentTimeMillis())

enum class JarvisState { OFF, STANDBY, LISTENING, HEARING, THINKING, SPEAKING, IN_CALL }

/**
 * The one conversation shared by the voice service and the chat screen.
 * Lives in memory only: closing the app wipes it. Nothing is ever written to storage.
 */
object JarvisSession {

    private val main = Handler(Looper.getMainLooper())
    private var assistant: Assistant? = null

    val messages = ArrayList<ChatMessage>()
    var state = JarvisState.OFF
        private set

    /** The phone has no usable text-to-speech voice (setup card offers to install one). */
    @Volatile var voiceMissing = false

    /**
     * Smarter answers, set only by the React Native app when you turn on "AI answers".
     * Gets a question Jarvis has no command for; calls back with the spoken answer (null = failed).
     * Null (the plain Jarvis app) = no AI: nothing you say leaves the phone.
     */
    @Volatile var askAi: ((question: String, answer: (String?) -> Unit) -> Unit)? = null

    /** Jarvis's screen is showing (Android lets it open Maps only then). */
    @Volatile var appVisible = false

    /**
     * "Only when I say Jarvis": ignore everything that doesn't start with "Jarvis".
     * This on/off switch is the one thing Jarvis remembers (it's a setting, not your data).
     */
    fun wakeWordOnly(context: Context): Boolean =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("wake_word_only", false)

    /** Listen through a Bluetooth mic when one is connected (setting; on by default: works with the screen off and without internet). */
    fun useBluetoothMic(context: Context): Boolean =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("bluetooth_mic", false)

    fun setUseBluetoothMic(context: Context, on: Boolean) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("bluetooth_mic", on).apply()
        onChange?.invoke()
    }

    /** Use the built-in offline listener instead of the phone's recogniser (setting; on by default: works with the screen off and without internet). */
    fun useOfflineListener(context: Context): Boolean =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("offline_listener_v2", true)

    fun setUseOfflineListener(context: Context, on: Boolean) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("offline_listener_v2", on).apply()
        onChange?.invoke()
    }

    /** Your wake word (a setting; "jarvis" by default). Also loads it into the parser. */
    fun wakeWord(context: Context): String =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("wake_word", "jarvis")!!
            .also { CommandParser.wakeWord = it }

    fun setWakeWord(context: Context, phrase: String) {
        CommandParser.wakeWord = phrase
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("wake_word", CommandParser.wakeWord).apply()
        onMain { onChange?.invoke() }
    }

    fun setWakeWordOnly(context: Context, on: Boolean) {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("wake_word_only", on).apply()
        onChange?.invoke()
    }

    /** Chat or state changed: redraw. */
    var onChange: (() -> Unit)? = null
    /** Microphone loudness 0..1, ~10 times a second, for the orb. */
    var onLevel: ((Float) -> Unit)? = null

    fun assistant(context: Context): Assistant = assistant ?: context.applicationContext.let { app ->
        Assistant(
            AndroidPhone(app),
            AndroidMedia(app),
            AndroidNavigation(app),
            onWakeWordChange = { setWakeWord(app, it) },
            inbox = AndroidInbox(app),
            agenda = AndroidAgenda(app),
            places = AndroidPlaces(app),
        )
    }.also { assistant = it }

    fun setState(s: JarvisState) = onMain {
        if (state != s) {
            state = s
            onChange?.invoke()
        }
    }

    fun level(v: Float) = onMain { onLevel?.invoke(v) }

    /** Your words as Jarvis hears them, live (shown under the wave; never saved). */
    @Volatile var liveText: String = ""
        private set

    fun live(text: String) {
        if (text == liveText) return
        liveText = text
        onMain { onChange?.invoke() }
    }

    /** A short note shown under the face for a few seconds (not saved, not in the chat). */
    @Volatile var hintText: String? = null
        private set
    @Volatile private var hintUntil = 0L

    fun hint(text: String) {
        hintText = text
        hintUntil = android.os.SystemClock.uptimeMillis() + 5000
        onMain { onChange?.invoke() }
    }

    fun currentHint(): String? = if (android.os.SystemClock.uptimeMillis() < hintUntil) hintText else null

    /** False after "stop": nothing is added to the chat until "start". */
    @Volatile var recording = true

    fun add(fromUser: Boolean, text: String) = onMain {
        if (!recording) return@onMain
        messages += ChatMessage(fromUser, text)
        while (messages.size > 60) messages.removeAt(0)
        onChange?.invoke()
    }

    fun clear() = onMain {
        messages.clear()
        onChange?.invoke()
    }

    /** Text for the chat when a command does its job silently (music controls). */
    fun describe(command: Command): String? = when (command) {
        Command.NextSong -> "⏭  Skipped to the next song"
        Command.PreviousSong -> "⏮  Back to the previous song"
        Command.Pause -> "⏸  Music paused"
        Command.Play -> "▶  Music playing"
        Command.VolumeUp -> "🔊  Volume up"
        Command.VolumeDown -> "🔉  Volume down"
        else -> null
    }

    /**
     * Runs typed text (or a tapped shortcut) when the voice service is off.
     * Replies appear in the chat instead of being spoken.
     */
    fun runTyped(context: Context, text: String) {
        add(true, text)
        val a = assistant(context)
        val understood = a.understand(listOf(text))
        if (understood == null) {
            add(false, "I didn't get that. Try \"next song\", \"call Mom\", \"what's the time\" or \"help\".")
            return
        }
        val reply = a.execute(understood.second)
        val shown = reply?.speech ?: describe(understood.second)
        if (shown != null) add(false, shown)
        reply?.afterSpeech?.invoke()
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }
}

/**
 * What's going on inside Jarvis, for the Status screen (tap the version number).
 * Only technical states and warning messages — never what you said, except the last few
 * words heard, which live in memory only.
 */
object Diag {
    @Volatile var listener = "Not started"
    @Volatile var model = "Loading…"
    @Volatile var voice = "Not started"
    @Volatile var lastHeard = "—"
    @Volatile var lastSpoken = "—"
    @Volatile var lastAction = "—"
    @Volatile private var peak = 0f
    @Volatile private var peakAt = 0L

    fun level(v: Float) {
        val now = android.os.SystemClock.uptimeMillis()
        if (v >= peak || now - peakAt > 10_000) { peak = v; peakAt = now }
    }

    /** Loudest sound in the last 10 seconds, as a word. */
    fun micLevel(): String {
        val p = if (android.os.SystemClock.uptimeMillis() - peakAt > 10_000) 0f else peak
        return when {
            p <= 0.001f -> "silent (nothing reaching Jarvis)"
            p < 0.08f -> "very quiet"
            p < 0.3f -> "hearing sound"
            else -> "hearing you clearly"
        } + " (${(p * 100).toInt()}%)"
    }

    private fun prefs(c: Context) = c.getSharedPreferences("diag", Context.MODE_PRIVATE)

    /** Keeps the last 15 warnings, with the time, until you clear them. */
    fun problem(c: Context, msg: String) {
        val time = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.ENGLISH).format(java.util.Date())
        val list = problems(c).toMutableList()
        list.add(0, "$time — $msg")
        prefs(c).edit().putString("list", list.take(15).joinToString("\n")).apply()
    }

    fun problems(c: Context): List<String> =
        prefs(c).getString("list", "").orEmpty().split("\n").filter { it.isNotBlank() }

    fun clear(c: Context) = prefs(c).edit().remove("list").apply()
}
