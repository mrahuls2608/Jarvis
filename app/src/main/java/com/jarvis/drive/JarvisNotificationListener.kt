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
        if (sbn.packageName in MESSAGE_APPS) { onMessage(sbn); return }
        if (sbn.packageName !in NAV_APPS) return
        val text = directionsFrom(sbn.notification) ?: return
        currentDirections = text
        currentEta = etaFrom(sbn.notification)
        currentKey = sbn.key
    }

    /** A new chat message: keep it in memory (max 20) and tell driving mode, which may read it out. */
    private fun onMessage(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        val extras = n.extras ?: return
        var sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        var text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        // Chat apps put the newest message last in MessagingStyle.
        val msgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (msgs != null && msgs.isNotEmpty()) {
            val last = msgs.last() as? android.os.Bundle
            last?.getCharSequence("text")?.toString()?.let { text = it.trim() }
            last?.getCharSequence("sender")?.toString()?.takeIf { it.isNotBlank() }?.let { from ->
                val conv = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
                sender = if (conv != null && conv != from) "$from in $conv" else from
            }
        }
        if (sender.isEmpty() || text.isEmpty()) return
        if (Regex("^\\d+ new messages?$|checking for new messages|^\\d+ messages from", RegexOption.IGNORE_CASE).containsMatchIn(text)) return
        val id = "$sender|$text"
        synchronized(seen) {
            if (!seen.add(id)) return
            if (seen.size > 60) seen.remove(seen.first())
        }
        val app = APP_NAMES[sbn.packageName] ?: "Message"
        val sentence = "$app from $sender: ${text.take(200)}."
        synchronized(unread) {
            unread += sentence
            while (unread.size > 20) unread.removeAt(0)
        }
        onNewMessage?.invoke(sentence)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.key == currentKey) {
            currentDirections = null
            currentEta = null
            currentKey = null
        }
    }

    override fun onListenerDisconnected() {
        currentEta = null
        synchronized(unread) { unread.clear() }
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
        @Volatile var currentEta: String? = null
            private set

        private val MESSAGE_APPS = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "com.google.android.apps.messaging", "com.android.mms",
            "com.vivo.message", "org.telegram.messenger", "com.samsung.android.messaging",
        )
        private val APP_NAMES = mapOf(
            "com.whatsapp" to "WhatsApp", "com.whatsapp.w4b" to "WhatsApp Business",
            "org.telegram.messenger" to "Telegram",
        )
        private val seen = LinkedHashSet<String>()
        private val unread = mutableListOf<String>()

        /** Set by driving mode while it runs; null otherwise (then messages are only kept in memory). */
        @Volatile var onNewMessage: ((String) -> Unit)? = null

        /** Unread messages, oldest first; reading them clears them. */
        fun takeUnread(): List<String> = synchronized(unread) { unread.toList().also { unread.clear() } }

        /** Forget all messages (when driving mode stops). */
        fun forgetMessages() = synchronized(unread) { unread.clear(); synchronized(seen) { seen.clear() } }

        fun etaFrom(n: Notification): String? {
            val e = n.extras ?: return null
            val lines = listOf(Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT, Notification.EXTRA_TEXT,
                Notification.EXTRA_BIG_TEXT, Notification.EXTRA_TITLE, Notification.EXTRA_SUMMARY_TEXT)
                .mapNotNull { e.getCharSequence(it)?.toString() }
            return NavText.eta(lines)
        }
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
