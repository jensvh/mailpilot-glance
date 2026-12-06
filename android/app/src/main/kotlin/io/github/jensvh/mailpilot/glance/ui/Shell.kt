package io.github.jensvh.mailpilot.glance.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.link.AttentionCard

/**
 * Everything the screens show about the phone itself and everything they can ask for, as plain values and plain
 * functions. The screens know only this and the board: not the link, the glasses or the microphone. The app fills it
 * from the real things (`Live`); the demo fills it with made-up ones, which is how the screens are drawn on a build
 * machine without a phone.
 */
class Shell {
    enum class LinkState { Unpaired, Connecting, Online, Silent, Offline }

    enum class Duty { Off, Starting, On, Ending }

    enum class GlassesState { None, Connected, Worn }

    // MailPilot

    var link by mutableStateOf(LinkState.Unpaired)
    /** Why it isn't connected, in a sentence. */
    var linkDetail by mutableStateOf<String?>(null)
    /** The PC this phone is paired with. */
    var host by mutableStateOf<String?>(null)
    /** The first characters of this phone's id, as MailPilot lists it. */
    var deviceShort by mutableStateOf<String?>(null)
    var pingMs by mutableStateOf<Int?>(null)
    var pairingNote by mutableStateOf<String?>(null)
    var pairingBusy by mutableStateOf(false)

    // On duty

    var duty by mutableStateOf(Duty.Off)
    var glasses by mutableStateOf(GlassesState.None)
    /** What the lens shows, in a word or two. */
    var lens by mutableStateOf("off")
    /** What the microphone does: "listening", "speaking", "asleep". */
    var voice by mutableStateOf("off")
    /** The words being heard, as they come. */
    var partial by mutableStateOf("")
    /** Your own words for the card on the lens, waiting for Send. */
    var heard by mutableStateOf<String?>(null)
    /** Something to do or to know: the microphone was refused, the clocks differ. */
    var banner by mutableStateOf<String?>(null)

    // Settings

    /** The ntfy topic MailPilot's notifications come on; null while they are off there. */
    var notifyTopic by mutableStateOf<String?>(null)
    /** The ntfy server when it isn't ntfy.sh. */
    var notifyServer by mutableStateOf<String?>(null)
    var glassesRegistered by mutableStateOf(false)
    var glassesRegistration by mutableStateOf("unknown")
    var glassesInfo by mutableStateOf("")
    var glassesStatus by mutableStateOf("")
    /** The speech server's host, when MailPilot sent one. */
    var speechHost by mutableStateOf<String?>(null)
    var speechCheck by mutableStateOf("")
    var version by mutableStateOf("")

    // What the screens ask for

    var toggleDuty: () -> Unit = {}
    var pair: (String) -> Unit = {}
    var unpair: () -> Unit = {}
    /** An answer to a card: one of its options. */
    var answer: (AttentionCard, String) -> Unit = { _, _ -> }
    /** An answer to a card in your own words. */
    var answerWords: (AttentionCard, String) -> Unit = { _, _ -> }
    var later: (AttentionCard) -> Unit = {}
    /** The words on the lens: send them, say them again, or drop them. */
    var sendHeard: () -> Unit = {}
    var againHeard: () -> Unit = {}
    var cancelHeard: () -> Unit = {}
    var talk: () -> Unit = {}
    var showOnLens: () -> Unit = {}
    var registerGlasses: () -> Unit = {}
    var unregisterGlasses: () -> Unit = {}
    var testSpeech: () -> Unit = {}

    val paired: Boolean get() = link != LinkState.Unpaired
    val online: Boolean get() = link == LinkState.Online
    val onDuty: Boolean get() = duty == Duty.On
}
