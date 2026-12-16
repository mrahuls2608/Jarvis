package com.jarvis.drive

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Lets Jarvis control other apps' music and see Google Maps' turn-by-turn notification.
 * It looks only at navigation apps' notifications, keeps just the latest direction in memory,
 * and forgets it as soon as navigation ends. Nothing is written to storage.
 */
class JarvisNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() {
        try {
            activeNotifications?.forEach { onNotificationPosted(it) }
        } catch (_: SecurityException) {
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in NAV_APPS) return
        val text = directionsFrom(sbn.notification) ?: return
        currentDirections = text
        currentKey = sbn.key
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == currentKey) {
            currentDirections = null
            currentKey = null
        }
    }

    override fun onListenerDisconnected() {
        currentDirections = null
        currentKey = null
    }

    companion object {
        private val NAV_APPS = setOf(
            "com.google.android.apps.maps",
            "com.google.android.apps.mapslite",
            "com.waze",
        )

        @Volatile var currentDirections: String? = null
            private set
        @Volatile private var currentKey: String? = null

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, JarvisNotificationListener::class.java)
            return enabled.split(":").any { ComponentName.unflattenFromString(it) == me }
        }

        /** Turns "300 m" / "Turn left onto MG Road" into one sentence that reads well aloud. */
        fun directionsFrom(n: Notification): String? {
            // Only the ongoing navigation notification, not "traffic ahead" style alerts.
            if (n.flags and Notification.FLAG_ONGOING_EVENT == 0) return null
            val extras = n.extras ?: return null
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim()
            val parts = listOfNotNull(title, text).filter { it.isNotEmpty() }.distinct()
            if (parts.isEmpty()) return null
            return speakable(parts.joinToString(". "))
        }

        fun speakable(s: String): String = s
            .replace(Regex("(\\d)\\s*km\\b"), "$1 kilometres")
            .replace(Regex("(\\d)\\s*m\\b"), "$1 metres")
            .replace(Regex("(\\d)\\s*mi\\b"), "$1 miles")
            .replace(Regex("(\\d)\\s*ft\\b"), "$1 feet")
            .let { if (it.endsWith(".")) it else "$it." }
    }
}
