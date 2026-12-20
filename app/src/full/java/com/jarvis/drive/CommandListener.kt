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
        phrases = (0 until base.length()).map { base.getString(it) }.toSet()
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

    /**
     * Listens once for anything (not just commands) — used for a contact name when the
     * phone's recogniser can't run (screen off, no internet). Calls [onText] with what was
     * heard, or "" if nothing within the time limit.
     */
    fun listenFreeOnce(onText: (String) -> Unit) {
        val m = model ?: return onText("")
        val free = runCatching { Recognizer(m, SAMPLE_RATE) }.getOrNull() ?: return onText("")
        freeCallback = { text -> freeCallback = null; runCatching { free.close() }; onText(text) }
        freeRec = free
        start()
        service?.paused = false
    }

    /** Stops a free listen early (time's up). */
    fun cancelFree() {
        val cb = freeCallback ?: return
        val r = freeRec
        freeRec = null
        cb(r?.let { runCatching { JSONObject(it.finalResult).optString("text") }.getOrNull() }.orEmpty())
    }

    @Volatile private var freeRec: Recognizer? = null
    @Volatile private var freeCallback: ((String) -> Unit)? = null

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

        override fun start() {
            open()
            super.start()
        }

        /** Opens the mic with the current source; some phones give a silent mic on one source. */
        @SuppressLint("MissingPermission")
        private fun open() {
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE.toInt(), AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            var lastError: Exception? = null
            repeat(SOURCES.size) {
                val src = SOURCES[sourceIndex % SOURCES.size]
                try {
                    val r = AudioRecord(src, SAMPLE_RATE.toInt(),
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 8192) * 2)
                    if (r.state != AudioRecord.STATE_INITIALIZED) {
                        r.release(); throw IllegalStateException("microphone busy")
                    }
                    if (NoiseSuppressor.isAvailable()) ns = runCatching { NoiseSuppressor.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull()
                    if (AutomaticGainControl.isAvailable()) agc = runCatching { AutomaticGainControl.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull()
                    r.startRecording()
                    record = r
                    return
                } catch (e: Exception) {
                    lastError = e
                    sourceIndex++
                }
            }
            throw lastError ?: IllegalStateException("microphone busy")
        }

        private fun close() {
            runCatching { record?.stop() }
            record?.release(); record = null
            ns?.release(); agc?.release(); ns = null; agc = null
        }

        override fun run() {
            val buf = ShortArray(1600) // 0.1 s
            var wasPaused = false
            var silentFor = 0
            var switches = 0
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
                // A real microphone always picks up a little noise. Pure zeros for 3 s means the
                // phone is giving Jarvis a muted mic on this source: try the next source.
                var any = false
                for (i in 0 until n) if (buf[i].toInt() != 0) { any = true; break }
                silentFor = if (any) 0 else silentFor + 1
                if (silentFor >= 30) {
                    silentFor = 0
                    if (switches < SOURCES.size) {
                        switches++
                        sourceIndex++
                        close()
                        try { open() } catch (e: Exception) {
                            running = false
                            onProblem("I can't open the microphone (${e.message}).")
                            break
                        }
                        continue
                    } else if (switches == SOURCES.size) {
                        switches++
                        onProblem("The phone is giving Jarvis a silent microphone. Check that Jarvis has the Microphone permission set to \"Allow\", and that no other app (screen recorder, call) is using the mic.")
                    }
                }
                // Listening for a name: use the free recogniser for this audio.
                val free = freeRec
                if (free != null) {
                    try {
                        if (free.acceptWaveForm(buf, n)) {
                            val text = runCatching { JSONObject(free.result).optString("text") }.getOrNull().orEmpty().trim()
                            if (text.isNotEmpty()) { freeRec = null; freeCallback?.invoke(text) }
                        } else {
                            runCatching { JSONObject(free.partialResult).optString("partial") }.getOrNull()
                                ?.takeIf { it.isNotBlank() }?.let(onPartial)
                        }
                    } catch (e: Exception) {}
                    var s2 = 0.0
                    for (i in 0 until n) s2 += buf[i] * buf[i].toDouble()
                    onLevel(((sqrt(if (n > 0) s2 / n else 0.0) - 300) / 3000).toFloat().coerceIn(0f, 1f))
                    continue
                }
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
            // Wait until the mic is really free, or the phone's recogniser can't record.
            runCatching { join(1500) }
            close()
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
        /** Mic sources to try, best for speech first. */
        private val SOURCES = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.CAMCORDER,
        )
        @Volatile private var sourceIndex = 0
        private const val ASSET_DIR = "model-en-us"
        @Volatile private var model: Model? = null
        /** The phrase list in use (set when the recogniser is built). */
        @Volatile var phrases: Set<String> = emptySet()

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
            // Next to unknown speech, only a whole command phrase counts ("[unk] softer is" from a
            // song or a passenger is dropped), except answers like "sim one" / "cancel".
            val joined = known.joinToString(" ")
            if (hadUnknown && joined !in phrases &&
                known.none { it in setOf("sim", "cancel", "jarvis", "one", "two", "first", "second") }
            ) return null
            if (hadUnknown && known.size == 1 && known[0] !in setOf("jarvis", "call", "cancel", "one", "two", "first", "second", "sim", "yes", "no")) return null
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
