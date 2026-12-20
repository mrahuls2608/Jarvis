package com.jarvis.drive

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.Toast
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var face: CloudFaceView
    private lateinit var scroll: ScrollView
    private lateinit var chatList: LinearLayout
    private lateinit var input: EditText
    private lateinit var headline: TextView
    private lateinit var lastReply: TextView
    private lateinit var wave: WaveView
    private lateinit var liveText: TextView
    private lateinit var bigButton: View
    private lateinit var bigText: TextView
    private lateinit var bigIcon: ImageView
    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var wakeSwitch: Switch
    private lateinit var btSwitch: Switch
    private lateinit var offlineSwitch: Switch
    private lateinit var wakeHint: TextView
    private lateinit var setupCard: View
    private lateinit var permissionsButton: View
    private lateinit var notificationButton: View
    private lateinit var batteryButton: View
    private lateinit var voiceButton: View

    private var renderedCount = -1
    private var renderedState: JarvisState? = null
    private var dotPulse: ObjectAnimator? = null
    private val dotAnimators = mutableListOf<ObjectAnimator>()
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.ENGLISH)

    private val runtimePermissions: Array<String>
        get() = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.READ_CALENDAR)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        face = findViewById(R.id.face)
        scroll = findViewById(R.id.scroll)
        chatList = findViewById(R.id.chatList)
        input = findViewById(R.id.input)
        headline = findViewById(R.id.headline)
        lastReply = findViewById(R.id.lastReply)
        wave = findViewById(R.id.wave)
        liveText = findViewById(R.id.liveText)
        findViewById<TextView>(R.id.versionText).text = versionLabel()
        setupThemeButton(findViewById(R.id.themeButton))
        findViewById<TextView>(R.id.versionText).setOnClickListener { showStatus() }
        bigButton = findViewById(R.id.bigButton)
        bigText = findViewById(R.id.bigText)
        bigIcon = findViewById(R.id.bigIcon)
        statusText = findViewById(R.id.statusText)
        statusDot = findViewById(R.id.statusDot)
        wakeSwitch = findViewById(R.id.wakeSwitch)
        btSwitch = findViewById(R.id.btSwitch)
        offlineSwitch = findViewById(R.id.offlineSwitch)
        wakeHint = findViewById(R.id.wakeHint)
        setupCard = findViewById(R.id.setupCard)
        permissionsButton = findViewById(R.id.permissionsButton)
        notificationButton = findViewById(R.id.notificationButton)
        batteryButton = findViewById(R.id.batteryButton)
        voiceButton = findViewById(R.id.voiceButton)

        buildChips()

        bigButton.setOnClickListener { toggleDrivingMode() }
        face.setOnClickListener {
            // Green cloud = off or stopped, red cloud = on. A tap flips it.
            if (DrivingService.isRunning && JarvisSession.state == JarvisState.STANDBY) {
                startService(Intent(this, DrivingService::class.java)
                    .setAction(DrivingService.ACTION_TEXT).putExtra(DrivingService.EXTRA_TEXT, "start"))
            } else toggleDrivingMode()
        }
        face.defaultFocusHighlightEnabled = false
        face.isFocusable = false
        findViewById<View>(R.id.sendButton).setOnClickListener { send() }
        input.setOnEditorActionListener { _, actionId, event ->
            when {
                event?.keyCode == KeyEvent.KEYCODE_ENTER -> {
                    if (event.action == KeyEvent.ACTION_DOWN) send()
                    true
                }
                actionId == EditorInfo.IME_ACTION_SEND -> { send(); true }
                else -> false
            }
        }
        wakeSwitch.isChecked = JarvisSession.wakeWordOnly(this)
        updateWakeHint()
        findViewById<View>(R.id.wakeEdit).setOnClickListener { editWakeWord() }
        findViewById<View>(R.id.wakeTitle).setOnClickListener { editWakeWord() }
        wakeSwitch.setOnCheckedChangeListener { _, on ->
            JarvisSession.setWakeWordOnly(this, on)
            updateWakeHint()
        }
        btSwitch.isChecked = JarvisSession.useBluetoothMic(this)
        btSwitch.setOnCheckedChangeListener { _, on -> JarvisSession.setUseBluetoothMic(this, on) }
        offlineSwitch.isChecked = JarvisSession.useOfflineListener(this)
        offlineSwitch.setOnCheckedChangeListener { _, on ->
            JarvisSession.setUseOfflineListener(this, on)
            if (DrivingService.isRunning) {
                Toast.makeText(this, "Takes effect next time you tap START.", Toast.LENGTH_SHORT).show()
            }
        }
        permissionsButton.setOnClickListener { requestPermissions(runtimePermissions, REQ_PERMISSIONS) }
        notificationButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        batteryButton.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }
        voiceButton.setOnClickListener { installVoice() }
        handleShortcut(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShortcut(intent)
    }

    override fun onResume() {
        super.onResume()
        JarvisSession.appVisible = true
        JarvisSession.onChange = { render(); refreshSetup(); findViewById<TextView>(R.id.versionText).text = versionLabel() }
        JarvisSession.onLevel = { face.setLevel(it); wave.setLevel(it) }
        renderedCount = -1
        renderedState = null
        render()
        refreshSetup()
    }

    override fun onPause() {
        JarvisSession.appVisible = false
        JarvisSession.onChange = null
        JarvisSession.onLevel = null
        super.onPause()
    }

    /** Long-press the app icon -> "Start driving": starts listening straight away. */
    private fun handleShortcut(intent: Intent?) {
        if (intent?.action == ACTION_START_DRIVING) {
            // Handled once: don't repeat it when the screen is rebuilt (e.g. dark mode).
            setIntent(Intent(intent).setAction(null))
            startDrivingMode() // start only, never stop
        }
    }

    private fun updateWakeHint() {
        val wake = JarvisSession.wakeWord(this).split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        findViewById<TextView>(R.id.wakeTitle).text = "Only when I say “$wake”"
        wakeHint.text = if (wakeSwitch.isChecked) {
            "On: start every command with “$wake”, e.g. “$wake, next song”."
        } else {
            "Off: it reacts to its commands only and ignores other talk. “$wake” on its own makes me listen to anything."
        }
    }

    /** Type your own wake word ("Friday", "daddy's home", anything). You can also say "change wake word". */
    private fun editWakeWord() {
        val field = EditText(this).apply {
            setText(JarvisSession.wakeWord(this@MainActivity))
            setSelection(text.length)
            hint = "e.g. Friday, daddy's home"
            isSingleLine = true
        }
        val box = LinearLayout(this).apply { setPadding(dp(22), dp(8), dp(22), 0); addView(field) }
        android.app.AlertDialog.Builder(this)
            .setTitle("Your wake word")
            .setMessage("Say it to get my attention. “Jarvis” always works too.")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val phrase = CommandParser.normalizeWake(field.text.toString())
                if (phrase.isNotEmpty()) {
                    JarvisSession.setWakeWord(this, phrase)
                    updateWakeHint()
                    if (DrivingService.isRunning) {
                        Toast.makeText(this, "The offline listener picks it up next time you tap START.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Actions ----------

    private fun missingPermissions() = runtimePermissions.filter {
        checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
    }

    private fun toggleDrivingMode() {
        if (DrivingService.isRunning) {
            startService(Intent(this, DrivingService::class.java).setAction(DrivingService.ACTION_STOP))
            return
        }
        startDrivingMode()
    }

    private fun startDrivingMode() {
        if (DrivingService.isRunning) return
        if (Manifest.permission.RECORD_AUDIO in missingPermissions()) {
            requestPermissions(runtimePermissions, REQ_START)
            return
        }
        hideKeyboard()
        startForegroundService(Intent(this, DrivingService::class.java))
    }

    private fun send(textOverride: String? = null) {
        val text = (textOverride ?: input.text.toString()).trim()
        if (text.isEmpty()) return
        if (textOverride == null) input.setText("")
        if (DrivingService.isRunning) {
            startService(
                Intent(this, DrivingService::class.java)
                    .setAction(DrivingService.ACTION_TEXT)
                    .putExtra(DrivingService.EXTRA_TEXT, text)
            )
        } else {
            JarvisSession.runTyped(this, text)
        }
    }

    private fun installVoice() {
        val pkg = "com.google.android.tts"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")))
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent("com.android.settings.TTS_SETTINGS"))
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshSetup()
        if (requestCode == REQ_START && Manifest.permission.RECORD_AUDIO !in missingPermissions()) {
            toggleDrivingMode()
        }
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    // ---------- Rendering ----------

    private val clearHint = Runnable { render() }

    private var typedText = ""
    private var typer: android.animation.ValueAnimator? = null

    /** Jarvis's reply appears letter by letter, like it's being said. */
    private fun typeOut(text: String) {
        if (text == typedText) {
            if (typer?.isRunning != true) lastReply.text = text
            return
        }
        typedText = text
        typer?.cancel()
        typer = android.animation.ValueAnimator.ofInt(0, text.length).apply {
            duration = (text.length * 28L).coerceIn(150L, 1600L)
            addUpdateListener { lastReply.text = text.substring(0, it.animatedValue as Int) }
            start()
        }
    }

    private fun render() {
        val state = JarvisSession.state
        if (state != renderedState) {
            renderedState = state
            face.state = state
            wave.state = state
            renderStatus(state)
        }
        JarvisSession.messages.lastOrNull { !it.fromUser }?.let { typeOut(it.text) }
        JarvisSession.currentHint()?.let {
            typer?.cancel()
            lastReply.text = it
            lastReply.removeCallbacks(clearHint)
            lastReply.postDelayed(clearHint, 5100)
        }
        val words = JarvisSession.liveText
        liveText.text = if (words.isBlank() || state == JarvisState.OFF) "" else "“$words”"
        renderChat(state)
    }

    private fun renderStatus(state: JarvisState) {
        val (label, color, title) = when (state) {
            JarvisState.OFF -> Triple("Sleeping", 0xFFB9D7F2.toInt(), "Hi, I'm Jarvis")
            JarvisState.STANDBY -> Triple("Stopped", 0xFFB9D7F2.toInt(), "Say “start” to wake me")
            JarvisState.LISTENING -> Triple("Listening", 0xFF34D399.toInt(), "I'm listening")
            JarvisState.HEARING -> Triple("Hearing you", 0xFF34D399.toInt(), "Go ahead…")
            JarvisState.THINKING -> Triple("Thinking", 0xFFFBBF24.toInt(), "One sec…")
            JarvisState.SPEAKING -> Triple("Speaking", 0xFFF472B6.toInt(), "Speaking")
            JarvisState.IN_CALL -> Triple("On a call", 0xFF34D399.toInt(), "On a call")
        }
        statusText.text = label
        headline.text = title
        statusDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        dotPulse?.cancel()
        statusDot.alpha = 1f
        if (state != JarvisState.OFF) {
            dotPulse = ObjectAnimator.ofFloat(statusDot, "alpha", 1f, 0.3f).apply {
                duration = 700; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
            }
        }
        val running = state != JarvisState.OFF
        bigButton.setBackgroundResource(if (running) R.drawable.big_stop else R.drawable.big_start)
        bigText.text = if (running) "STOP" else "START"
        bigIcon.setImageResource(if (running) R.drawable.ic_stop else R.drawable.ic_mic)
        if (Build.VERSION.SDK_INT >= 28) {
            val glow = if (running) 0xFFFF4D5E.toInt() else 0xFF0A6CFF.toInt()
            bigButton.outlineSpotShadowColor = glow
            bigButton.outlineAmbientShadowColor = glow
        }
        if (!running && JarvisSession.messages.isEmpty()) lastReply.text = "Tap START, then just talk."
        if (state == JarvisState.STANDBY) lastReply.text = "I'm not listening to anything else, and the chat is cleared."
    }

    private fun renderChat(state: JarvisState) {
        val messages = JarvisSession.messages
        val grew = messages.size != renderedCount
        renderedCount = messages.size
        dotAnimators.forEach { it.cancel() }
        dotAnimators.clear()
        chatList.removeAllViews()

        chatList.addView(TextView(this).apply {
            text = "Conversation"
            setTextColor(getColor(R.color.navy))
            textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(6), dp(2), 0, dp(6))
        })
        if (messages.isEmpty()) {
            chatList.addView(jarvisRow(
                "Say things like:\n• “next song”, “play music”, “volume up”\n• “call” … then the name, e.g. “Amma”\n" +
                    "• “what's the time”, “when is the next turn”\n• “Jarvis” … then anything\n" +
                    "• “stop” to make me go quiet, “start” to wake me",
                null, animate = false))
        }
        messages.forEachIndexed { i, m ->
            val isNew = grew && i == messages.lastIndex
            chatList.addView(if (m.fromUser) userRow(m.text, m.time, isNew) else jarvisRow(m.text, m.time, isNew))
        }
        val live = JarvisSession.liveText
        if (state == JarvisState.HEARING && live.isNotBlank() && live != "…") {
            // Your words appear in the chat as you speak them.
            chatList.addView(userRow(live, System.currentTimeMillis(), false).apply { alpha = 0.65f })
        } else if (state == JarvisState.HEARING || state == JarvisState.THINKING) {
            chatList.addView(dotsRow())
        }
        if (messages.size > 1) {
            chatList.addView(TextView(this).apply {
                text = "Clear conversation"
                setTextColor(getColor(R.color.muted))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(4))
                setOnClickListener { JarvisSession.clear() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun bubble(text: String, time: Long?, user: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(if (user) R.drawable.bubble_user else R.drawable.bubble_jarvis)
            setPadding(dp(14), dp(10), dp(14), dp(8))
        }
        box.addView(TextView(this).apply {
            this.text = text
            setTextColor(if (user) Color.WHITE else getColor(R.color.navy))
            textSize = 16f
            setLineSpacing(0f, 1.15f)
        })
        if (time != null) {
            box.addView(TextView(this).apply {
                this.text = timeFormat.format(Date(time))
                setTextColor(if (user) 0xCCFFFFFF.toInt() else getColor(R.color.muted))
                textSize = 11f
                gravity = if (user) Gravity.END else Gravity.START
                setPadding(0, dp(3), 0, 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return box
    }

    private fun userRow(text: String, time: Long, animate: Boolean): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.END
            setPadding(dp(48), dp(5), 0, dp(5))
        }
        row.addView(bubble(text, time, user = true))
        if (animate) popIn(row)
        return row
    }

    private fun jarvisRow(text: String, time: Long?, animate: Boolean): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.TOP
            setPadding(0, dp(5), dp(36), dp(5))
        }
        row.addView(avatar(), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8) })
        row.addView(bubble(text, time, user = false))
        if (animate) popIn(row)
        return row
    }

    private fun dotsRow(): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }
        row.addView(avatar(), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8) })
        val pill = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bubble_jarvis)
            setPadding(dp(16), dp(14), dp(12), dp(14))
        }
        for (i in 0 until 3) {
            val d = View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF1E9BF0.toInt()) }
            }
            pill.addView(d, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(5) })
            dotAnimators += ObjectAnimator.ofFloat(d, "alpha", 1f, 0.2f).apply {
                duration = 450; startDelay = i * 150L
                repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
            }
        }
        row.addView(pill)
        return row
    }

    private fun avatar() = ImageView(this).apply {
        setBackgroundResource(R.drawable.avatar_bg)
        setImageResource(R.drawable.cloud_face)
        setPadding(dp(3), dp(3), dp(3), dp(3))
    }

    private fun popIn(v: View) {
        v.alpha = 0f
        v.translationY = dp(12).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(240).start()
    }

    private fun buildChips() {
        val container = findViewById<LinearLayout>(R.id.chips)
        listOf(
            R.drawable.ic_music to "Next song",
            R.drawable.ic_send to "Play music",
            R.drawable.ic_stop to "Pause music",
            R.drawable.ic_sparkle to "Volume up",
            R.drawable.ic_sparkle to "Volume down",
            R.drawable.ic_clock to "What's the time",
            R.drawable.ic_navigation to "Next turn",
            R.drawable.ic_phone to "Call…",
            R.drawable.ic_sparkle to "Help",
        ).forEach { (icon, label) ->
            val chip = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.chip)
                setPadding(dp(12), dp(9), dp(14), dp(9))
                isClickable = true
                setOnClickListener {
                    when (label) {
                        "Call…" -> {
                            input.setText("call ")
                            input.setSelection(input.text.length)
                            input.requestFocus()
                            getSystemService(InputMethodManager::class.java).showSoftInput(input, 0)
                        }
                        "Next turn" -> send("when is the next turn")
                        else -> send(label)
                    }
                }
            }
            chip.addView(ImageView(this).apply {
                setImageResource(icon)
                setColorFilter(0xFF1E9BF0.toInt())
            }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(7) })
            chip.addView(TextView(this).apply {
                text = label
                setTextColor(getColor(R.color.navy))
                textSize = 14f
            })
            container.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) })
        }
    }

    private fun refreshSetup() {
        permissionsButton.visibility = if (missingPermissions().isEmpty()) View.GONE else View.VISIBLE
        notificationButton.visibility =
            if (!BuildConfig.NOTIFICATION_ACCESS || JarvisNotificationListener.isEnabled(this)) View.GONE else View.VISIBLE
        batteryButton.visibility =
            if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) View.GONE
            else View.VISIBLE
        voiceButton.visibility = if (JarvisSession.voiceMissing) View.VISIBLE else View.GONE
        setupCard.visibility = if (listOf(permissionsButton, notificationButton, batteryButton, voiceButton)
                .all { it.visibility == View.GONE }
        ) View.GONE else View.VISIBLE
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQ_PERMISSIONS = 1
        private const val REQ_START = 2
        const val ACTION_START_DRIVING = "com.jarvis.drive.START_DRIVING"
    }

    // ---------- Light / dark mode ----------

    /** Tap to cycle Auto (follows the phone) → Dark → Light. Saved as a setting. */
    private fun setupThemeButton(button: TextView) {
        if (android.os.Build.VERSION.SDK_INT < 31) {
            button.visibility = View.GONE // older Android: follows the phone's own dark mode
            return
        }
        val ui = getSystemService(android.app.UiModeManager::class.java)
        val prefs = getSharedPreferences("jarvis", MODE_PRIVATE)
        fun label(m: Int) = when (m) {
            android.app.UiModeManager.MODE_NIGHT_YES -> "☾ Dark"
            android.app.UiModeManager.MODE_NIGHT_NO -> "☀ Light"
            else -> "◐ Auto"
        }
        val saved = prefs.getInt("theme", android.app.UiModeManager.MODE_NIGHT_AUTO)
        button.text = label(saved)
        button.setOnClickListener {
            val next = when (prefs.getInt("theme", android.app.UiModeManager.MODE_NIGHT_AUTO)) {
                android.app.UiModeManager.MODE_NIGHT_AUTO -> android.app.UiModeManager.MODE_NIGHT_YES
                android.app.UiModeManager.MODE_NIGHT_YES -> android.app.UiModeManager.MODE_NIGHT_NO
                else -> android.app.UiModeManager.MODE_NIGHT_AUTO
            }
            prefs.edit().putInt("theme", next).apply()
            button.text = label(next)
            ui.setApplicationNightMode(next) // the screen redraws in the new colours
        }
    }

    // ---------- Status (tap the version number) ----------

    private fun versionLabel(): String {
        val v = "v" + packageManager.getPackageInfo(packageName, 0).versionName
        val n = Diag.problems(this).size
        return if (n > 0) "$v  ⚠️$n" else "$v  ⓘ"
    }

    /** What Jarvis is doing right now, and every warning it has shown. Send a screenshot of this. */
    private fun showStatus() {
        val pm = getSystemService(PowerManager::class.java)
        val battery = if (pm.isIgnoringBatteryOptimizations(packageName)) "Unrestricted ✓" else "Restricted — Android may stop Jarvis with the screen off"
        val mic = if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "Allowed ✓" else "NOT allowed"
        val running = DrivingService.isRunning
        val problems = Diag.problems(this)
        val text = buildString {
            appendLine("Driving mode: " + if (running) "ON (${JarvisSession.state.name.lowercase()})" else "off")
            appendLine("Listening with: " + if (running) Diag.listener else "—")
            appendLine("Offline listener: " + Diag.model)
            appendLine("Microphone: " + if (running) Diag.micLevel() else "—")
            appendLine("Mic permission: $mic")
            appendLine("Calendar: " + if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) "Allowed ✓" else "NOT allowed (needed for “what's on my calendar”)")
            appendLine("Battery: $battery")
            appendLine("Voice: " + Diag.voice)
            appendLine("Last heard: " + Diag.lastHeard)
            appendLine("Last said: " + Diag.lastSpoken)
            appendLine("Last action: " + Diag.lastAction)
            appendLine("Wake word: " + JarvisSession.wakeWord(this@MainActivity))
            appendLine()
            if (problems.isEmpty()) appendLine("No warnings.")
            else { appendLine("Warnings (newest first):"); problems.forEach { appendLine("• $it") } }
        }
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Jarvis status")
            .setMessage(text)
            .setPositiveButton("OK", null)
            .setNeutralButton("Clear warnings") { _, _ ->
                Diag.clear(this)
                findViewById<TextView>(R.id.versionText).text = versionLabel()
            }
            .show()
        dialog.findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
    }
}
