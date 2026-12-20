package com.jarvis.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar

class CommandParserTest {

    private fun p(s: String) = CommandParser.parse(s)

    @Test fun music() {
        assertEquals(Command.NextSong, p("go to the next song"))
        assertEquals(Command.NextSong, p("Next song"))
        assertEquals(Command.NextSong, p("Jarvis, skip"))
        assertEquals(Command.NextSong, p("play next song please"))
        assertEquals(Command.PreviousSong, p("previous song"))
        assertEquals(Command.PreviousSong, p("go back"))
        assertEquals(Command.Pause, p("pause"))
        assertEquals(Command.Pause, p("stop the music"))
        assertEquals(Command.Play, p("play"))
        assertEquals(Command.Play, p("resume music"))
        assertEquals(Command.VolumeUp, p("volume up"))
        assertEquals(Command.VolumeDown, p("turn it down"))
        assertEquals(Command.NowPlaying, p("what song is this"))
    }

    @Test fun calls() {
        assertEquals(Command.Call("rahul"), p("call Rahul"))
        assertEquals(Command.Call("mom"), p("Call mom."))
        assertEquals(Command.Call("rahul sharma"), p("hey jarvis call to Rahul Sharma"))
        assertEquals(Command.Call("priya", 2), p("call Priya on SIM 2"))
        assertEquals(Command.Call("priya", 1), p("call priya using sim one"))
        assertEquals(Command.Call("dad", 2), p("call dad sim two"))
        assertEquals(Command.Call("98765 43210"), p("dial 98765 43210"))
    }

    @Test fun simAnswers() {
        assertEquals(Command.ChooseSim(1), p("SIM 1"))
        assertEquals(Command.ChooseSim(1), p("sim one"))
        assertEquals(Command.ChooseSim(2), p("SIM 2"))
        assertEquals(Command.ChooseSim(2), p("seem two"))
        assertEquals(Command.ChooseSim(2), p("sim to"))
        assertEquals(Command.ChooseSim(1), p("first"))
        assertEquals(Command.ChooseSim(2), p("second sim"))
        assertEquals(Command.ChooseSim(2), p("use sim 2"))
    }

    @Test fun questions() {
        assertEquals(Command.Time, p("What is the time?"))
        assertEquals(Command.Time, p("what time is it"))
        assertEquals(Command.Time, p("tell me the time"))
        assertEquals(Command.Date, p("what's the date today"))
        assertEquals(Command.NextTurn, p("when is the next turn"))
        assertEquals(Command.NextTurn, p("where do I turn next"))
        assertEquals(Command.NextTurn, p("directions"))
    }

    @Test fun control() {
        assertEquals(Command.Cancel, p("cancel"))
        assertEquals(Command.StopDrivingMode, p("stop driving mode"))
        assertEquals(Command.Standby, p("stop listening"))
        assertEquals(Command.Standby, p("Jarvis stop"))
        assertEquals(Command.Standby, p("stop"))
        assertEquals(Command.Resume, p("start"))
        assertEquals(Command.Resume, p("hey jarvis start"))
        assertEquals(Command.Pause, p("stop music"))
        assertEquals(Command.Help, p("what can you do"))
    }

    @Test fun ignoresChatter() {
        assertNull(p("I think we should get lunch after this"))
        assertNull(p("the weather is nice"))
        assertEquals(Command.Wake, p("jarvis"))
        assertNull(p(""))
    }

    @Test
    fun recogniserStyleText() {
        assertEquals(Command.Play, p("Play music."))
        assertEquals(Command.Play, p("Play Music"))
        assertEquals(Command.Pause, p("Stop music."))
        assertEquals(Command.Call("amma"), p("Call Amma."))
        assertEquals(Command.Call("amma"), p("Call Amma right now"))
        assertEquals(Command.Time, p("What's the time?"))
    }

    @Test
    fun commandsInsideSentences() {
        assertEquals(Command.Play, p("can you play music now"))
        assertEquals(Command.Pause, p("jarvis just stop the music"))
        assertEquals(Command.NextSong, p("okay go to the next song quickly"))
        assertEquals(Command.Call("amma"), p("jarvis please call amma"))
        assertEquals(Command.Call("ravi"), p("can you call ravi"))
        assertEquals(Command.VolumeUp, p("turn the volume up a little"))
    }

    @Test
    fun chatterInsideSentencesIsSafe() {
        assertNull(p("I will call you back later"))
        assertNull(p("we should stop at the petrol pump"))
        assertNull(p("no I don't think so"))
        assertNull(p("let's start the car"))
    }

    @Test
    fun quickCommands() {
        assertTrue(CommandParser.isQuickCommand("next song"))
        assertTrue(CommandParser.isQuickCommand("what's the time"))
        assertFalse(CommandParser.isQuickCommand("stop"))
        assertFalse(CommandParser.isQuickCommand("call"))
        assertFalse(CommandParser.isQuickCommand("play"))
    }

    @Test
    fun simAnswersAnyWay() {
        assertEquals(1, CommandParser.simAnswer("go with SIM1"))
        assertEquals(1, CommandParser.simAnswer("Go with sim one."))
        assertEquals(2, CommandParser.simAnswer("the second one"))
        assertEquals(2, CommandParser.simAnswer("SIM 2 please"))
        assertEquals(2, CommandParser.simAnswer("sim to"))
        assertEquals(1, CommandParser.simAnswer("first"))
        assertNull(CommandParser.simAnswer("what is the time"))
        assertEquals(Command.ChooseSim(1), p("go with sim 1"))
    }

    @Test
    fun earlyAction() {
        assertTrue(CommandParser.canActEarly("increase the volume"))
        assertTrue(CommandParser.canActEarly("play music"))
        assertFalse(CommandParser.canActEarly("call amma"))
        assertFalse(CommandParser.canActEarly("stop"))
        assertFalse(CommandParser.canActEarly("change wake word"))
        assertFalse(CommandParser.canActEarly("hello there"))
    }

    @Test
    fun customWakeWord() {
        try {
            CommandParser.wakeWord = "Daddy's home"
            assertEquals(Command.Wake, p("daddy's home"))
            assertEquals(Command.NextSong, p("Daddy's home, next song"))
            assertTrue(CommandParser.isAddressed("daddy's home play music"))
            assertTrue(CommandParser.isAddressed("Jarvis play music"))
            assertFalse(CommandParser.isAddressed("play music"))
            assertEquals(Command.Wake, p("jarvis"))
        } finally {
            CommandParser.wakeWord = "jarvis"
        }
    }

    @Test
    fun changeWakeWordByVoice() {
        assertEquals(Command.SetWakeWord("friday"), p("change wake word to Friday"))
        assertEquals(Command.SetWakeWord("daddy's home"), p("Jarvis, change the wake up call to daddy's home"))
        assertEquals(Command.SetWakeWord(null), p("change wake word"))
        assertEquals(Command.SetWakeWord("friday"), p("change the wake up keyword to Friday"))
        assertEquals(Command.SetWakeWord("friday"), p("set keyword as friday"))
        assertEquals(Command.SetWakeWord("xyz"), p("change awake word to xyz"))
        assertEquals(Command.SetWakeWord(null), p("change the wake up keyword"))
    }

    @Test
    fun volumeAnyWay() {
        for (t in listOf("increase", "increase the volume", "volume increase", "raise the volume", "louder", "a bit louder", "sound up", "turn it up"))
            assertEquals(t, Command.VolumeUp, p(t))
        for (t in listOf("reduce", "reduce the volume", "volume reduce", "decrease", "lower the volume", "too loud", "sound down", "turn it down"))
            assertEquals(t, Command.VolumeDown, p(t))
    }
}

class AssistantTest {

    private class FakePhone(var sims: Int) : Phone {
        val contacts = listOf(
            Contact("Mom", "111"), Contact("Rahul Sharma", "222"), Contact("Rahul Kumar", "333"), Contact("Priya", "444"),
            Contact("Amma ❤️", "555"), Contact("Amma Ji", "666"), Contact("Ammachi", "777"),
        )
        val calls = mutableListOf<Pair<String, Int?>>()
        override fun findContacts(query: String) =
            contacts.filter { it.name.contains(query.split(" ").first(), ignoreCase = true) }
        override fun simCount() = sims
        override fun placeCall(number: String, sim: Int?): Boolean { calls += number to sim; return true }
    }

    private class FakeMedia : Media {
        val actions = mutableListOf<String>()
        override fun next() { actions += "next" }
        override fun previous() { actions += "previous" }
        override fun pause() { actions += "pause" }
        override fun play() { actions += "play" }
        override fun volumeUp() { actions += "up" }
        override fun volumeDown() { actions += "down" }
        override fun nowPlaying() = "Kesariya by Arijit Singh"
    }

    private class FakeNav(var enabled: Boolean = true, var turn: String? = null) : Navigation {
        override fun canReadNavigation() = enabled
        override fun nextTurn() = turn
    }

    private lateinit var phone: FakePhone
    private lateinit var media: FakeMedia
    private lateinit var nav: FakeNav
    private var clock = 0L
    private lateinit var jarvis: Assistant

    @Before fun setUp() {
        phone = FakePhone(sims = 2)
        media = FakeMedia()
        nav = FakeNav()
        clock = 1_000_000L
        val fixedTime = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 16, 16, 35, 0) }.time
        jarvis = Assistant(phone, media, nav, now = { fixedTime }, clockMillis = { clock })
    }

    private fun say(vararg heard: String) = jarvis.handle(heard.toList())

    @Test fun musicCommandsAnswerOutLoud() {
        assertEquals("Next.", say("next song")!!.speech)
        assertEquals("Playing.", say("play music")!!.speech)
        assertEquals("Paused.", say("pause music")!!.speech)
        assertEquals("Volume up.", say("volume up")!!.speech)
        assertEquals(listOf("next", "play", "pause", "up"), media.actions)
    }

    @Test fun simAnswerAfterAMishearing() {
        say("call amma")
        assertNull(jarvis.understand(listOf("go with seem wand")))
        assertEquals("Sorry, SIM 1 or SIM 2?", jarvis.notUnderstood()!!.speech)
        clock += 45_000 // still remembered 45 s later
        val reply = say("Go with SIM1.")!!
        assertEquals("Calling Amma ❤️ from SIM 1.", reply.speech)
        reply.afterSpeech!!.invoke()
        assertEquals(1, phone.calls.single().second)
    }

    @Test fun wakeWordChangedByVoice() {
        var saved: String? = null
        val j = Assistant(phone, media, nav, clockMillis = { clock }, onWakeWordChange = { saved = it })
        assertEquals("What should my new wake word be?", j.handle(listOf("change wake word"))!!.speech)
        assertEquals("Done. Say daddy's home to wake me.", j.handle(listOf("Daddy's home"))!!.speech)
        assertEquals("daddy's home", saved)
        CommandParser.wakeWord = "jarvis"
    }

    @Test fun usesSecondGuessWhenFirstIsGibberish() {
        assertEquals("Next.", say("nest on", "next song")!!.speech)
        assertEquals(listOf("next"), media.actions)
    }

    @Test fun ammaCallsAmmaNotAmmaJi() {
        val reply = say("call amma")!!
        assertEquals("Calling Amma ❤️. SIM 1 or SIM 2?", reply.speech)
        say("sim one")!!.afterSpeech!!.invoke()
        assertEquals(listOf("555" to 1), phone.calls)
    }

    @Test fun ammaJiStillReachable() {
        say("call amma ji on sim 2")!!.afterSpeech!!.invoke()
        assertEquals(listOf("666" to 2), phone.calls)
    }

    @Test fun ambiguousNameIsAskedByVoiceAndAnswered() {
        val q = say("call rahul")!!
        assertEquals(Listen.CHOICE, q.listen)
        assertTrue(q.speech!!.contains("Rahul Kumar") && q.speech!!.contains("Rahul Sharma"))
        assertEquals("Calling Rahul Sharma. SIM 1 or SIM 2?", say("sharma")!!.speech)
    }

    @Test fun ambiguousNameAnsweredWithFirst() {
        say("call rahul")
        assertEquals("Calling Rahul Kumar. SIM 1 or SIM 2?", say("the first one")!!.speech)
    }

    @Test fun bareCallAsksWho() {
        val r = say("call")!!
        assertEquals("Who should I call?", r.speech)
        assertEquals(Listen.NAME, r.listen)
    }

    @Test fun wakeWordListensForAnything() {
        assertEquals(Listen.ANYTHING, say("hey jarvis")!!.listen)
    }

    @Test fun callAsksForSimThenDials() {
        assertEquals("Calling Mom. SIM 1 or SIM 2?", say("call mom")!!.speech)
        assertTrue(jarvis.isWaitingForSim)
        val reply = say("SIM 2")!!
        assertEquals("Calling Mom from SIM 2.", reply.speech)
        assertTrue(phone.calls.isEmpty()) // waits until the sentence is spoken
        reply.afterSpeech!!.invoke()
        assertEquals(listOf("111" to 2), phone.calls)
    }

    @Test fun simInSameSentence() {
        val reply = say("call priya on sim 1")!!
        reply.afterSpeech!!.invoke()
        assertEquals(listOf("444" to 1), phone.calls)
    }

    @Test fun singleSimCallsDirectly() {
        phone.sims = 1
        val reply = say("call mom")!!
        assertEquals("Calling Mom.", reply.speech)
        reply.afterSpeech!!.invoke()
        assertEquals(listOf("111" to null), phone.calls)
    }

    @Test fun unknownContact() {
        assertEquals("I couldn't find Bob in your contacts. Who should I call?", say("call bob")!!.speech)
    }

    @Test fun simWithoutPendingCallIsIgnored() {
        assertNull(say("sim one"))
        assertNull(say("to"))
    }

    @Test fun cancelPendingCall() {
        say("call mom")
        assertEquals("Okay, cancelled.", say("cancel")!!.speech)
        assertNull(say("sim 1"))
        assertTrue(phone.calls.isEmpty())
    }

    @Test fun pendingCallExpires() {
        say("call mom")
        clock += Assistant.PENDING_TIMEOUT_MS + 1
        assertNull(say("sim 1"))
    }

    @Test fun time() {
        assertEquals("It's 4:35 PM.", say("what's the time")!!.speech)
        assertEquals("Today is Wednesday, 16 December.", say("what's the date")!!.speech)
    }

    @Test fun nextTurn() {
        assertEquals("Google Maps isn't giving directions right now.", say("when is the next turn")!!.speech)
        nav.turn = "300 metres. Turn left onto MG Road."
        assertEquals("300 metres. Turn left onto MG Road.", say("when is the next turn")!!.speech)
        nav.enabled = false
        assertEquals("To read directions, open Jarvis and turn on notification access.", say("next turn")!!.speech)
    }

    @Test fun nowPlaying() {
        assertEquals("This is Kesariya by Arijit Singh.", say("what's playing")!!.speech)
    }

    @Test fun chatterIsIgnored() {
        assertNull(say("so anyway I told him"))
        assertTrue(media.actions.isEmpty())
    }

    @Test fun stop() {
        assertTrue(say("stop driving mode")!!.stopDrivingMode)
    }

    @Test fun volumeLoosely() {
        for (t in listOf("turn up the volume", "volume up please", "increase the volume", "please increase volume",
                "make the sound louder", "volume plus", "volume high")) {
            assertEquals(t, Command.VolumeUp, CommandParser.parse(t))
        }
        for (t in listOf("turn down the volume", "reduce the volume", "volume down", "lower volume please",
                "make the sound lower", "decrease the sound", "volume low")) {
            assertEquals(t, Command.VolumeDown, CommandParser.parse(t))
        }
    }

    @Test fun sleepAndWake() {
        CommandParser.wakeWord = "jarvis"
        assertEquals(Command.Standby, CommandParser.parse("sleep until I say jarvis wake up"))
        assertEquals(Command.Standby, CommandParser.parse("go to sleep"))
        assertEquals(Command.Standby, CommandParser.parse("jarvis sleep"))
        assertTrue(CommandParser.wakesUp("Jarvis wakeup"))
        assertTrue(CommandParser.wakesUp("Jarvis, wake up."))
        assertTrue(CommandParser.wakesUp("hey jarvis"))
        assertTrue(CommandParser.wakesUp("wake up"))
        assertFalse(CommandParser.wakesUp("so anyway I told him"))
        CommandParser.wakeWord = "daddy's home"
        assertTrue(CommandParser.wakesUp("daddy's home"))
        assertTrue(CommandParser.wakesUp("okay daddy's home wake up"))
        assertTrue(CommandParser.wakesUp("jarvis wake up"))
        CommandParser.wakeWord = "jarvis"
    }

    @Test fun doesNotCutYouOff() {
        assertFalse(CommandParser.canActEarly("play"))
        assertFalse(CommandParser.canActEarly("increase"))
        assertTrue(CommandParser.canActEarly("next song"))
    }

    @Test fun callWordsAreStripped() {
        assertEquals("amma", CommandParser.nameFrom("calls amma"))
        assertEquals("amma", CommandParser.nameFrom("call to amma please"))
        assertEquals("amma", CommandParser.nameFrom("Amma"))
        assertEquals(Command.Call("amma"), CommandParser.parse("calls amma"))
        assertEquals(Command.Call("amma"), CommandParser.parse("please call amma"))
    }

    @Test fun fromSimOne() {
        for (t in listOf("from sim1", "from sim 1", "from SIM one", "sim one", "use sim 1", "via sim one", "one", "first one")) {
            assertEquals(t, 1, CommandParser.simAnswer(t))
        }
        for (t in listOf("from sim2", "sim two", "second", "use sim to")) assertEquals(t, 2, CommandParser.simAnswer(t))
    }

    @Test fun soundAlikeNames() {
        val all = listOf(Contact("Amma", "1"), Contact("Rahul Kumar", "2"), Contact("Papa", "3"))
        assertEquals(ContactMatcher.Result.One(all[0]), ContactMatcher.soundsLike("i'm a", all))
        assertEquals(ContactMatcher.Result.One(all[1]), ContactMatcher.soundsLike("rahool", all))
        assertEquals(ContactMatcher.Result.One(all[2]), ContactMatcher.soundsLike("pappa", all))
        assertEquals(ContactMatcher.Result.None, ContactMatcher.soundsLike("weather", all))
    }

    @Test fun etaAndMessagesCommands() {
        for (t in listOf("how much time to reach", "how long to reach", "when will I reach", "what's the ETA",
                "how much more time", "how far is it", "how much time left")) {
            assertEquals(t, Command.Eta, CommandParser.parse(t))
        }
        for (t in listOf("read my messages", "any new messages", "who messaged me", "read whatsapp")) {
            assertEquals(t, Command.ReadMessages, CommandParser.parse(t))
        }
        assertEquals(Command.Time, CommandParser.parse("what time is it now"))
        assertEquals(Command.Date, CommandParser.parse("which day is today"))
    }

    @Test fun etaFromMaps() {
        assertEquals("About 12 minutes, 4.5 kilometres to go. You'll reach around 10:42.",
            NavText.eta(listOf("300 m", "Turn left onto MG Road", "12 min · 4.5 km · 10:42 ETA")))
        assertEquals("About 1 hour and 5 minutes, 62 kilometres to go. You'll reach around 6:30 P M.",
            NavText.eta(listOf("1 hr 5 min (62 km) · Arrive 6:30 pm")))
        assertNull(NavText.eta(listOf("300 m", "Turn left onto MG Road")))
    }

    @Test fun setVolumeLevel() {
        assertEquals(Command.SetVolume(50), CommandParser.parse("volume 50"))
        assertEquals(Command.SetVolume(50), CommandParser.parse("set volume to fifty percent"))
        assertEquals(Command.SetVolume(100), CommandParser.parse("max volume"))
        assertEquals(Command.SetVolume(100), CommandParser.parse("full volume"))
        assertEquals(Command.SetVolume(50), CommandParser.parse("half volume"))
        assertEquals(Command.SetVolume(10), CommandParser.parse("volume minimum"))
        assertEquals(Command.VolumeUp, CommandParser.parse("volume up"))
        assertEquals(Command.VolumeDown, CommandParser.parse("volume down"))
    }

    @Test fun calendarAndNavigationPhrases() {
        assertEquals(Command.Agenda(0), CommandParser.parse("what's on my calendar today"))
        assertEquals(Command.Agenda(0), CommandParser.parse("what events do I have today"))
        assertEquals(Command.Agenda(1), CommandParser.parse("any meetings tomorrow"))
        assertEquals(Command.Agenda(0), CommandParser.parse("what do I have today"))
        assertEquals(Command.NextEvent, CommandParser.parse("when is my next meeting"))
        assertEquals(Command.Navigate("home"), CommandParser.parse("navigate home"))
        assertEquals(Command.Navigate("home"), CommandParser.parse("take me home"))
        assertEquals(Command.Navigate("office"), CommandParser.parse("navigate to my office"))
        assertEquals(Command.Navigate("phoenix mall"), CommandParser.parse("take me to Phoenix Mall"))
        assertEquals(Command.Navigate(null), CommandParser.parse("navigate"))
        assertEquals(Command.Call("amma"), CommandParser.parse("call amma"))
        assertEquals(Command.NextSong, CommandParser.parse("next song"))
    }

    @Test fun agendaReply() {
        val cal = java.util.Calendar.getInstance().apply { set(2026, 11, 16, 8, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }
        val t0 = cal.timeInMillis
        val h = 3600_000L
        val agenda = object : Agenda {
            override fun hasAccess() = true
            override fun events(from: Long, to: Long) = listOf(
                Event("Standup", t0 + 2 * h, t0 + 2 * h + 900_000, false),
                Event("Dentist", t0 + 6 * h + 1800_000, t0 + 7 * h, false),
            ).filter { it.start in from until to }
        }
        var opened: String? = null
        val places = object : Places { override fun navigate(place: String): Boolean { opened = place; return true } }
        val j = Assistant(phone, media, nav, now = { java.util.Date(t0) }, agenda = agenda, places = places)
        assertEquals("You have 2 events today. 10 A M: Standup. 2:30 P M: Dentist.", j.handle(listOf("what's on my calendar today"))!!.speech)
        assertEquals("Nothing on your calendar tomorrow.", j.handle(listOf("any meetings tomorrow"))!!.speech)
        assertEquals("Your next event is Standup at 10 A M, in 2 hours.", j.handle(listOf("next meeting"))!!.speech)
        assertEquals("Starting navigation to home.", j.handle(listOf("navigate home"))!!.speech)
        assertEquals("home", opened)
        assertEquals(Listen.PLACE, j.handle(listOf("navigate"))!!.listen)
    }
}
