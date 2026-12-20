package com.jarvis.drive

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Contact(val name: String, val number: String, val starred: Boolean = false)

/** What Jarvis can do on the phone. The Android versions live in PhoneActions.kt; tests use fakes. */
interface Phone {
    /** Everyone whose name could match [query] (loosely); [ContactMatcher] picks the right one. */
    fun findContacts(query: String): List<Contact>
    /** Every contact (for sound-alike matching when the exact name wasn't heard). */
    fun allContacts(): List<Contact> = emptyList()
    fun simCount(): Int
    fun placeCall(number: String, sim: Int?): Boolean
}

interface Media {
    fun next()
    fun previous()
    fun pause()
    fun play()
    fun volumeUp()
    fun volumeDown()
    /** Sets music volume to [percent] of the maximum. */
    fun setVolume(percent: Int) {}
    /** Current music volume as a percentage, or null if unknown. */
    fun volumePercent(): Int? = null
    fun nowPlaying(): String?
    /** True while a phone call is going on (volume then means call volume). */
    fun inCall(): Boolean = false
}

interface Navigation {
    /** False in the version without notification access. */
    fun supported(): Boolean = true
    fun canReadNavigation(): Boolean
    fun nextTurn(): String?
    /** "15 minutes and 6 kilometres to go…" from Google Maps, or null. */
    fun eta(): String? = null
}

/** New messages seen in notifications (full version only); kept in memory, never saved. */
interface Inbox {
    fun supported(): Boolean = false
    /** Unread messages as sentences ("WhatsApp from Amma: reached home"), oldest first; clears them. */
    fun takeUnread(): List<String> = emptyList()
}

/** Turns Google Maps' notification text into spoken arrival info. Pure text, so it's testable. */
object NavText {
    private val hr = Regex("(\\d+)\\s*(?:hr|hrs|hour|hours|h)\\b", RegexOption.IGNORE_CASE)
    private val min = Regex("(\\d+)\\s*(?:min|mins|minute|minutes)\\b", RegexOption.IGNORE_CASE)
    private val dist = Regex("(\\d+(?:[.,]\\d+)?)\\s*(km|m|mi|ft)\\b", RegexOption.IGNORE_CASE)
    private val clock = Regex("(\\d{1,2}:\\d{2}(?:\\s*[ap]\\.?m\\.?)?)", RegexOption.IGNORE_CASE)

    /**
     * [lines] are the notification's texts (title, text, sub-text…). Maps puts the distance to
     * the next turn in the title and "12 min · 4.5 km · 10:42 ETA" in another line: we use the
     * line that has minutes or an arrival time.
     */
    fun eta(lines: List<String>): String? {
        val line = lines.firstOrNull { min.containsMatchIn(it) || hr.containsMatchIn(it) || it.contains("ETA", true) || it.contains("arriv", true) }
            ?: return null
        val parts = mutableListOf<String>()
        val h = hr.find(line)?.groupValues?.get(1)?.toInt()
        val m = min.find(line)?.groupValues?.get(1)?.toInt()
        val time = listOfNotNull(
            h?.let { if (it == 1) "1 hour" else "$it hours" },
            m?.let { if (it == 1) "1 minute" else "$it minutes" },
        ).joinToString(" and ")
        if (time.isNotEmpty()) parts += time
        dist.findAll(line).lastOrNull()?.let { d ->
            val n = d.groupValues[1].replace(',', '.')
            val unit = when (d.groupValues[2].lowercase()) { "km" -> "kilometres"; "m" -> "metres"; "mi" -> "miles"; else -> "feet" }
            parts += "$n $unit"
        }
        val arrive = clock.find(line)?.groupValues?.get(1)?.replace(".", "")
        val sb = StringBuilder()
        if (parts.isNotEmpty()) sb.append("About ").append(parts.joinToString(", ")).append(" to go.")
        if (arrive != null) sb.append(if (sb.isEmpty()) "" else " ").append("You'll reach around ").append(arrive.uppercase().replace("AM", "A M").replace("PM", "P M").trim()).append(".")
        return sb.toString().ifEmpty { null }
    }
}

/** One calendar event (from the phone's calendars, e.g. your synced Google Calendar). */
data class Event(val title: String, val start: Long, val end: Long, val allDay: Boolean)

/** Reads the calendars on the phone. Nothing is copied or kept. */
interface Agenda {
    fun hasAccess(): Boolean = false
    /** Events that overlap [from, to), sorted by start. */
    fun events(from: Long, to: Long): List<Event> = emptyList()
}

/** Starts Google Maps navigation. */
interface Places {
    /** True if Maps opened; false if Jarvis had to show a "tap to start" notification instead. */
    fun navigate(place: String): Boolean = false
}

/** What the voice service should listen for after the reply has been spoken. */
enum class Listen {
    /** The always-on offline command listener. */
    COMMANDS,
    /** A contact name (accurate one-off recogniser). */
    NAME,
    /** Which of the offered contacts. */
    CHOICE,
    /** Anything (after "Jarvis"). */
    ANYTHING,
    /** A place to navigate to. */
    PLACE,
}

/**
 * What Jarvis says back, and what to do once it has finished saying it.
 * [afterSpeech] runs after the voice reply ends (so a call doesn't start mid-sentence).
 */
data class Reply(
    val speech: String?,
    val afterSpeech: (() -> Unit)? = null,
    val stopDrivingMode: Boolean = false,
    val listen: Listen = Listen.COMMANDS,
    /** true = go quiet and forget the chat ("stop"); false = wake up ("start"); null = no change. */
    val standby: Boolean? = null,
)

/** Picks the contact someone meant. "Amma" beats "Amma Ji"; two equally good matches => ask. */
object ContactMatcher {

    sealed class Result {
        object None : Result()
        data class One(val contact: Contact) : Result()
        data class Several(val options: List<Contact>) : Result()
    }

    /** Lowercase letters/digits only: "Amma ❤️" -> "amma", "Dr. Rao" -> "dr rao". */
    fun norm(s: String): String = s.lowercase()
        .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** 0 = exact, 1 = first name, 2 = whole word somewhere, 3 = starts with, 4 = contains, null = no. */
    fun score(query: String, name: String): Int? {
        val q = norm(query)
        val n = norm(name)
        if (q.isEmpty() || n.isEmpty()) return null
        if (n == q) return 0
        if (n.startsWith("$q ")) return 1
        if (" $n ".contains(" $q ")) return 2
        if (n.startsWith(q)) return 3
        if (n.contains(q)) return 4
        return null
    }

    fun match(query: String, contacts: List<Contact>): Result {
        val byName = contacts.groupBy { norm(it.name) }.map { (_, same) -> same.first() }
        val scored = byName.mapNotNull { c -> score(query, c.name)?.let { c to it } }
        if (scored.isEmpty()) return Result.None
        val best = scored.minOf { it.second }
        val top = scored.filter { it.second == best }.map { it.first }
        if (top.size == 1) return Result.One(top.first())
        // Several equally good: a starred (favourite) contact wins if it's the only one.
        val starred = top.filter { it.starred }
        if (starred.size == 1) return Result.One(starred.first())
        return Result.Several(top.sortedBy { it.name.length }.take(3))
    }

    /**
     * Sound-alike key, so an offline guess like "i'm a" still finds "Amma" and "rahool" finds
     * "Rahul": letters only, similar sounds merged, vowels made the same, doubles collapsed.
     */
    fun soundKey(s: String): String {
        var t = norm(s).replace(" ", "").replace("'", "")
        t = t.replace("ph", "f").replace("ck", "k").replace("q", "k").replace("x", "ks")
            .replace("z", "s").replace("w", "v").replace("bh", "b").replace("dh", "d")
            .replace("th", "t").replace("kh", "k").replace("gh", "g").replace("sh", "s").replace("ch", "c")
            .replace("ee", "i").replace("oo", "u")
        t = t.replace(Regex("[aeiouy]+"), "a").replace(Regex("(.)\\1+"), "$1")
        if (t.length > 1 && t.endsWith("h")) t = t.dropLast(1)
        return t
    }

    private fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        return d[a.length][b.length]
    }

    /** Best sound-alike contact for [query], or null if none is close enough. */
    fun soundsLike(query: String, contacts: List<Contact>): Result {
        val q = soundKey(query)
        if (q.length < 2) return Result.None
        val scored = contacts.groupBy { norm(it.name) }.map { it.value.first() }.mapNotNull { c ->
            // Compare with the whole name and with the first name.
            val keys = listOf(soundKey(c.name), soundKey(norm(c.name).split(" ").first()))
            val best = keys.minOf { k -> distance(q, k).toDouble() / maxOf(q.length, k.length) }
            if (best <= 0.34) c to best else null
        }
        if (scored.isEmpty()) return Result.None
        val top = scored.minOf { it.second }
        val tied = scored.filter { it.second == top }.map { it.first }
        return if (tied.size == 1) Result.One(tied.first()) else Result.Several(tied.sortedBy { it.name.length }.take(3))
    }

    /** The answer to "which one?": a name, part of a name, or "first/second/third". */
    fun choose(answer: String, options: List<Contact>): Contact? {
        val a = norm(CommandParser.nameFrom(answer)).removePrefix("the ").trim()
        val ordinals = listOf(
            setOf("first", "first one", "one", "1", "number one"),
            setOf("second", "second one", "two", "2", "number two"),
            setOf("third", "third one", "three", "3", "number three"),
        )
        ordinals.forEachIndexed { i, words -> if (a in words || a.removeSuffix(" one") in words) return options.getOrNull(i) }
        return when (val r = match(a, options)) {
            is Result.One -> r.contact
            is Result.Several -> r.options.firstOrNull { norm(it.name) == a }
            Result.None -> null
        }
    }
}

/**
 * The brain. Keeps nothing except, for a few seconds, a question it is waiting on
 * ("SIM 1 or SIM 2?" or "which Rahul?").
 */
class Assistant(
    private val phone: Phone,
    private val media: Media,
    private val navigation: Navigation,
    private val now: () -> Date = { Date() },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    /** Saves a new wake word (the only thing Jarvis keeps, as a setting). */
    private val onWakeWordChange: (String) -> Unit = {},
    private val inbox: Inbox = object : Inbox {},
    private val agenda: Agenda = object : Agenda {},
    private val places: Places = object : Places {},
) {
    private data class PendingCall(val contact: Contact, val askedAt: Long)
    private data class PendingChoice(val options: List<Contact>, val sim: Int?, val askedAt: Long)

    private var pending: PendingCall? = null
    private var choice: PendingChoice? = null
    private var wakeAskedAt: Long? = null

    val isWaitingForSim: Boolean get() = currentPending() != null
    val isWaitingForChoice: Boolean get() = currentChoice() != null
    val isWaitingForWakeWord: Boolean get() = wakeAskedAt != null

    /** [heard] are the speech recogniser's guesses, best first. Returns null to stay silent. */
    fun handle(heard: List<String>): Reply? = understand(heard)?.let { execute(it.second) }

    /** Picks the first guess that is a command right now: (what was heard, the command). */
    fun understand(heard: List<String>): Pair<String, Command>? {
        // Waiting for a new wake word: whatever you say next is it (unless "cancel").
        wakeAskedAt?.let { at ->
            if (clockMillis() - at <= PENDING_TIMEOUT_MS) {
                val text = heard.firstOrNull { it.isNotBlank() } ?: return null
                if (CommandParser.parse(text) == Command.Cancel) return text to Command.Cancel
                return text to Command.SetWakeWord(text.trim())
            }
            wakeAskedAt = null
        }
        // Waiting for "SIM 1 or SIM 2?": accept it however it's said ("go with SIM1", "the first one").
        if (currentPending() != null) {
            for (text in heard) {
                if (CommandParser.parse(text) == Command.Cancel) return text to Command.Cancel
                CommandParser.simAnswer(text)?.let { return text to Command.ChooseSim(it) }
            }
        }
        currentChoice()?.let { c ->
            for (text in heard) {
                if (CommandParser.parse(text) == Command.Cancel) return text to Command.Cancel
                ContactMatcher.choose(text, c.options)?.let { picked ->
                    return text to Command.Call(picked.name, c.sim)
                }
            }
        }
        for (text in heard) {
            val command = CommandParser.parse(text) ?: continue
            if (command is Command.ChooseSim && currentPending() == null) continue
            return text to command
        }
        return null
    }

    fun execute(command: Command): Reply? = when (command) {
        Command.NextSong -> { media.next(); Reply("Next.") }
        Command.PreviousSong -> { media.previous(); Reply("Previous.") }
        Command.Pause -> { media.pause(); Reply("Paused.") }
        Command.Play -> { media.play(); Reply("Playing.") }
        Command.VolumeUp -> {
            media.volumeUp(); Reply(if (media.inCall()) "Call volume up." else volumeSaid("Volume up"))
        }
        Command.VolumeDown -> {
            media.volumeDown(); Reply(if (media.inCall()) "Call volume down." else volumeSaid("Volume down"))
        }
        is Command.SetVolume -> { media.setVolume(command.percent); Reply(volumeSaid("Volume")) }
        Command.NowPlaying -> Reply(media.nowPlaying()?.let { "This is $it." } ?: "I can't see what's playing.")
        Command.Time -> Reply("It's ${SimpleDateFormat("h:mm a", Locale.ENGLISH).format(now())}.")
        Command.Date -> Reply("Today is ${SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now())}.")
        Command.NextTurn -> nextTurn()
        Command.Eta -> eta()
        is Command.Agenda -> agendaFor(command.day)
        Command.NextEvent -> nextEvent()
        is Command.Navigate -> navigate(command.place)
        Command.ReadMessages -> readMessages()
        is Command.Call -> call(command)
        is Command.ChooseSim -> chooseSim(command.sim)
        Command.Cancel -> if (currentPending() != null || currentChoice() != null || wakeAskedAt != null) {
            pending = null; choice = null; wakeAskedAt = null; Reply("Okay, cancelled.")
        } else null
        is Command.SetWakeWord -> setWakeWord(command.phrase)
        Command.StopDrivingMode -> {
            pending = null; choice = null
            Reply("Driving mode off. Drive safe.", stopDrivingMode = true)
        }
        Command.Help -> Reply(
            "You can say: next song, play music, pause music, volume up, call, " +
                "what's the time, what's on my calendar today, my next meeting, navigate home, when is the next turn, how long to reach, read my messages. Or say Jarvis, then anything. " +
                "Say stop to make me go quiet, and start to wake me up. " +
                "To change my wake word, say change wake word."
        )
        Command.Wake -> Reply("Yes?", listen = Listen.ANYTHING)
        Command.Standby -> {
            pending = null; choice = null
            Reply("Okay, going to sleep. Say ${CommandParser.wakeWord.replaceFirstChar { it.uppercase() }} wake up when you need me.", standby = true)
        }
        Command.Resume -> Reply("I'm back. Listening.", standby = false)
        Command.AskWhoToCall -> Reply("Who should I call?", listen = Listen.NAME)
    }

    private fun setWakeWord(phrase: String?): Reply {
        val clean = phrase?.let { CommandParser.normalizeWake(it) }.orEmpty()
        if (clean.isEmpty() || clean.split(" ").size > 5) {
            wakeAskedAt = clockMillis()
            return Reply("What should my new wake word be?", listen = Listen.ANYTHING)
        }
        wakeAskedAt = null
        onWakeWordChange(clean)
        return Reply("Done. Say $clean to wake me.")
    }

    /**
     * Didn't understand while waiting on a question: ask the question again, and keep waiting
     * (the conversation isn't forgotten). Returns null when nothing is pending.
     */
    fun notUnderstood(): Reply? {
        currentPending()?.let { p ->
            pending = p.copy(askedAt = clockMillis())
            return Reply("Sorry, SIM 1 or SIM 2?")
        }
        currentChoice()?.let { c ->
            choice = c.copy(askedAt = clockMillis())
            val names = c.options.map { it.name }
            return Reply("Sorry, which one? " + names.dropLast(1).joinToString(", ") + " or " + names.last() + "?", listen = Listen.CHOICE)
        }
        if (wakeAskedAt != null) return Reply("What should my new wake word be?", listen = Listen.ANYTHING)
        return null
    }

    private fun nextTurn(): Reply {
        if (!navigation.supported()) {
            return Reply("This version of Jarvis can't read Google Maps directions.")
        }
        if (!navigation.canReadNavigation()) {
            return Reply("To read directions, open Jarvis and turn on notification access.")
        }
        val turn = navigation.nextTurn() ?: return Reply("Google Maps isn't giving directions right now.")
        return Reply(turn)
    }

    private fun spokenTime(t: Long): String {
        val s = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(t)).replace(":00 ", " ")
        return s.replace("AM", "A M").replace("PM", "P M")
    }

    private fun dayStart(offset: Int): Long {
        val c = java.util.Calendar.getInstance()
        c.time = now()
        c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0)
        c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0)
        c.add(java.util.Calendar.DAY_OF_MONTH, offset)
        return c.timeInMillis
    }

    private fun agendaFor(day: Int): Reply {
        if (!agenda.hasAccess()) return Reply("I need calendar access. Open Jarvis and allow Calendar.")
        val from = dayStart(day)
        val events = agenda.events(from, dayStart(day + 1))
        val whenSaid = if (day == 0) "today" else "tomorrow"
        if (events.isEmpty()) return Reply("Nothing on your calendar $whenSaid.")
        val head = if (events.size == 1) "You have one event $whenSaid." else "You have ${events.size} events $whenSaid."
        val list = events.take(6).joinToString(" ") { e ->
            if (e.allDay) "All day: ${e.title}." else "${spokenTime(e.start)}: ${e.title}."
        }
        val more = if (events.size > 6) " And ${events.size - 6} more." else ""
        return Reply("$head $list$more")
    }

    private fun nextEvent(): Reply {
        if (!agenda.hasAccess()) return Reply("I need calendar access. Open Jarvis and allow Calendar.")
        val t = now().time
        val e = agenda.events(t, t + 7L * 24 * 3600 * 1000).firstOrNull { !it.allDay && it.start >= t - 60_000 }
            ?: return Reply("No events in the next 7 days.")
        val mins = ((e.start - t) / 60_000).coerceAtLeast(0)
        val inHow = when {
            mins < 1 -> "starting now"
            mins < 60 -> "in $mins minutes"
            mins < 180 -> "in ${mins / 60} hour${if (mins / 60 > 1) "s" else ""}" + (if (mins % 60 > 0) " ${mins % 60} minutes" else "")
            else -> null
        }
        val day = when {
            e.start < dayStart(1) -> ""
            e.start < dayStart(2) -> " tomorrow"
            else -> " on " + SimpleDateFormat("EEEE", Locale.ENGLISH).format(Date(e.start))
        }
        return Reply("Your next event is ${e.title}$day at ${spokenTime(e.start)}" + (inHow?.let { ", $it." } ?: "."))
    }

    private fun navigate(place: String?): Reply {
        val p = place?.trim().orEmpty()
        if (p.isEmpty()) return Reply("Where to?", listen = Listen.PLACE)
        val spoken = if (p == "home" || p == "work" || p == "office") p else p.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        return if (places.navigate(p)) Reply("Starting navigation to $spoken.")
        else Reply("Tap the notification to start navigation to $spoken.")
    }

    private fun volumeSaid(what: String): String =
        media.volumePercent()?.let { "$what, $it percent." } ?: "$what."

    private fun eta(): Reply {
        if (!navigation.supported()) return Reply("This version of Jarvis can't read Google Maps, so I can't tell the arrival time.")
        if (!navigation.canReadNavigation()) return Reply("To read Google Maps, open Jarvis and turn on notification access.")
        return Reply(navigation.eta() ?: "Google Maps isn't navigating right now.")
    }

    private fun readMessages(): Reply {
        if (!inbox.supported()) return Reply("This version of Jarvis can't read your messages.")
        val unread = inbox.takeUnread()
        if (unread.isEmpty()) return Reply("No new messages.")
        val shown = unread.takeLast(5)
        val head = if (unread.size == 1) "" else "${unread.size} new messages. "
        return Reply(head + shown.joinToString(" "))
    }

    private fun call(cmd: Command.Call): Reply {
        pending = null
        choice = null
        val digits = cmd.target.replace(" ", "")
        val contact = if (digits.matches(Regex("\\+?[0-9]{3,15}"))) {
            Contact(digits.chunked(1).joinToString(" "), digits)
        } else {
            val target = CommandParser.nameFrom(cmd.target).ifEmpty { cmd.target }
            val exact = ContactMatcher.match(target, phone.findContacts(target))
            val r = if (exact == ContactMatcher.Result.None) ContactMatcher.soundsLike(target, phone.allContacts()) else exact
            when (r) {
                ContactMatcher.Result.None -> {
                    val name = target.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                    return Reply("I couldn't find $name in your contacts. Who should I call?", listen = Listen.NAME)
                }
                is ContactMatcher.Result.Several -> {
                    choice = PendingChoice(r.options, cmd.sim, clockMillis())
                    val names = r.options.map { it.name }
                    val spoken = names.dropLast(1).joinToString(", ") + " or " + names.last()
                    return Reply("$spoken?", listen = Listen.CHOICE)
                }
                is ContactMatcher.Result.One -> r.contact
            }
        }

        val sims = phone.simCount()
        val sim = cmd.sim
        return when {
            sim != null && sims >= 2 -> dial(contact, sim)
            sim != null && sim > 1 -> Reply("You have only one SIM. Calling ${contact.name}.", afterSpeech = { phone.placeCall(contact.number, null) })
            sims >= 2 -> {
                pending = PendingCall(contact, clockMillis())
                Reply("Calling ${contact.name}. SIM 1 or SIM 2?")
            }
            else -> Reply("Calling ${contact.name}.", afterSpeech = { phone.placeCall(contact.number, null) })
        }
    }

    private fun chooseSim(sim: Int): Reply? {
        val p = currentPending() ?: return null
        if (sim > phone.simCount()) return Reply("There's no SIM $sim. Say SIM 1, or cancel.")
        pending = null
        return dial(p.contact, sim)
    }

    private fun dial(contact: Contact, sim: Int) =
        Reply("Calling ${contact.name} from SIM $sim.", afterSpeech = { phone.placeCall(contact.number, sim) })

    private fun currentPending(): PendingCall? {
        val p = pending ?: return null
        if (clockMillis() - p.askedAt > PENDING_TIMEOUT_MS) {
            pending = null
            return null
        }
        return p
    }

    private fun currentChoice(): PendingChoice? {
        val c = choice ?: return null
        if (clockMillis() - c.askedAt > PENDING_TIMEOUT_MS) {
            choice = null
            return null
        }
        return c
    }

    companion object {
        const val PENDING_TIMEOUT_MS = 60_000L
    }
}
