package io.github.jensvh.mailpilot.glance.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.link.LensSay
import io.github.jensvh.mailpilot.glance.support.AppSettings
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the microphone's audio is used for right now. Read on the recording thread. */
class PcmGate {
    enum class Mode {
        /** Nothing goes to the speech server. */
        Closed,
        /** Silence goes instead of the microphone: it is speaking, and mustn't hear itself. */
        Silence,
        Open,
    }

    @Volatile var mode: Mode = Mode.Closed
}

/**
 * Speaking and listening for a card, taken from MailPilot Lens's voice loop (tried on the glasses) and cut down to
 * what a card needs:
 *
 * - It reads a card, then listens for a few seconds for an answer, then goes to sleep. A pinch, the Talk button or a
 *   new card wakes it.
 * - While it speaks the speech server gets silence, so it doesn't answer itself (unless "answer over it" is on in
 *   Settings).
 * - Asleep: the headset link stays up (dropping it upsets the glasses), but nothing is sent anywhere.
 *
 * Main thread only.
 */
class Ears(
    private val audio: Audio,
    private val stt: SttClient,
    private val speaker: Speaker,
    private val settings: AppSettings,
) {
    enum class Mode(val word: String) { Off("off"), Asleep("asleep"), Listening("listening"), Speaking("speaking") }

    var mode by mutableStateOf(Mode.Off)
        private set
    /** The words so far of what is being said. */
    var partial by mutableStateOf("")
        private set
    var lastHeard by mutableStateOf("")
        private set
    /** What is wrong with speech to text, when something is. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** A finished utterance. Never sent anywhere as it is: the app matches it to a card's answers. */
    var onHeard: ((String) -> Unit)? = null
    var onModeChanged: (() -> Unit)? = null
    /** Where speech to text is; null when MailPilot didn't give one. */
    var speechServer: () -> Pair<String, String>? = { null }

    private val gate = PcmGate()
    private var quietTimer: Job? = null
    private var tail: Job? = null
    private var watchdog: Job? = null
    private var retry: Job? = null
    private var retries = 0
    /** Listen once it has spoken. */
    private var listenAfter = false

    init {
        stt.onPartial = { heardPartial(it) }
        stt.onFinal = { heardFinal(it) }
        stt.onClosed = { streamClosed(it) }
        speaker.onFinished = { _, _ -> spoke() }
    }

    val isOn: Boolean get() = mode != Mode.Off

    /** What happens with each piece of microphone audio. It runs on the recording thread. */
    private fun feeder(): (ByteArray) -> Unit = { pcm ->
        when (gate.mode) {
            PcmGate.Mode.Open -> stt.feed(pcm)
            PcmGate.Mode.Silence -> stt.feed(ByteArray(pcm.size))
            PcmGate.Mode.Closed -> {}
        }
    }

    // On and off duty

    /** The headset link is up: start asleep. */
    fun begin() {
        if (mode != Mode.Off) return
        audio.onPCM = feeder()
        retries = 0
        problem = null
        switchTo(Mode.Asleep)
    }

    fun end() {
        quietTimer?.cancel()
        tail?.cancel()
        watchdog?.cancel()
        retry?.cancel()
        gate.mode = PcmGate.Mode.Closed
        audio.onPCM = null
        stt.stop()
        speaker.stop()
        partial = ""
        listenAfter = false
        switchTo(Mode.Off)
    }

    // Listening

    /** Opens the microphone for an answer. `interrupt`: you asked to talk, so what is being said stops. */
    fun listen(why: String, chime: Boolean = true, interrupt: Boolean = false) {
        if (mode == Mode.Off) return
        if (mode == Mode.Speaking) {
            if (!interrupt) {
                listenAfter = true
                return
            }
            tail?.cancel()
            watchdog?.cancel()
            speaker.stop()
        }
        if (mode == Mode.Asleep && chime) audio.earcon("wake")
        Log.say("voice: listening ($why)")
        openStream()
        gate.mode = PcmGate.Mode.Open
        switchTo(Mode.Listening)
        restartQuietTimer()
    }

    /** Closes the microphone until the next card or a pinch. */
    fun sleep(why: String, chime: Boolean = true) {
        if (mode != Mode.Listening && mode != Mode.Speaking) return
        quietTimer?.cancel()
        retry?.cancel()
        partial = ""
        listenAfter = false
        Log.say("voice: asleep ($why)")
        gate.mode = PcmGate.Mode.Closed
        stt.stop()
        if (chime && mode == Mode.Listening) audio.earcon("sleep")
        switchTo(Mode.Asleep)
    }

    /** Quiet for long enough: sleep. */
    private fun restartQuietTimer() {
        quietTimer?.cancel()
        if (mode != Mode.Listening) return
        val seconds = maxOf(4, settings.listenSeconds)
        quietTimer = Main.after(seconds.toDouble()) {
            if (partial.isNotEmpty()) restartQuietTimer() else sleep("quiet for $seconds s")
        }
    }

    // Speaking

    /** Says something, after a short sound when one is given. `thenListen`: the microphone opens when it is done. */
    fun say(text: String, earcon: String? = null, thenListen: Boolean = false) {
        if (mode == Mode.Off) return
        speaker.stop()
        earcon?.let { audio.earcon(it) }
        val words = text.trim()
        if (words.isEmpty()) {
            if (thenListen) listen("nothing to say", chime = false)
            return
        }
        listenAfter = thenListen
        tail?.cancel()
        quietTimer?.cancel()
        speaker.rate = settings.speechRate
        speaker.language = settings.spokenLanguage
        // The stream stays open while it speaks: it hears silence, unless you may answer over it.
        if (stt.isOn) gate.mode = if (settings.bargeIn) PcmGate.Mode.Open else PcmGate.Mode.Silence
        switchTo(Mode.Speaking)
        speaker.speak("say-${UUID.randomUUID().toString().take(6)}", listOf(LensSay(words)), lead = if (earcon == null) 0.0 else 0.3)
        watchSpeech()
    }

    /** Just a sound. */
    fun earcon(name: String) = audio.earcon(name)

    fun stopSpeaking() = speaker.stop()

    /** While it speaks, the microphone hears silence. So "speaking" must end when the voice does, even if the voice
     *  never says it finished: every half second it checks, and after a second and a half of a quiet voice it goes on
     *  as if the speech ended. */
    private fun watchSpeech() {
        watchdog?.cancel()
        watchdog = Main.scope.launch {
            var quiet = 0
            while (isActive) {
                delay(500)
                if (mode != Mode.Speaking) return@launch
                quiet = if (speaker.busy) 0 else quiet + 1
                if (quiet < 3) continue
                speaker.settle()
                if (mode == Mode.Speaking && !speaker.speaking) {
                    Log.say("voice: the speech ended without a word from the voice; going on")
                    tail?.cancel()
                    afterSpeech()
                }
                return@launch
            }
        }
    }

    private fun spoke() {
        if (mode != Mode.Speaking || speaker.speaking) return
        // A short tail, so the last word's echo isn't taken for an answer.
        tail?.cancel()
        tail = Main.after(0.35) {
            if (mode == Mode.Speaking && !speaker.speaking) afterSpeech()
        }
    }

    private fun afterSpeech() {
        watchdog?.cancel()
        if (mode != Mode.Speaking) return
        if (listenAfter) {
            listenAfter = false
            switchTo(Mode.Asleep)
            listen("it spoke", chime = false)
        } else {
            gate.mode = PcmGate.Mode.Closed
            stt.stop()
            switchTo(Mode.Asleep)
        }
    }

    // Speech in

    private fun openStream() {
        if (stt.isOn) return
        val server = speechServer()
        if (server == null) {
            problem = "No speech server. Set one in MailPilot (Settings, Speech), then reconnect."
            return
        }
        stt.start(server.first, server.second)
    }

    private fun heardPartial(words: String) {
        if (mode != Mode.Listening && mode != Mode.Speaking) return
        partial = words
        if (words.isEmpty()) return
        if (problem != null) problem = null
        retries = 0
        // Talking over it stops it (only with "answer over it" on: otherwise it hears silence while it speaks).
        if (mode == Mode.Speaking && settings.bargeIn && words.split(' ').count { it.isNotEmpty() } >= 2) speaker.stop()
        restartQuietTimer()
    }

    private fun heardFinal(words: String) {
        partial = ""
        if (!(mode == Mode.Listening || (mode == Mode.Speaking && settings.bargeIn))) return
        val said = words.trim()
        if (said.isEmpty()) return
        lastHeard = said
        Log.say("heard: “${said.take(80)}”")
        onHeard?.invoke(said)
        restartQuietTimer()
    }

    /** The stream to the speech server dropped: three quick tries, then a slow one. */
    private fun streamClosed(why: String) {
        if (mode != Mode.Listening && mode != Mode.Speaking) return
        retries += 1
        problem = "The speech server dropped ($why). Trying again."
        val wait = if (retries <= 3) retries.toDouble() else 10.0
        retry?.cancel()
        retry = Main.after(wait) {
            if (mode == Mode.Listening || mode == Mode.Speaking) openStream()
        }
    }

    private fun switchTo(next: Mode) {
        if (mode == next) return
        mode = next
        onModeChanged?.invoke()
    }
}
