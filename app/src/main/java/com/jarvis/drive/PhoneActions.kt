package com.jarvis.drive

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.KeyEvent

/** Reads contacts and places calls. Looks things up only when asked; keeps nothing. */
class AndroidPhone(private val context: Context) : Phone {

    private fun has(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override fun allContacts(): List<Contact> {
        if (!has(Manifest.permission.READ_CONTACTS)) return emptyList()
        val out = mutableListOf<Contact>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.STARRED), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                out += Contact(name, number, starred = c.getInt(2) == 1)
            }
        }
        return out.distinctBy { it.name }
    }

    override fun findContacts(query: String): List<Contact> {
        if (!has(Manifest.permission.READ_CONTACTS)) return emptyList()
        // Search loosely on the first word; ContactMatcher then picks the best one.
        val first = ContactMatcher.norm(query).split(" ").firstOrNull { it.isNotEmpty() } ?: return emptyList()
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
            ContactsContract.CommonDataKinds.Phone.TYPE,
            ContactsContract.CommonDataKinds.Phone.STARRED,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        data class Row(val contact: Contact, val primary: Boolean, val type: Int)
        val rows = mutableListOf<Row>()
        context.contentResolver.query(uri, projection, selection, arrayOf("%$first%"), null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                rows += Row(Contact(name, number, starred = c.getInt(4) == 1), c.getInt(2) == 1, c.getInt(3))
            }
        }
        // One number per person: primary, then mobile, then whatever came first.
        return rows.groupBy { it.contact.name }.map { (_, numbers) ->
            (numbers.firstOrNull { it.primary }
                ?: numbers.firstOrNull { it.type == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE }
                ?: numbers.first()).contact
        }
    }

    /** Calling SIMs, sorted by slot so "SIM 1" really is the first slot. */
    private fun simAccounts(): List<PhoneAccountHandle> {
        if (!has(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val accounts = telecom.callCapablePhoneAccounts
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val telephony = context.getSystemService(TelephonyManager::class.java)
                val subs = context.getSystemService(SubscriptionManager::class.java)
                accounts.sortedBy { handle ->
                    val subId = telephony.getSubscriptionId(handle)
                    subs.getActiveSubscriptionInfo(subId)?.simSlotIndex ?: Int.MAX_VALUE
                }
            } else accounts
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    override fun simCount(): Int = simAccounts().size

    override fun placeCall(number: String, sim: Int?): Boolean {
        if (!has(Manifest.permission.CALL_PHONE)) return false
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            val extras = Bundle()
            if (sim != null) {
                simAccounts().getOrNull(sim - 1)?.let {
                    extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it)
                }
            }
            telecom.placeCall(Uri.fromParts("tel", number, null), extras)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}

/** Controls whatever app is playing music (Spotify, YouTube Music, ...). */
class AndroidMedia(private val context: Context) : Media {

    private val audio = context.getSystemService(AudioManager::class.java)

    /** Needs notification access; without it we fall back to media buttons. */
    private fun controller(): MediaController? = if (!BuildConfig.NOTIFICATION_ACCESS) null else try {
        val msm = context.getSystemService(MediaSessionManager::class.java)
        val sessions = msm.getActiveSessions(ComponentName(context, JarvisNotificationListener::class.java))
        sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
    } catch (e: SecurityException) {
        null
    }

    private fun pressKey(code: Int) {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    override fun next() {
        controller()?.transportControls?.skipToNext() ?: pressKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    override fun previous() {
        controller()?.transportControls?.skipToPrevious() ?: pressKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    override fun pause() {
        controller()?.transportControls?.pause() ?: pressKey(KeyEvent.KEYCODE_MEDIA_PAUSE)
    }

    override fun play() {
        controller()?.transportControls?.play() ?: pressKey(KeyEvent.KEYCODE_MEDIA_PLAY)
    }

    override fun inCall() = audio.mode == AudioManager.MODE_IN_CALL

    /**
     * During a real phone call this changes the call volume; otherwise the music volume.
     * (Hands-free Bluetooth mic mode also counts as "communication", so music changes too then.)
     */
    private fun streams(): List<Int> = when (audio.mode) {
        AudioManager.MODE_IN_CALL -> listOf(AudioManager.STREAM_VOICE_CALL)
        AudioManager.MODE_IN_COMMUNICATION -> listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_VOICE_CALL)
        else -> listOf(AudioManager.STREAM_MUSIC)
    }

    /** Moves the volume by about 2 steps (about a tenth of the range), and shows the volume bar. */
    private fun step(up: Boolean) {
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        for (st in streams()) {
            val max = audio.getStreamMaxVolume(st).coerceAtLeast(1)
            val cur = audio.getStreamVolume(st)
            // About a fifth of the range per step (at least 2 steps), so you can hear the change.
            val by = maxOf(2, (max + 2) / 5)
            val target = (if (up) cur + by else cur - by).coerceIn(0, max)
            try {
                audio.setStreamVolume(st, target, AudioManager.FLAG_SHOW_UI)
            } catch (e: SecurityException) { /* Do Not Disturb can refuse it */ }
            if (audio.getStreamVolume(st) == cur && target != cur) {
                // Some phones ignore setStreamVolume; nudge it instead.
                repeat(by) {
                    audio.adjustStreamVolume(st, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
            }
        }
        val music = AudioManager.STREAM_MUSIC
        Diag.lastAction = "Volume ${if (up) "up" else "down"}: music $before → ${audio.getStreamVolume(music)} of ${audio.getStreamMaxVolume(music)}" +
            (if (audio.mode != AudioManager.MODE_NORMAL) " (phone audio mode ${audio.mode})" else "")
    }

    override fun setVolume(percent: Int) {
        val st = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(st)
        val target = (max * percent.coerceIn(0, 100) + 50) / 100
        runCatching { audio.setStreamVolume(st, target, AudioManager.FLAG_SHOW_UI) }
        Diag.lastAction = "Set volume to $percent%: now ${audio.getStreamVolume(st)} of $max"
    }

    override fun volumePercent(): Int? {
        val st = AudioManager.STREAM_MUSIC
        val max = audio.getStreamMaxVolume(st).takeIf { it > 0 } ?: return null
        return (audio.getStreamVolume(st) * 100 + max / 2) / max
    }

    override fun volumeUp() = step(true)

    override fun volumeDown() = step(false)

    override fun nowPlaying(): String? {
        val meta = controller()?.metadata ?: return null
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
        return if (artist.isNullOrBlank()) title else "$title by $artist"
    }
}

/** Reads the turn Google Maps is showing in its notification. */
class AndroidNavigation(private val context: Context) : Navigation {
    override fun supported() = BuildConfig.NOTIFICATION_ACCESS
    override fun canReadNavigation() = supported() && JarvisNotificationListener.isEnabled(context)
    override fun nextTurn(): String? = JarvisNotificationListener.currentDirections
    override fun eta(): String? = JarvisNotificationListener.currentEta
}

/** New messages from notifications (full version only). Nothing is saved. */
class AndroidInbox(private val context: Context) : Inbox {
    override fun supported() = BuildConfig.NOTIFICATION_ACCESS && JarvisNotificationListener.isEnabled(context)
    override fun takeUnread(): List<String> = JarvisNotificationListener.takeUnread()
}

/**
 * Reads the calendars synced to this phone (your Google Calendar included) — no sign-in,
 * works offline. Reads only when you ask; nothing is copied or kept.
 */
class AndroidAgenda(private val context: Context) : Agenda {
    override fun hasAccess() =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun events(from: Long, to: Long): List<Event> {
        if (!hasAccess()) return emptyList()
        val out = mutableListOf<Event>()
        val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon().let {
            android.content.ContentUris.appendId(it, from)
            android.content.ContentUris.appendId(it, to)
            it.build()
        }
        val projection = arrayOf(
            android.provider.CalendarContract.Instances.TITLE,
            android.provider.CalendarContract.Instances.BEGIN,
            android.provider.CalendarContract.Instances.END,
            android.provider.CalendarContract.Instances.ALL_DAY,
        )
        val visible = "${android.provider.CalendarContract.Instances.VISIBLE} = 1 AND " +
            "${android.provider.CalendarContract.Instances.STATUS} != ${android.provider.CalendarContract.Instances.STATUS_CANCELED}"
        try {
            context.contentResolver.query(uri, projection, visible, null,
                "${android.provider.CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "Busy"
                    var start = c.getLong(1)
                    var end = c.getLong(2)
                    val allDay = c.getInt(3) == 1
                    if (allDay) {
                        // All-day events are stored in UTC midnight; move them to local midnight.
                        val tz = java.util.TimeZone.getDefault()
                        start -= tz.getOffset(start); end -= tz.getOffset(end)
                        if (end <= from || start >= to) continue
                    }
                    out += Event(title, start, end, allDay)
                }
            }
        } catch (e: SecurityException) {
            return emptyList()
        }
        return out.sortedWith(compareBy({ !it.allDay }, { it.start })).distinctBy { it.title to it.start }
    }
}

/** Starts turn-by-turn navigation in Google Maps. */
class AndroidPlaces(private val context: Context) : Places {
    override fun navigate(place: String): Boolean {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW,
            Uri.parse("google.navigation:q=" + Uri.encode(place))).apply {
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            val maps = "com.google.android.apps.maps"
            if (runCatching { context.packageManager.getPackageInfo(maps, 0) }.isSuccess) setPackage(maps)
        }
        // Android lets an app open another app only while it's on screen. Otherwise: a notification to tap.
        if (JarvisSession.appVisible) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("nav", "Start navigation",
            android.app.NotificationManager.IMPORTANCE_HIGH))
        val pi = android.app.PendingIntent.getActivity(context, 7, intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val n = android.app.Notification.Builder(context, "nav")
            .setSmallIcon(R.drawable.ic_navigation)
            .setContentTitle("Tap to start navigation")
            .setContentText(place.replaceFirstChar { it.uppercase() })
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(7, n) }
        return false
    }
}
