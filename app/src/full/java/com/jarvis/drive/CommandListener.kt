package com.jarvis.drive

import android.content.Context
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import org.vosk.android.RecognitionListener as VoskListener

/**
 * Always-on, fully offline command listener (Vosk).
 *
 * Unlike the phone's speech recogniser it never takes audio focus, so music keeps
 * playing, and it never beeps. It only knows Jarvis's command phrases, so background
 * talk and song lyrics come out as "unknown" and are ignored.
 */
class CommandListener(
    private val context: Context,
    private val onCommand: (String) -> Unit,
    private val onLevel: (Boolean) -> Unit,
    /** Something went wrong with the mic or voice engine (shown on screen). */
    private val onProblem: (String) -> Unit = {},
    /** Speech was heard but it wasn't a command (shown briefly on screen). */
    private val onNotACommand: () -> Unit = {},
    /** Words heard so far (shown live on screen). */
    private val onPartial: (String) -> Unit = {},
) {
    private var service: SpeechService? = null
    private var recognizer: Recognizer? = null
    private var paused = false

    val isReady get() = recognizer != null

    /** Loads the model (first time: unpacks it from the app, ~2 s). */
    fun prepare(onReady: () -> Unit, onFailed: (String) -> Unit) {
        val cached = model
        if (cached != null) {
            build(cached); onReady(); return
        }
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        try {
            StorageService.unpack(context.applicationContext, ASSET_DIR, "model",
                { m: Model ->
                    model = m
                    build(m)
                    onReady()
                },
                { e -> onFailed(e.message ?: e.javaClass.simpleName) })
        } catch (e: Throwable) {
            onFailed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun build(m: Model) {
        val base = org.json.JSONArray(context.resources.openRawResource(R.raw.grammar).bufferedReader().readText())
        // Add your own wake word, so the offline listener can hear it too.
        val wake = CommandParser.wakeWord
        if (wake != "jarvis") { base.put(wake); base.put("hey $wake") }
        recognizer = Recognizer(m, SAMPLE_RATE, base.toString()).apply { setWords(true) }
    }

    /** Starts (or restarts) listening to the microphone. */
    fun start() {
        val rec = recognizer ?: return
        paused = false
        if (service != null) {
            service?.setPause(false)
            return
        }
        try {
            service = SpeechService(rec, SAMPLE_RATE).also { it.startListening(listener) }
        } catch (e: Exception) {
            service = null
            onProblem("I can't open the microphone (${e.message ?: e.javaClass.simpleName}).")
        }
    }

    /** Ignore the microphone for a moment (while Jarvis talks). */
    fun pause() {
        paused = true
        service?.setPause(true)
    }

    /** Releases the microphone completely (so another recogniser can use it). */
    fun release() {
        service?.stop()
        service?.shutdown()
        service = null
    }

    fun destroy() {
        release()
        recognizer?.close()
        recognizer = null
    }

    private val listener = object : VoskListener {
        override fun onPartialResult(hypothesis: String?) {
            val partial = hypothesis?.let { runCatching { JSONObject(it).optString("partial") }.getOrNull() }.orEmpty()
            onLevel(partial.replace("[unk]", "").isNotBlank())
            partial.replace("[unk]", "").trim().takeIf { it.isNotEmpty() && !paused }?.let(onPartial)
        }

        override fun onResult(hypothesis: String?) {
            if (paused) return
            onLevel(false)
            val text = hypothesis?.let { clean(it) }
            if (text == null) {
                val raw = hypothesis?.let { runCatching { JSONObject(it).optString("text") }.getOrNull() }.orEmpty()
                if (raw.isNotBlank()) onNotACommand()
                return
            }
            onCommand(text)
        }

        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) {
            release()
            onProblem("The microphone stopped (${exception?.message ?: "unknown error"}).")
        }
        override fun onTimeout() {}
    }

    companion object {
        private const val SAMPLE_RATE = 16000f
        private const val ASSET_DIR = "model-en-us"
        @Volatile private var model: Model? = null

        /**
         * Turns Vosk's JSON into a command phrase, or null for chatter:
         * unknown words are dropped, and a lone word next to unknown speech is ignored
         * (that's usually a lyric or a passenger, not you).
         */
        fun clean(json: String): String? {
            val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val raw = obj.optString("text").trim()
            if (raw.isEmpty()) return null
            val words = raw.split(" ").filter { it.isNotBlank() }
            val known = words.filter { it != "[unk]" }
            if (known.isEmpty()) return null
            val hadUnknown = known.size != words.size
            if (hadUnknown && known.size == 1 && known[0] !in setOf("jarvis", "call", "cancel")) return null
            val result = obj.optJSONArray("result")
            if (result != null && result.length() > 0) {
                var sum = 0.0
                var n = 0
                for (i in 0 until result.length()) {
                    val w = result.getJSONObject(i)
                    if (w.optString("word") == "[unk]") continue
                    sum += w.optDouble("conf", 1.0); n++
                }
                if (n > 0 && sum / n < MIN_CONFIDENCE) return null
            }
            return known.joinToString(" ")
        }

        private const val MIN_CONFIDENCE = 0.4
    }
}
