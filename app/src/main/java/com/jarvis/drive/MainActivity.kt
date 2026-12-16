package com.jarvis.drive

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var orb: OrbView
    private lateinit var scroll: ScrollView
    private lateinit var chatList: LinearLayout
    private lateinit var input: EditText
    private lateinit var micButton: ImageButton
    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var setupCard: View
    private lateinit var permissionsButton: View
    private lateinit var notificationButton: View
    private lateinit var batteryButton: View

    private var renderedCount = -1
    private var renderedState: JarvisState? = null
    private var dotPulse: ObjectAnimator? = null
    private val indicatorAnimators = mutableListOf<ObjectAnimator>()
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.ENGLISH)

    private val runtimePermissions: Array<String>
        get() = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.READ_CONTACTS)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        orb = findViewById(R.id.orb)
        scroll = findViewById(R.id.scroll)
        chatList = findViewById(R.id.chatList)
        input = findViewById(R.id.input)
        micButton = findViewById(R.id.micButton)
        statusText = findViewById(R.id.statusText)
        statusDot = findViewById(R.id.statusDot)
        setupCard = findViewById(R.id.setupCard)
        permissionsButton = findViewById(R.id.permissionsButton)
        notificationButton = findViewById(R.id.notificationButton)
        batteryButton = findViewById(R.id.batteryButton)

        setGreeting()
        buildQuickActions()
        buildChips()

        orb.setOnClickListener { toggleDrivingMode() }
        micButton.setOnClickListener { toggleDrivingMode() }
        findViewById<View>(R.id.sendButton).setOnClickListener { send() }
        input.setOnEditorActionListener { _, actionId, event ->
            when {
                // Hardware/emulator Enter: send on key-down, swallow the matching key-up.
                event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER -> {
                    if (event.action == android.view.KeyEvent.ACTION_DOWN) send()
                    true
                }
                actionId == EditorInfo.IME_ACTION_SEND -> { send(); true }
                else -> false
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
        handleShortcut(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShortcut(intent)
    }

    override fun onResume() {
        super.onResume()
        JarvisSession.onChange = { render() }
        JarvisSession.onLevel = { orb.setLevel(it) }
        renderedCount = -1
        render()
        refreshSetup()
    }

    override fun onPause() {
        JarvisSession.onChange = null
        JarvisSession.onLevel = null
        super.onPause()
    }

    /** Long-press the app icon -> "Start driving": starts listening straight away. */
    private fun handleShortcut(intent: Intent?) {
        if (intent?.action == ACTION_START_DRIVING && !DrivingService.isRunning) {
            intent.action = null
            toggleDrivingMode()
        }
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

    private fun render() {
        val state = JarvisSession.state
        if (state != renderedState) {
            renderedState = state
            orb.state = state
            renderStatus(state)
        }
        renderChat(state)
    }

    private fun renderStatus(state: JarvisState) {
        val (label, color) = when (state) {
            JarvisState.OFF -> "Offline" to 0xFF8F86BF.toInt()
            JarvisState.LISTENING -> "Listening" to 0xFF22D3EE.toInt()
            JarvisState.HEARING -> "Hearing you" to 0xFF5EEAD4.toInt()
            JarvisState.THINKING -> "Thinking" to 0xFFC4B5FD.toInt()
            JarvisState.SPEAKING -> "Speaking" to 0xFFF0ABFC.toInt()
            JarvisState.IN_CALL -> "On a call" to 0xFF4ADE80.toInt()
        }
        statusText.text = label
        statusDot.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        dotPulse?.cancel()
        statusDot.alpha = 1f
        if (state != JarvisState.OFF) {
            dotPulse = ObjectAnimator.ofFloat(statusDot, "alpha", 1f, 0.25f).apply {
                duration = 700; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
            }
        }
        val running = state != JarvisState.OFF
        micButton.setBackgroundResource(if (running) R.drawable.mic_on else R.drawable.mic_off)
        micButton.setImageResource(if (running) R.drawable.ic_stop else R.drawable.ic_mic)
        if (Build.VERSION.SDK_INT >= 28) {
            val glow = if (running) 0xFFF43F5E.toInt() else 0xFF8B5CF6.toInt()
            micButton.outlineSpotShadowColor = glow
            micButton.outlineAmbientShadowColor = glow
        }
    }

    private fun renderChat(state: JarvisState) {
        val messages = JarvisSession.messages
        val grew = messages.size != renderedCount
        renderedCount = messages.size
        indicatorAnimators.forEach { it.cancel() }
        indicatorAnimators.clear()
        chatList.removeAllViews()

        if (messages.isEmpty()) {
            chatList.addView(jarvisRow(
                "Hi! I'm Jarvis, your hands-free co-pilot.\n\n" +
                    "Tap the mic (or the orb) to start driving mode, then just talk: " +
                    "\"next song\", \"call Mom\", \"what's the time\", \"when is the next turn\".\n\n" +
                    "You can also type here when you're parked.", null, animate = false))
        }
        messages.forEachIndexed { i, m ->
            val isNew = grew && i == messages.lastIndex
            chatList.addView(if (m.fromUser) userRow(m.text, m.time, isNew) else jarvisRow(m.text, m.time, isNew))
        }
        when (state) {
            JarvisState.HEARING -> chatList.addView(indicatorRow("Listening"))
            JarvisState.THINKING -> chatList.addView(indicatorRow("Thinking"))
            else -> {}
        }
        if (messages.isNotEmpty() && messages.size > 1) {
            chatList.addView(TextView(this).apply {
                text = "Clear chat"
                setTextColor(0xFF8F86BF.toInt())
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, 0)
                setOnClickListener { JarvisSession.clear() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        // Start at the top (orb) on an empty chat; follow the conversation once it starts.
        if (messages.isNotEmpty() && (grew || state == JarvisState.HEARING || state == JarvisState.THINKING)) {
            scroll.post { scroll.smoothScrollTo(0, chatList.bottom) }
        }
    }

    private fun bubble(text: String, time: Long?, user: Boolean): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(if (user) R.drawable.bubble_user else R.drawable.bubble_jarvis)
            setPadding(dp(16), dp(11), dp(16), dp(9))
            elevation = dp(3).toFloat()
            if (Build.VERSION.SDK_INT >= 28) {
                val glow = if (user) 0xFF8B5CF6.toInt() else 0xFF22D3EE.toInt()
                outlineSpotShadowColor = glow
                outlineAmbientShadowColor = glow
            }
        }
        box.addView(TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 16f
            setLineSpacing(0f, 1.15f)
        })
        if (time != null) {
            box.addView(TextView(this).apply {
                this.text = timeFormat.format(Date(time)) + if (user) "  ✓✓" else ""
                setTextColor(if (user) 0xFFC4B5FD.toInt() else 0xFF8F86BF.toInt())
                textSize = 11f
                gravity = if (user) Gravity.END else Gravity.START
                setPadding(0, dp(4), 0, 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return box
    }

    private fun userRow(text: String, time: Long, animate: Boolean): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.END
            setPadding(dp(48), dp(6), 0, dp(6))
        }
        row.addView(bubble(text, time, user = true))
        if (animate) popIn(row)
        return row
    }

    private fun jarvisRow(text: String, time: Long?, animate: Boolean): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.TOP
            setPadding(0, dp(6), dp(40), dp(6))
        }
        row.addView(avatar(), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8); topMargin = dp(2) })
        row.addView(bubble(text, time, user = false))
        if (animate) popIn(row)
        return row
    }

    private fun indicatorRow(label: String): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(avatar(), LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(8) })
        val pill = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.pill)
            setPadding(dp(14), dp(9), dp(16), dp(9))
        }
        for (i in 0 until 3) {
            val d = View(this).apply { setBackgroundResource(R.drawable.dot) }
            pill.addView(d, LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(5) })
            indicatorAnimators += ObjectAnimator.ofFloat(d, "alpha", 1f, 0.2f).apply {
                duration = 450; startDelay = i * 150L
                repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE; start()
            }
        }
        pill.addView(TextView(this).apply {
            text = "$label…"
            setTextColor(0xFFE6E1FF.toInt())
            textSize = 14f
            setPadding(dp(6), 0, 0, 0)
        })
        row.addView(pill)
        return row
    }

    private fun avatar() = View(this).apply {
        setBackgroundResource(R.drawable.avatar_orb)
        elevation = dp(4).toFloat()
        if (Build.VERSION.SDK_INT >= 28) {
            outlineSpotShadowColor = 0xFF22D3EE.toInt()
            outlineAmbientShadowColor = 0xFF8B5CF6.toInt()
        }
    }

    private fun popIn(v: View) {
        v.alpha = 0f
        v.translationY = dp(14).toFloat()
        v.animate().alpha(1f).translationY(0f).setDuration(260).start()
    }

    // ---------- Header, cards, chips ----------

    private fun setGreeting() {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        findViewById<TextView>(R.id.greeting).text = when (hour) {
            in 5..11 -> "Good\nmorning"
            in 12..16 -> "Good\nafternoon"
            in 17..21 -> "Good\nevening"
            else -> "Night\ndrive?"
        }
        findViewById<TextView>(R.id.subGreeting).text = "Where are we heading today?"
    }

    private fun buildQuickActions() {
        val container = findViewById<LinearLayout>(R.id.quickActions)
        data class Action(val icon: Int, val title: String, val sub: String, val tint: Int, val run: () -> Unit)
        listOf(
            Action(R.drawable.ic_music, "Next song", "Skip in any\nmusic app", 0xFFC4B5FD.toInt()) { send("next song") },
            Action(R.drawable.ic_phone, "Call", "Pick SIM 1\nor SIM 2", 0xFF5EEAD4.toInt()) {
                input.setText("call ")
                input.setSelection(input.text.length)
                input.requestFocus()
                getSystemService(InputMethodManager::class.java).showSoftInput(input, 0)
            },
            Action(R.drawable.ic_navigation, "Next turn", "Straight from\nGoogle Maps", 0xFF93C5FD.toInt()) { send("when is the next turn") },
            Action(R.drawable.ic_clock, "Time", "And today's\ndate", 0xFFF0ABFC.toInt()) { send("what's the time") },
        ).forEach { a ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.glass_card)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                elevation = dp(4).toFloat()
                if (Build.VERSION.SDK_INT >= 28) { outlineSpotShadowColor = a.tint; outlineAmbientShadowColor = a.tint }
                isClickable = true
                setOnClickListener { a.run() }
            }
            val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(ImageView(this).apply {
                setImageResource(a.icon)
                setColorFilter(a.tint)
                setBackgroundResource(R.drawable.icon_tile)
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }, LinearLayout.LayoutParams(dp(40), dp(40)))
            top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            top.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_chevron)
                setColorFilter(0xFFE6E1FF.toInt())
                setBackgroundResource(R.drawable.pill)
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }, LinearLayout.LayoutParams(dp(26), dp(26)))
            card.addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            card.addView(TextView(this).apply {
                text = a.title
                setTextColor(Color.WHITE)
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(12), 0, dp(2))
            })
            card.addView(TextView(this).apply {
                text = a.sub
                setTextColor(0xFFB9B0E6.toInt())
                textSize = 13f
            })
            container.addView(card, LinearLayout.LayoutParams(dp(148), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(4); marginEnd = dp(6); topMargin = dp(4); bottomMargin = dp(6)
            })
        }
    }

    private fun buildChips() {
        val container = findViewById<LinearLayout>(R.id.chips)
        listOf(
            R.drawable.ic_music to "Next song",
            R.drawable.ic_stop to "Pause",
            R.drawable.ic_send to "Play",
            R.drawable.ic_sparkle to "What's playing",
            R.drawable.ic_navigation to "Next turn",
            R.drawable.ic_clock to "What's the time",
            R.drawable.ic_sparkle to "Help",
        ).forEach { (icon, label) ->
            val chip = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.pill)
                setPadding(dp(12), dp(8), dp(14), dp(8))
                isClickable = true
                setOnClickListener { send(if (label == "Next turn") "when is the next turn" else label) }
            }
            chip.addView(ImageView(this).apply {
                setImageResource(icon)
                setColorFilter(0xFFC4B5FD.toInt())
            }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(7) })
            chip.addView(TextView(this).apply {
                text = label
                setTextColor(0xFFE6E1FF.toInt())
                textSize = 13f
            })
            container.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) })
        }
    }

    private fun refreshSetup() {
        permissionsButton.visibility = if (missingPermissions().isEmpty()) View.GONE else View.VISIBLE
        notificationButton.visibility = if (JarvisNotificationListener.isEnabled(this)) View.GONE else View.VISIBLE
        batteryButton.visibility =
            if (getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) View.GONE
            else View.VISIBLE
        setupCard.visibility = if (
            permissionsButton.visibility == View.GONE &&
            notificationButton.visibility == View.GONE &&
            batteryButton.visibility == View.GONE
        ) View.GONE else View.VISIBLE
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQ_PERMISSIONS = 1
        private const val REQ_START = 2
        const val ACTION_START_DRIVING = "com.jarvis.drive.START_DRIVING"
    }
}
