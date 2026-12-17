package com.jarvis.drive

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Contact(val name: String, val number: String, val starred: Boolean = false)

/** What Jarvis can do on the phone. The Android versions live in PhoneActions.kt; tests use fakes. */
interface Phone {
    /** Everyone whose name could match [query] (loosely); [ContactMatcher] picks the right one. */
    fun findContacts(query: String): List<Contact>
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
    fun nowPlaying(): String?
    /** True while a phone call is going on (volume then means call volume). */
    fun inCall(): Boolean = false
}

interface Navigation {
    /** False in the version without notification access. */
    fun supported(): Boolean = true
    fun canReadNavigation(): Boolean
    fun nextTurn(): String?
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

    /** The answer to "which one?": a name, part of a name, or "first/second/third". */
    fun choose(answer: String, options: List<Contact>): Contact? {
        val a = norm(answer).removePrefix("call ").removePrefix("the ").trim()
        val ordinals = listOf(
            setOf("first", "first one", "one", "1", "number one"),
            setOf("second", "second one", "two", "2", "number two"),
            setOf("third", "third one", "three", "3", "number three"),
        )
        ordinals.forEachIndexed { i, words -> if (a in words) return options.getOrNull(i) }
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
) {
    private data class PendingCall(val contact: Contact, val askedAt: Long)
    private data class PendingChoice(val options: List<Contact>, val sim: Int?, val askedAt: Long)

    private var pending: PendingCall? = null
    private var choice: PendingChoice? = null
    private var wakeAskedAt: Long? = null

    val isWaitingForSim: Boolean get() = currentPending() != null
    val isWaitingForChoice: Boolean get() = currentChoice() != null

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
            media.volumeUp(); Reply(if (media.inCall()) "Call volume up." else "Volume up.")
        }
        Command.VolumeDown -> {
            media.volumeDown(); Reply(if (media.inCall()) "Call volume down." else "Volume down.")
        }
        Command.NowPlaying -> Reply(media.nowPlaying()?.let { "This is $it." } ?: "I can't see what's playing.")
        Command.Time -> Reply("It's ${SimpleDateFormat("h:mm a", Locale.ENGLISH).format(now())}.")
        Command.Date -> Reply("Today is ${SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now())}.")
        Command.NextTurn -> nextTurn()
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
                "what's the time, or when is the next turn. Or say Jarvis, then anything. " +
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

    private fun call(cmd: Command.Call): Reply {
        pending = null
        choice = null
        val digits = cmd.target.replace(" ", "")
        val contact = if (digits.matches(Regex("\\+?[0-9]{3,15}"))) {
            Contact(digits.chunked(1).joinToString(" "), digits)
        } else {
            when (val r = ContactMatcher.match(cmd.target, phone.findContacts(cmd.target))) {
                ContactMatcher.Result.None -> {
                    val name = cmd.target.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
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
