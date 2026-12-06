package io.github.jensvh.mailpilot.glance

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.jensvh.mailpilot.glance.attention.Answer
import io.github.jensvh.mailpilot.glance.attention.Cards
import io.github.jensvh.mailpilot.glance.board.BoardStore
import io.github.jensvh.mailpilot.glance.glasses.AttentionCardView
import io.github.jensvh.mailpilot.glance.glasses.Glasses
import io.github.jensvh.mailpilot.glance.glasses.LensTap
import io.github.jensvh.mailpilot.glance.glasses.LensView
import io.github.jensvh.mailpilot.glance.link.Attention
import io.github.jensvh.mailpilot.glance.link.AttentionCard
import io.github.jensvh.mailpilot.glance.link.AttentionDone
import io.github.jensvh.mailpilot.glance.link.KeystoreVault
import io.github.jensvh.mailpilot.glance.link.LensInvite
import io.github.jensvh.mailpilot.glance.link.LensUp
import io.github.jensvh.mailpilot.glance.link.Link
import io.github.jensvh.mailpilot.glance.support.AppSettings
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import io.github.jensvh.mailpilot.glance.support.rest
import io.github.jensvh.mailpilot.glance.voice.Audio
import io.github.jensvh.mailpilot.glance.voice.Ears
import io.github.jensvh.mailpilot.glance.voice.Speaker
import io.github.jensvh.mailpilot.glance.voice.SttClient
import kotlinx.coroutines.launch

/**
 * The app's one coordinator. On duty, it keeps the link with MailPilot and the glasses' headset link up with the
 * phone locked in a pocket (a foreground service with one quiet notification keeps the app running), the way
 * MailPilot Lens kept a walk going. When an agent starts waiting on you, the card comes with a short sound, is read
 * out, goes on the lens, and the microphone opens for a few seconds for your answer. Answered or put off, the lens
 * goes dark again.
 *
 * Off duty, the phone's own screen still shows the cards and takes answers. With the app in the background off duty,
 * MailPilot notifies the phone through the ntfy app instead, and a tap on that notification opens the cards here
 * (mailpilotglance://cards).
 *
 * Main thread only.
 */
class OnDuty(private val context: Context, val appVersion: String) {
    enum class Stage { Off, Starting, On, Ending }

    /** The links this app opens: a pairing code, and the cards (a tapped notification). */
    object Links {
        const val PAIR = "pair"
        const val CARDS = "cards"
    }

    var stage by mutableStateOf(Stage.Off)
        private set

    private fun moveTo(next: Stage) {
        val old = stage
        if (old == next) return
        stage = next
        // On duty, the phone watches: MailPilot needs to notify it of nothing.
        if ((old == Stage.On) != (next == Stage.On)) link.sendWatching()
        // The service keeps the app alive from the first step on duty to the last step off it.
        if (next == Stage.Off) DutyService.stop(context) else if (old == Stage.Off) DutyService.start(context)
    }

    /** The app is on the screen: what comes shows here, so MailPilot needs to notify of nothing. */
    var inFront by mutableStateOf(false)
        private set

    /** This phone shows what waits now: on duty, or the app on the screen. */
    val watching: Boolean get() = stage == Stage.On || inFront
    /** Why going on duty didn't work, or what to do first. */
    var banner by mutableStateOf<String?>(null)
        private set
    /** What the lens shows, in a few words, for the phone's status strip. */
    var lens by mutableStateOf("off")
        private set

    val settings = AppSettings(context.getSharedPreferences("settings", Context.MODE_PRIVATE))
    val link = Link(KeystoreVault(context), { deviceName() }, appVersion)
    val audio = Audio(context)
    val stt = SttClient()
    val speaker = Speaker(context)
    val ears = Ears(audio, stt, speaker, settings)
    val glasses = Glasses()
    val cards = Cards()
    /** The board of runs the phone's own screen draws, and what it asked of them. */
    val board = BoardStore()

    /** What the lens shows now, so the same view isn't sent twice. */
    private var shown: String? = null

    init {
        wire()
        Log.say("MailPilot Glance $appVersion on Android ${Build.VERSION.RELEASE} (${Build.MODEL})")
        link.start()
    }

    val isOn: Boolean get() = stage == Stage.On

    private fun deviceName(): String =
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: Build.MODEL

    private fun wire() {
        link.language = { settings.spokenLanguage }
        link.watching = { watching }
        link.onAttention = { attentionChanged(it) }
        link.onDone = { answered(it) }
        // The board is drawn while the app is on the screen: MailPilot is told so, and which one the app holds.
        link.boardState = { Link.BoardState(inFront, board.board?.version, board.choices?.version) }
        link.onBoard = { next ->
            board.take(next)
            Log.say("board: ${next.runs.size} runs, ${next.waiting.size} waiting, ${next.repos.size} to release")
        }
        link.onChoices = { board.take(it) }
        link.onRunDone = { done ->
            Log.say("asked: ${if (done.ok) "done" else "refused"}${if (done.text.isEmpty()) "" else ", ${done.text}"}")
            board.take(done)
        }
        board.send = { link.send(it) }
        ears.speechServer = { link.speech }
        ears.onHeard = { heard(it) }
        glasses.onSessionEnded = { sessionEnded() }

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                Log.say("app in front")
                // In front before the link wakes, so its hello already says the phone watches.
                setFront(true)
                link.wake()
                glasses.refreshDevice()
            }

            override fun onStop(owner: LifecycleOwner) {
                Log.say(if (isOn) "app in the background (on duty goes on)" else "app in the background (off duty: MailPilot notifies)")
                inFront = false
                // On duty the phone goes on watching, but its screen is off: MailPilot stops sending the board.
                if (isOn) link.sendWatching() else tellNotWatching()
            }
        })
    }

    /** A link the app was opened with: a tapped notification or a pairing code. False: not one of ours (the
     *  toolkit's, maybe). */
    fun open(url: String): Boolean {
        val scheme = url.substringBefore("://", "").lowercase()
        val host = url.substringAfter("://", "").substringBefore('?').substringBefore('/').lowercase()
        if (scheme == LensInvite.SCHEME || scheme == "mailpilotlens") {
            when (host) {
                Links.CARDS -> {
                    // The notification said something waits: get it now, the most urgent first.
                    Log.say("opened from a notification")
                    setFront(true)
                    cards.showFirst()
                    link.wake()
                    return true
                }
                Links.PAIR -> {
                    link.open(url)
                    return true
                }
            }
        }
        return link.open(url)
    }

    // Watching

    private fun setFront(front: Boolean) {
        if (inFront == front) return
        inFront = front
        link.sendWatching()
    }

    /** The app goes to the background off duty: MailPilot is told at once, so it notifies from now on. If the
     *  message doesn't make it, MailPilot stops counting this phone after 70 seconds of silence. */
    private fun tellNotWatching() {
        Main.scope.launch { link.sendWatchingNow() }
    }

    // On and off duty

    /** Goes on duty. The activity has asked for the microphone (and notifications) first. */
    fun start() {
        if (stage != Stage.Off) return
        if (!link.paired) {
            banner = "Pair this phone with MailPilot first: Settings, Pair."
            return
        }
        banner = null
        moveTo(Stage.Starting)
        shown = null
        glasses.keepSessionOpen = true
        glasses.run("going on duty", timeout = 90.0) { begin() }
    }

    private suspend fun begin() {
        // The headset link comes up before any glasses session: switching it with a session open ends that session.
        if (glasses.hasSession) {
            glasses.closeSession("the headset microphone comes on first", quiet = true)
            rest(2.0)
        }
        if (!audio.start()) {
            fail("The microphone couldn't be opened. Allow it in Android's settings: Apps, Glance, Permissions.")
            return
        }
        rest(1.5)  // let the Bluetooth route settle before a session opens
        if (stage != Stage.Starting) return
        ears.begin()
        moveTo(Stage.On)
        Log.say("on duty: microphone ${audio.input}, lens ${if (settings.useLens) "on" else "off"}")
        link.sayHello()
        // What already waits is announced once, as if it came now.
        val card = cards.card
        if (card != null) announce(card) else ears.earcon("done")
    }

    private fun fail(why: String) {
        banner = why
        Log.say("on duty: $why")
        ears.end()
        audio.stop()
        glasses.keepSessionOpen = false
        moveTo(Stage.Off)
    }

    fun stop() {
        if (stage != Stage.On && stage != Stage.Starting) return
        moveTo(Stage.Ending)
        glasses.run("going off duty", timeout = 60.0, preempt = true) { finish() }
    }

    private suspend fun finish() {
        ears.end()
        // The session first, the headset link last.
        glasses.closeEverything()
        rest(0.5)
        audio.stop()
        glasses.keepSessionOpen = false
        shown = null
        lens = "off"
        moveTo(Stage.Off)
        Log.say("on duty: ended")
    }

    /** The app is being closed (swiped away from the recent apps): let go of the glasses and the headset link at once. */
    fun shutdownNow() {
        Log.say("app closing: releasing the glasses")
        ears.end()
        glasses.shutdownNow()
        audio.stop()
        glasses.keepSessionOpen = false
        shown = null
        lens = "off"
        moveTo(Stage.Off)
    }

    // What MailPilot says

    private fun attentionChanged(attention: Attention) {
        val fresh = cards.take(attention)
        // An older MailPilot sends no board: the screen then draws these cards.
        board.take(attention)
        Log.say(
            "cards: ${attention.cards.size} to show, ${attention.waiting} waiting elsewhere" +
                (if (attention.atDesk) ", at the desk" else "") + (if (attention.inMeeting) ", in a meeting" else "")
        )
        if (!isOn) {
            // Off duty with the app on the screen: a buzz of the phone, since MailPilot sends no notification then.
            if (inFront && fresh.isNotEmpty()) buzz()
            return
        }
        val card = cards.card
        if (card != null && fresh.any { it.id == card.id }) announce(card) else render()
    }

    private fun buzz() {
        val manager = context.getSystemService(VibratorManager::class.java) ?: return
        runCatching { manager.defaultVibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)) }
    }

    /** A card came (or came back changed): a sound, its words, the lens, then a few seconds to answer. */
    private fun announce(card: AttentionCard) {
        Log.say("card: ${card.kind} ${card.id}")
        render()
        link.send(LensUp.Seen(card.id))
        if (settings.readCards) {
            ears.say(card.speak, earcon = if (card.isPermission) "ask" else "push", thenListen = true)
        } else {
            ears.earcon(if (card.isPermission) "ask" else "push")
            ears.listen("a card came", chime = false)
        }
    }

    private fun answered(done: AttentionDone) {
        Log.say("answer: ${if (done.ok) "done" else "refused"}, ${done.text}")
        cards.done(done.text, done.ok)
        board.say(done.text, done.ok)
        if (isOn) {
            ears.say(done.text, earcon = if (done.ok) "done" else "error", thenListen = false)
            render()
            // The note stays a moment, then the next card or a dark lens.
            Main.after(2.6) { render() }
        }
    }

    // What you said or pinched

    private fun heard(words: String) {
        val card = cards.card
        when (val answer = Answer.of(words, card, heardUp = cards.heard != null)) {
            is Answer.Option -> answer(answer.key)
            Answer.Later -> later()
            Answer.Read -> if (card != null) ears.say(card.speak, thenListen = true)
            Answer.Next -> {
                cards.showNext()
                cards.card?.let { announce(it) }
            }
            is Answer.Words -> {
                cards.hear(answer.text)
                render()
                ears.say("Heard: ${answer.text}. Send it?", thenListen = true)
            }
            Answer.Send -> sendHeard()
            Answer.Again -> {
                cards.dropHeard()
                render()
                ears.listen("say it again", chime = true)
            }
            Answer.Cancel -> {
                cards.dropHeard()
                render()
            }
            Answer.Unknown -> ears.earcon("error")
        }
    }

    /** A pinch on the lens or a tap on the phone. */
    fun tap(id: String) {
        if (id.startsWith(LensTap.OPTION_PREFIX)) {
            answer(id.removePrefix(LensTap.OPTION_PREFIX))
            return
        }
        when (id) {
            LensTap.SEND -> sendHeard()
            LensTap.AGAIN -> {
                cards.dropHeard()
                render()
                ears.listen("say it again", interrupt = true)
            }
            LensTap.CANCEL -> {
                cards.dropHeard()
                render()
            }
        }
    }

    /** The Talk button: listen now. */
    fun talk() = ears.listen("you asked to talk", interrupt = true)

    fun later() {
        val card = cards.card ?: return
        if (!link.send(LensUp.Later(card.id))) offline()
    }

    fun showNext() {
        cards.showNext()
        render()
    }

    private fun answer(option: String) {
        val card = cards.card ?: return
        // Never a yes from here to what only the desk may allow; MailPilot refuses it too.
        if (card.deskOnly && option == "allow") return
        if (!link.send(LensUp.Act(card.id, option, null, card.version))) offline()
    }

    private fun sendHeard() {
        val card = cards.card ?: return
        val words = cards.heard ?: return
        cards.dropHeard()
        if (!link.send(LensUp.Act(card.id, null, words, card.version))) offline()
        render()
    }

    // Answers from the phone's own screen

    /** A tap on one of a card's options on the board: any card that waits, not only the one on the lens. */
    fun answer(card: AttentionCard, option: String) {
        // Never a yes from here to what only the desk may allow; MailPilot refuses it too.
        if (card.deskOnly && option == "allow") return
        if (!link.send(LensUp.Act(card.id, option, null, card.version))) offline()
    }

    /** Your own typed words for a card that takes them. */
    fun answerWords(card: AttentionCard, words: String) {
        if (!card.takesWords) return
        if (!link.send(LensUp.Act(card.id, null, words, card.version))) offline()
    }

    fun later(card: AttentionCard) {
        if (!link.send(LensUp.Later(card.id))) offline()
    }

    /** Forgets the pairing, and with it everything MailPilot sent. */
    fun unpair() {
        if (stage != Stage.Off) stop()
        link.unpair()
        cards.clear()
        board.clear()
    }

    private fun offline() {
        Log.say("answer not sent: not connected")
        cards.done("Not connected to MailPilot", false)
        board.say("Not connected to MailPilot", false)
        if (isOn) ears.say("Not connected to MailPilot. Answer at the desk.", earcon = "error")
        render()
    }

    // The lens

    /** Puts what there is on the lens: a note, the card or your words, or nothing (the lens goes dark). */
    fun render() {
        if (!isOn || !settings.useLens) return
        // The toolkit may call a click on any thread: it hops to the main one.
        val onTap: (String) -> Unit = { id -> Main.scope.launch { tap(id) } }
        val note = cards.note
        val card = cards.card
        val words = cards.heard
        when {
            note != null -> show("note:${note.text}", AttentionCardView.note(note.text, note.ok), "note")
            card != null && words != null ->
                show("heard:${card.id}:$words", AttentionCardView.heard(words, card, onTap), "your words")
            card != null ->
                show("card:${card.version}:${cards.more}", AttentionCardView.card(card, cards.more, onTap), AttentionCardView.label(card))
            shown != null -> {
                shown = null
                lens = "dark"
                glasses.run("clearing the lens") { glasses.closeCard() }
            }
        }
    }

    private fun show(key: String, view: LensView, label: String) {
        if (key == shown) return
        shown = key
        lens = label
        glasses.run("showing $label") {
            val ok = glasses.show(view, reopen = false)
            if (!ok) {
                shown = null
                lens = "not shown"
            }
        }
    }

    /** The glasses ended the session (the back gesture, out of reach): the next card opens a new one. */
    private fun sessionEnded() {
        shown = null
        lens = "closed on the glasses"
    }

    /** Shows the card again on a new session: after the back gesture, from the phone. */
    fun reopenLens() {
        shown = null
        render()
    }
}
