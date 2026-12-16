package com.jarvis.drive

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var startButton: Button
    private lateinit var statusText: TextView
    private lateinit var logText: TextView
    private lateinit var permissionsButton: Button
    private lateinit var notificationButton: Button
    private lateinit var batteryButton: Button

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
        startButton = findViewById(R.id.startButton)
        statusText = findViewById(R.id.statusText)
        logText = findViewById(R.id.logText)
        permissionsButton = findViewById(R.id.permissionsButton)
        notificationButton = findViewById(R.id.notificationButton)
        batteryButton = findViewById(R.id.batteryButton)

        startButton.setOnClickListener { toggleDrivingMode() }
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

    /** Long-press the app icon -> "Start driving": starts listening straight away. */
    private fun handleShortcut(intent: Intent?) {
        if (intent?.action == ACTION_START_DRIVING && !DrivingService.isRunning) {
            intent.action = null
            toggleDrivingMode()
        }
    }

    override fun onResume() {
        super.onResume()
        DrivingService.onUpdate = { refresh() }
        refresh()
    }

    override fun onPause() {
        DrivingService.onUpdate = null
        super.onPause()
    }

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
        startForegroundService(Intent(this, DrivingService::class.java))
        startButton.postDelayed({ refresh() }, 300)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
        if (requestCode == REQ_START && Manifest.permission.RECORD_AUDIO !in missingPermissions()) {
            toggleDrivingMode()
        }
    }

    private fun refresh() {
        val running = DrivingService.isRunning
        startButton.text = if (running) "STOP" else "START"
        startButton.setBackgroundResource(if (running) R.drawable.button_stop else R.drawable.button_start)
        statusText.text = if (running) {
            "Listening. Try: \"next song\", \"call Mom\", \"what's the time\", \"when is the next turn\"."
        } else {
            "Tap START before you drive. Then just talk."
        }
        logText.text = DrivingService.recentLines.joinToString("\n")

        val missing = missingPermissions()
        permissionsButton.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        notificationButton.visibility =
            if (JarvisNotificationListener.isEnabled(this)) View.GONE else View.VISIBLE
        val power = getSystemService(PowerManager::class.java)
        batteryButton.visibility =
            if (power.isIgnoringBatteryOptimizations(packageName)) View.GONE else View.VISIBLE
        findViewById<View>(R.id.setupTitle).visibility =
            if (permissionsButton.visibility == View.GONE &&
                notificationButton.visibility == View.GONE &&
                batteryButton.visibility == View.GONE
            ) View.GONE else View.VISIBLE
    }

    companion object {
        private const val REQ_PERMISSIONS = 1
        private const val REQ_START = 2
        const val ACTION_START_DRIVING = "com.jarvis.drive.START_DRIVING"
    }
}
