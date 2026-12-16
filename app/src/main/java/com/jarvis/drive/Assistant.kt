package com.jarvis.drive

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Contact(val name: String, val number: String)

/** What Jarvis can do on the phone. The Android versions live in PhoneActions.kt; tests use fakes. */
interface Phone {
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
}

interface Navigation {
    fun canReadNavigation(): Boolean
    fun nextTurn(): String?
}

/**
 * What Jarvis says back, and what to do once it has finished saying it.
 * [afterSpeech] runs after the voice reply ends (so a call doesn't start mid-sentence).
 */
data class Reply(
    val speech: String?,
    val afterSpeech: (() -> Unit)? = null,
    val stopDrivingMode: Boolean = false,
)

/**
 * The brain. Keeps nothing except, for a few seconds, the call that is waiting for "SIM 1 or SIM 2".
 */
class Assistant(
    private val phone: Phone,
    private val media: Media,
    private val navigation: Navigation,
    private val now: () -> Date = { Date() },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private data class PendingCall(val contact: Contact, val askedAt: Long)

    private var pending: PendingCall? = null

    val isWaitingForSim: Boolean get() = currentPending() != null

    /** [heard] are the speech recogniser's guesses, best first. Returns null to stay silent. */
    fun handle(heard: List<String>): Reply? = understand(heard)?.let { execute(it.second) }

    /** Picks the first guess that is a command right now: (what was heard, the command). */
    fun understand(heard: List<String>): Pair<String, Command>? {
        for (text in heard) {
            val command = CommandParser.parse(text) ?: continue
            if (command is Command.ChooseSim && currentPending() == null) continue
            return text to command
        }
        return null
    }

    fun execute(command: Command): Reply? = when (command) {
        Command.NextSong -> { media.next(); null }
        Command.PreviousSong -> { media.previous(); null }
        Command.Pause -> { media.pause(); null }
        Command.Play -> { media.play(); null }
        Command.VolumeUp -> { media.volumeUp(); null }
        Command.VolumeDown -> { media.volumeDown(); null }
        Command.NowPlaying -> Reply(media.nowPlaying()?.let { "This is $it." } ?: "I can't see what's playing right now.")
        Command.Time -> Reply("It's ${SimpleDateFormat("h:mm a", Locale.ENGLISH).format(now())}.")
        Command.Date -> Reply("Today is ${SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now())}.")
        Command.NextTurn -> nextTurn()
        is Command.Call -> call(command)
        is Command.ChooseSim -> chooseSim(command.sim)
        Command.Cancel -> if (currentPending() != null) {
            pending = null; Reply("Okay, cancelled.")
        } else null
        Command.StopDrivingMode -> { pending = null; Reply("Driving mode off. Drive safe.", stopDrivingMode = true) }
        Command.Help -> Reply(
            "You can say: next song, previous song, pause, play, volume up, call and a name, " +
                "what's the time, or when is the next turn."
        )
    }

    private fun nextTurn(): Reply {
        if (!navigation.canReadNavigation()) {
            return Reply("To read directions, open Jarvis and turn on notification access.")
        }
        val turn = navigation.nextTurn() ?: return Reply("Google Maps isn't giving directions right now.")
        return Reply(turn)
    }

    private fun call(cmd: Command.Call): Reply {
        pending = null
        val digits = cmd.target.replace(" ", "")
        val contact = if (digits.matches(Regex("\\+?[0-9]{3,15}"))) {
            Contact(digits.chunked(1).joinToString(" "), digits)
        } else {
            val matches = phone.findContacts(cmd.target)
            if (matches.isEmpty()) {
                val name = cmd.target.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                return Reply("I couldn't find $name in your contacts.")
            }
            val names = matches.map { it.name }.distinct()
            val exact = matches.firstOrNull { it.name.equals(cmd.target, ignoreCase = true) }
            if (exact == null && names.size > 1) {
                val list = names.take(3)
                val spoken = if (list.size == 2) "${list[0]} and ${list[1]}"
                else list.dropLast(1).joinToString(", ") + " and " + list.last()
                return Reply("I found $spoken. Say call and the full name.")
            }
            exact ?: matches.first()
        }

        val sims = phone.simCount()
        val sim = cmd.sim
        return when {
            sim != null && sims >= 2 -> dial(contact, sim)
            sim != null && sim > 1 -> Reply("You have only one SIM. Calling ${contact.name}.", afterSpeech = { phone.placeCall(contact.number, null) })
            sims >= 2 -> {
                pending = PendingCall(contact, clockMillis())
                Reply("Call ${contact.name} from SIM 1 or SIM 2?")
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

    companion object {
        const val PENDING_TIMEOUT_MS = 20_000L
    }
}
