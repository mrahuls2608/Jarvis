package com.jarvis.drive

/** Everything Jarvis understands. Pure Kotlin, no Android, so it is unit-tested. */
sealed class Command {
    object NextSong : Command()
    object PreviousSong : Command()
    object Pause : Command()
    object Play : Command()
    object VolumeUp : Command()
    object VolumeDown : Command()
    /** "volume 50", "max volume", "half volume". */
    data class SetVolume(val percent: Int) : Command()
    object NowPlaying : Command()
    object Time : Command()
    object Date : Command()
    object NextTurn : Command()
    /** How long / how far to the destination. */
    object Eta : Command()
    /** Today's (0) or tomorrow's (1) events. */
    data class Agenda(val day: Int) : Command()
    object NextEvent : Command()
    /** Start Google Maps navigation; null = ask where. */
    data class Navigate(val place: String?) : Command()
    /** Read out new messages (WhatsApp, SMS…). */
    object ReadMessages : Command()
    data class Call(val target: String, val sim: Int? = null) : Command()
    data class ChooseSim(val sim: Int) : Command()
    object Cancel : Command()
    object StopDrivingMode : Command()
    object Help : Command()
    /** Just "Jarvis": listen for whatever comes next. */
    object Wake : Command()
    /** Just "call": ask who. */
    object AskWhoToCall : Command()
    /** "Stop": go quiet and forget the chat, but keep listening for "start". */
    object Standby : Command()
    /** "Start": wake up again. */
    object Resume : Command()
    /** "Change wake word to …" (phrase null = ask for it). */
    data class SetWakeWord(val phrase: String?) : Command()
}

object CommandParser {

    /** Your own wake word ("Jarvis" by default; "daddy's home", anything). "Jarvis" always works too. */
    @Volatile var wakeWord: String = "jarvis"
        set(value) { field = normalizeWake(value).ifEmpty { "jarvis" } }

    fun normalizeWake(s: String): String = s.lowercase().replace("’", "'")
        .replace(Regex("[^a-z0-9' ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** True if the sentence starts with the wake word (or "Jarvis"). */
    /** While asleep: does this wake Jarvis? "start", "wake up", or the wake word anywhere in a short sentence. */
    fun wakesUp(raw: String): Boolean {
        val t = normalizeWake(raw)
        if (t.isEmpty()) return false
        val words = t.split(" ")
        if (Regex("\\b(?:wake ?up|wakeup|start|resume)\\b").containsMatchIn(t) && words.size <= 8) return true
        val names = listOf(wakeWord, "jarvis").distinct()
        return names.any { n -> Regex("(?:^| )" + Regex.escape(n) + "(?: |$)").containsMatchIn(t) }
    }

    fun isAddressed(raw: String): Boolean {
        val t = normalizeWake(raw)
        return listOf(wakeWord, "jarvis", "hey jarvis", "ok jarvis", "hey $wakeWord", "ok $wakeWord")
            .any { t == it || t.startsWith("$it ") }
    }

    private val wakeChangeRegex = Regex(
        "^(?:please )?(?:change|set|update|make|switch)(?: my| the| your)? (?:a?wake(?: ?up)?(?: key ?word| word| call| phrase| name| command)?|key ?word|activation word|hot ?word|trigger word|call ?sign|name)(?: to| as| into)?(?: (.+))?$"
    )

    /** Lenient answer to "SIM 1 or SIM 2?": "go with SIM1", "the first one", "sim one please", "2". */
    fun simAnswer(raw: String): Int? {
        val t = normalizeWake(raw).replace(Regex("\\b(sim|seem|sym|cim|sin)(\\d)"), "$1 $2")
        val words = t.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 8) return null
        val one = setOf("1", "one", "won", "first", "1st")
        val two = setOf("2", "two", "second", "2nd")
        val simWords = setOf("sim", "seem", "sym", "cim", "sin", "sims", "some")
        val hasSim = words.any { it in simWords }
        val ones = words.count { it in one }
        val twos = words.count { it in two } + if (hasSim) words.count { it == "to" || it == "too" } else 0
        if (words.any { it == "second" || it == "2nd" }) return 2
        if (words.any { it == "first" || it == "1st" }) return 1
        if (ones > 0 && twos == 0) return 1
        if (twos > 0 && ones == 0) return 2
        return null
    }

    private val fillerPrefixes = listOf(
        "hey jarvis", "ok jarvis", "okay jarvis", "hi jarvis", "jarvis",
        "please", "can you", "could you", "would you", "will you", "i want to", "i wanna",
        "hey", "ok", "okay",
    )

    private const val SIM_WORD = "(?:sim|seem|sym|cim|sin|sims|some)"
    private const val ONE = "(?:1|one|won|first|1st)"
    private const val TWO = "(?:2|two|to|too|second|2nd)"

    private val simOnlyRegex = Regex(
        "^(?:go with |go on |go for |choose |select |take |pick |dial with |call with |call from |call on |use |using |on |via |with |from |through )?(?:the )?(?:$SIM_WORD\\s*(?:card\\s*)?(?:number\\s*)?)?($ONE|$TWO)(?: sim| one)?$"
    )
    private val callRegex = Regex(
        "^(?:(?:please |can you |could you |will you |just )?(?:make a call to|make a call|place a call to|give a call to|give a ring to|call up|call to|calls|called|calling|call|kall|kal|cal|phone|dial|ring|connect me to|connect to|get me|talk to))\\s+(.+)$"
    )
    private val trailingSimRegex = Regex(
        "\\s+(?:on|using|with|from|via|through|by)\\s+(?:the\\s+)?$SIM_WORD\\s*($ONE|$TWO)$"
    )
    private val trailingSimRegex2 = Regex("\\s+$SIM_WORD\\s*($ONE|$TWO)$")

    /** "to the airport please" -> "airport"; "my home" / "house" -> "home"; "my office" -> "office". */
    fun placeFrom(raw: String): String {
        var t = normalizeWake(raw)
        Regex("^(?:navigate|take me|directions|drive me|go)(?: to)? ").find(t)?.let { t = t.substring(it.range.last + 1) }
        t = t.replace(Regex("^(?:to |the |my )+"), "").replace(Regex("\\s+(?:please|now)$"), "").trim()
        return when (t) {
            "house", "home", "my house", "my place" -> "home"
            "office", "my office", "work", "workplace" -> t.removePrefix("my ").let { if (it == "workplace") "work" else it }
            else -> t
        }
    }

    /** "calls amma", "call to amma please", "amma" -> "amma" (the answer to "Who should I call?"). */
    fun nameFrom(raw: String): String {
        var t = normalizeWake(raw)
        callRegex.matchEntire(t)?.let { t = it.groupValues[1] }
        t = t.replace(Regex("^(?:to |the |my )+"), "")
            .replace(Regex("\\s+(?:please|now|na|ji please)$"), "")
            .trim()
        return t
    }

    fun normalize(raw: String): String {
        var s = raw.lowercase()
            .replace("’", "'")
            .replace(Regex("[^a-z0-9' +]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val custom = wakeWord
        if (custom != "jarvis") {
            for (w in listOf("hey $custom", "ok $custom", custom)) {
                if (s == w) return ""
                if (s.startsWith("$w ")) { s = s.removePrefix("$w ").trim(); break }
            }
        }
        var changed = true
        while (changed) {
            changed = false
            for (p in fillerPrefixes) {
                if (s == p) return ""
                if (s.startsWith("$p ")) {
                    s = s.removePrefix("$p ").trim(); changed = true
                }
            }
        }
        s = s.removeSuffix(" please").removeSuffix(" jarvis").trim()
        return s
    }

    fun parse(raw: String): Command? = parseExact(raw) ?: findInside(raw)

    /**
     * Finds a command inside a longer sentence, e.g. "can you play music now" or
     * "Jarvis call Amma right now". Only safe commands: a stray "stop" or "no" inside
     * other talk must not stop Jarvis or cancel a call.
     */
    private fun findInside(raw: String): Command? {
        val words = normalize(raw).split(" ").filter { it.isNotBlank() }
        if (words.size < 2 || words.size > 12) return null
        // "... call <name>": the call word must come early, and not "call you/me back".
        val callAt = words.indexOfFirst { it in setOf("call", "dial", "phone", "ring") }
        if (callAt in 1..3 && callAt < words.size - 1 && words[callAt + 1] !in setOf("you", "me", "back", "it", "later")) {
            (parseExact(words.drop(callAt).joinToString(" ")) as? Command.Call)?.let { return it }
        }
        for (len in words.size - 1 downTo 1) {
            for (start in 0..words.size - len) {
                val cmd = parseExact(words.subList(start, start + len).joinToString(" ")) ?: continue
                if (cmd is Command.Call || cmd in unsafeInside || cmd is Command.ChooseSim || cmd is Command.SetWakeWord) continue
                if (len == 1 && cmd !in setOf(Command.Pause, Command.Play, Command.Time, Command.Date)) continue
                return cmd
            }
        }
        return null
    }

    private val unsafeInside = setOf(
        Command.Standby, Command.Resume, Command.Cancel, Command.StopDrivingMode,
        Command.Wake, Command.AskWhoToCall, Command.Help,
    )

    /**
     * Commands Jarvis may act on as soon as the words are clear (stable for a moment),
     * without waiting for you to go silent. Not names, and nothing that stops or renames Jarvis.
     */
    fun canActEarly(raw: String): Boolean = normalize(raw).split(" ").size >= 2 && when (val c = parseExact(raw)) {
        null, is Command.Call, Command.AskWhoToCall, is Command.Navigate, is Command.Agenda, Command.Wake, is Command.SetWakeWord,
        Command.Standby, Command.Resume, Command.StopDrivingMode, Command.Help -> false
        else -> true
    }

    /** Simple commands Jarvis may act on before you've finished (no names, nothing that stops it). */
    fun isQuickCommand(raw: String): Boolean = when (parseExact(raw)) {
        Command.NextSong, Command.PreviousSong, Command.VolumeUp, Command.VolumeDown,
        Command.Time, Command.Date, Command.NowPlaying, Command.NextTurn -> true
        else -> false
    }

    private fun parseExact(raw: String): Command? {
        val plain = raw.lowercase().replace(Regex("[^a-z0-9' ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (plain.matches(Regex("(?:(?:hey|ok|okay|hi|hello) )?jarvis"))) return Command.Wake
        val wake = wakeWord
        if (plain == wake || plain == "hey $wake" || plain == "ok $wake") return Command.Wake
        wakeChangeRegex.matchEntire(plain)?.let { m ->
            return Command.SetWakeWord(m.groupValues[1].trim().ifEmpty { null })
        }
        val s = normalize(raw)
        if (s.isEmpty()) return null
        wakeChangeRegex.matchEntire(s)?.let { m ->
            return Command.SetWakeWord(m.groupValues[1].trim().ifEmpty { null })
        }
        if (s in setOf("call", "make a call", "phone call", "call someone", "make a phone call")) return Command.AskWhoToCall

        // Stop / start Jarvis itself (check before "stop music").
        if (s in setOf("stop", "stop listening", "stop jarvis", "be quiet", "go to sleep", "sleep", "quiet")) return Command.Standby
        if (s.matches(Regex("(?:(?:you can |please |now )?(?:go to |go )?sleep|take a (?:nap|break)|stop listening|be quiet|keep quiet)(?: .*)?")) &&
            !s.matches(Regex(".*\\b(?:music|song|songs)\\b.*"))
        ) return Command.Standby
        if (s in setOf("start", "start listening", "start jarvis", "wake up", "wakeup", "wake", "start again", "come back",
                "get up", "wake up jarvis", "jarvis wake up", "jarvis wakeup", "are you there", "you there")
        ) return Command.Resume
        if (s.matches(Regex("(?:stop|exit|end|close|quit|turn off|switch off|disable) (?:the )?(?:driving mode|drive mode|assistant)")) ||
            s in setOf("goodbye", "bye", "bye bye", "driving mode off")
        ) return Command.StopDrivingMode

        if (s in setOf("cancel", "cancel it", "cancel call", "cancel the call", "never mind", "nevermind",
                "no", "don't call", "dont call", "do not call", "forget it", "leave it")
        ) return Command.Cancel

        simOnlyRegex.matchEntire(s)?.let { return Command.ChooseSim(simNumber(it.groupValues[1])) }

        callRegex.matchEntire(s)?.let { m ->
            var target = m.groupValues[1].trim()
            var sim: Int? = null
            val simMatch = trailingSimRegex.find(target) ?: trailingSimRegex2.find(target)
            if (simMatch != null) {
                sim = simNumber(simMatch.groupValues[1])
                target = target.substring(0, simMatch.range.first).trim()
            }
            target = target.removePrefix("to ").removePrefix("my ").removePrefix("contact ").trim()
                .removeSuffix(" please").removeSuffix(" right now").removeSuffix(" now").removeSuffix(" immediately")
                .removeSuffix(" for me").trim()
            if (target.isNotEmpty() && target !in setOf("it", "him", "her", "them")) {
                return Command.Call(target, sim)
            }
        }

        if (s in setOf("help", "what can you do", "what can i say", "commands")) return Command.Help

        if (s.matches(Regex("(?:play )?(?:the )?next(?: song| track| one| music)?|go next|(?:play )?(?:another|a different|different) song|change song|skip(?: this| it| song| this song| the song| track)?|change (?:the )?(?:song|track)|play (?:the )?next (?:song|track)|go to (?:the )?next (?:song|track)?"))
        ) return Command.NextSong

        if (s.matches(Regex("(?:play )?(?:the )?(?:previous|last|prior)(?: song| track| one)?|go back(?: a song)?|back|go to (?:the )?previous (?:song|track)?|replay(?: song)?"))
        ) return Command.PreviousSong

        if (s.matches(Regex("pause(?: the)?(?: music| song| it| track)?|stop(?: the)?(?: music| song| songs| playing| it)|mute(?: (?:the )?music)?"))
        ) return Command.Pause

        if (s.matches(Regex("play|resume|continue|unpause|play (?:the )?(?:music|song|songs|it)|play (?:a|some) (?:song|songs|music)|start (?:the )?music|resume (?:the )?music|resume (?:the )?(?:music|song|it)|start (?:the )?(?:music|song)|continue (?:the )?(?:music|song)"))
        ) return Command.Play

        if (s.matches(Regex("(?:(?:a )?(?:little |bit |a bit )?louder|increase|raise|volume (?:up|increase|high|higher)|(?:increase|raise) (?:the )?(?:volume|sound)|turn (?:it |the volume |the sound )?up|sound up|more volume|too low|can't hear|cant hear|call volume up)(?: a bit| a little| please)?"))
        ) return Command.VolumeUp

        if (s.matches(Regex("(?:quieter|softer|decrease|reduce|lower|volume (?:down|decrease|reduce|low|lower)|(?:decrease|reduce|lower) (?:the )?(?:volume|sound)|turn (?:it |the volume |the sound )?down|sound down|less volume|too loud|call volume down)(?: a bit| a little| please)?"))
        ) return Command.VolumeDown

        // Set the volume to a level: "volume 50", "volume to fifty percent", "max volume", "half volume".
        run {
            val levels = mapOf("max" to 100, "maximum" to 100, "full" to 100, "half" to 50, "medium" to 50,
                "minimum" to 10, "min" to 10, "zero" to 0, "mute" to 0)
            val numWords = mapOf("ten" to 10, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
                "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90, "hundred" to 100, "one hundred" to 100)
            val m = Regex("^(?:set |make |put |turn )?(?:the )?(?:volume|sound)(?: to| at| on)? (.+?)(?: percent| per cent|%)?$").matchEntire(s)
                ?: Regex("^(max|maximum|full|half|medium|minimum|min) (?:volume|sound)$").matchEntire(s)
            if (m != null) {
                val v = m.groupValues[1].trim()
                val pct = v.toIntOrNull() ?: numWords[v] ?: levels[v]
                if (pct != null && pct in 0..100) return Command.SetVolume(pct)
            }
        }
        run {
            val w = s.split(" ")
            if (w.size <= 7 && w.any { it in setOf("volume", "sound", "audio", "loud", "louder", "quieter", "softer") }) {
                val up = setOf("up", "increase", "increased", "raise", "high", "higher", "more", "louder", "full", "max", "maximum", "boost", "plus")
                val down = setOf("down", "decrease", "decreased", "reduce", "reduced", "lower", "low", "less", "quieter", "softer", "minimum", "min", "minus")
                val u = w.count { it in up }; val d = w.count { it in down }
                if (u > d) return Command.VolumeUp
                if (d > u) return Command.VolumeDown
            }
        }

        if (s.matches(Regex("(?:what|which|whats|what's)(?: is)? (?:song|this song|the song|playing|is playing|song is (?:this|playing)|this)(?: song)?|(?:what|which) song is (?:this|playing)|now playing|who is singing|whats playing|what's playing|song name|which song|what's this song|whats this song"))
        ) return Command.NowPlaying

        // Calendar: "what's on my calendar today", "any meetings tomorrow", "my next meeting".
        if (s.matches(Regex("(?:when is |what is |what's |whats )?(?:my |the )?next (?:meeting|event|appointment|call on my calendar)(?: .*)?")))
            return Command.NextEvent
        if (s.matches(Regex(".*\\b(?:calendar|events?|meetings?|schedule|agenda|appointments?)\\b.*")) &&
            !s.matches(Regex("^(?:call|dial|phone|ring) .*")) ||
            s.matches(Regex("(?:what's|whats|what is|what do i have|anything) on (?:for )?(?:today|tomorrow)|what do i have (?:today|tomorrow)|am i free (?:today|tomorrow)"))
        ) return Command.Agenda(if (Regex("\\btomorrow\\b").containsMatchIn(s)) 1 else 0)

        // Navigation: "navigate home", "take me to Phoenix Mall", "directions to office", "go home".
        Regex("^(?:please )?(?:navigate|start navigation|take me|route me|drive me|(?:(?:give|get) me )?(?:directions|navigation|the way) to)(?: to)?(?: (.+))?$").matchEntire(s)?.let {
            return Command.Navigate(placeFrom(it.groupValues[1]).ifEmpty { null })
        }
        if (s in setOf("go home", "go to home", "go to office", "go to work", "lets go home", "let's go home", "take me home")) {
            return Command.Navigate(placeFrom(s.substringAfter("go ").removePrefix("to ").removePrefix("home").ifEmpty { "home" }))
        }

        // "How much time to reach", "when will I reach", "ETA", "how far is it", "how much more time".
        if (s.matches(Regex(".*\\b(?:eta|arrival|arrive|arriving|reach|reaching|destination|remaining|left to go|to go)\\b.*")) &&
            !s.matches(Regex(".*\\b(?:call|song|music)\\b.*")) ||
            s.matches(Regex("(?:how (?:much|many) (?:more )?(?:time|minutes|kilometres|kilometers|km)|how long|how far)(?: (?:more|left|is it|still|now|will it take|does it take|to go))*"))
        ) return Command.Eta

        if (s.matches(Regex(".*\\b(?:read|any|new|check|who)\\b.*\\b(?:messages?|whatsapp|texts?|sms|messaged|texted)\\b.*")) ||
            s in setOf("messages", "my messages", "whatsapp", "read it", "read message", "read messages")
        ) return Command.ReadMessages

        if (Regex("\\bturn\\b").containsMatchIn(s) && Regex("\\b(?:next|when|where|which|how far)\\b").containsMatchIn(s) ||
            s.matches(Regex(".*\\b(?:directions?|next instruction|where do i go|where should i go|next exit)\\b.*"))
        ) return Command.NextTurn

        if (s.matches(Regex(".*\\b(?:what|whats|what's|tell me|say|check|know)\\b.*\\btime\\b.*")) && !s.contains("how much time") ||
            s.matches(Regex("(?:the )?(?:time|time now|current time|time please|clock)"))
        )
            return Command.Time

        if (s.matches(Regex(".*\\b(?:what|whats|what's|tell me|which)\\b.*\\b(?:date|day|today)\\b.*")) ||
            s in setOf("date", "today's date", "todays date", "today", "date please", "day today")
        )
            return Command.Date

        return null
    }

    private fun simNumber(word: String): Int = when (word) {
        "1", "one", "won", "first", "1st" -> 1
        else -> 2
    }
}
