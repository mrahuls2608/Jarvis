package com.jarvis.drive

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import org.json.JSONObject
import kotlin.math.sqrt
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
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
    /** Your voice level, 0..1 (drives the sound wave). */
    private val onLevel: (Float) -> Unit,
    /** Something went wrong with the mic or voice engine (shown on screen). */
    private val onProblem: (String) -> Unit = {},
    /** Speech was heard but it wasn't a command (shown briefly on screen). */
    private val onNotACommand: () -> Unit = {},
    /** Words heard so far (shown live on screen). */
    private val onPartial: (String) -> Unit = {},
) {
    private var service: MicLoop? = null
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
        if (wake != "jarvis") { base.put(wake); base.put("hey $wake"); base.put("$wake wake up") }
        recognizer = Recognizer(m, SAMPLE_RATE, base.toString()).apply { setWords(true) }
    }

    /** Reloads the phrase list (after you change your wake word). */
    fun rebuild() {
        val m = model ?: return
        release()
        recognizer?.close()
        build(m)
    }

    /** Starts (or restarts) listening to the microphone. */
    fun start() {
        val rec = recognizer ?: return
        paused = false
        if (service != null) {
            service?.paused = false
            return
        }
        try {
            service = MicLoop(rec).also { it.start() }
        } catch (e: Exception) {
            service = null
            onProblem("I can't open the microphone (${e.message ?: e.javaClass.simpleName}).")
        }
    }

    /** Ignore the microphone for a moment (while Jarvis talks). */
    fun pause() {
        paused = true
        service?.paused = true
    }

    /** Releases the microphone completely (so another recogniser can use it). */
    fun release() {
        service?.finish()
        service = null
    }

    fun destroy() {
        release()
        recognizer?.close()
        recognizer = null
    }

    /**
     * Reads the microphone itself (instead of Vosk's built-in reader) so it can switch on the
     * phone's noise suppression and automatic volume levelling — much better in a noisy car —
     * and report your real voice level for the sound wave.
     */
    private inner class MicLoop(private val rec: Recognizer) : Thread("jarvis-mic") {
        @Volatile var paused = false
        @Volatile private var running = true
        private var lastPartial = ""
        private var stableFor = 0
        private var record: AudioRecord? = null
        private var ns: NoiseSuppressor? = null
        private var agc: AutomaticGainControl? = null

        @SuppressLint("MissingPermission")
        override fun start() {
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE.toInt(), AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE.toInt(),
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2)
            if (r.state != AudioRecord.STATE_INITIALIZED) {
                r.release()
                throw IllegalStateException("microphone busy")
            }
            if (NoiseSuppressor.isAvailable()) ns = runCatching { NoiseSuppressor.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull()
            if (AutomaticGainControl.isAvailable()) agc = runCatching { AutomaticGainControl.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull()
            r.startRecording()
            record = r
            super.start()
        }

        override fun run() {
            val buf = ShortArray(1600) // 0.1 s
            var wasPaused = false
            while (running) {
                val r = record ?: break
                val n = r.read(buf, 0, buf.size)
                if (n < 0) {
                    running = false
                    onProblem("The microphone stopped (error $n).")
                    break
                }
                if (paused) {
                    wasPaused = true
                    continue
                }
                if (wasPaused) { rec.reset(); wasPaused = false } // forget audio from while Jarvis spoke
                var sum = 0.0
                for (i in 0 until n) sum += buf[i] * buf[i].toDouble()
                val rms = if (n > 0) sqrt(sum / n) else 0.0
                onLevel(((rms - 300) / 3000).toFloat().coerceIn(0f, 1f))
                try {
                    if (rec.acceptWaveForm(buf, n)) {
                        stableFor = 0; lastPartial = ""
                        listener.onResult(rec.result)
                    } else {
                        val json = rec.partialResult
                        listener.onPartialResult(json)
                        // Words unchanged for 0.8 s and a clear command: act now, don't wait for silence.
                        val words = runCatching { JSONObject(json).optString("partial") }.getOrDefault("")
                            .replace("[unk]", "").trim().replace(Regex("\\s+"), " ")
                        if (words.isNotEmpty() && words == lastPartial) stableFor++ else { stableFor = 0; lastPartial = words }
                        if (stableFor >= 8 && CommandParser.canActEarly(words)) {
                            stableFor = 0; lastPartial = ""
                            rec.reset()
                            onCommand(words)
                        }
                    }
                } catch (e: Exception) {
                }
            }
            onLevel(0f)
        }

        fun finish() {
            running = false
            runCatching { join(500) }
            runCatching { record?.stop() }
            record?.release(); record = null
            ns?.release(); agc?.release()
        }
    }

    private val listener = object : VoskListener {
        override fun onPartialResult(hypothesis: String?) {
            val partial = hypothesis?.let { runCatching { JSONObject(it).optString("partial") }.getOrNull() }.orEmpty()
            partial.replace("[unk]", "").trim().takeIf { it.isNotEmpty() && !paused }?.let(onPartial)
        }

        override fun onResult(hypothesis: String?) {
            if (paused) return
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
