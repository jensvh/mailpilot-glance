package io.github.jensvh.mailpilot.glance.link

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import io.github.jensvh.mailpilot.glance.support.waitUntil
import java.net.URI
import java.time.Instant
import java.util.Base64
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * This phone's side of the link with MailPilot, the same thing MailPilot's own `LensDeviceClient` does: connect to
 * the relay with the phone's address, read its "down" group, send to its "up" group, everything sealed with the
 * phone's key, and say hello after every connect. The hello says this app draws the agents' cards and the board and
 * takes no walk. Main thread only.
 *
 * @param deviceName what this phone calls itself, sent when it pairs ("Pixel 9").
 * @param appVersion "0.4.0 (4)".
 */
class Link(
    private val vault: Vault,
    private val deviceName: () -> String,
    val appVersion: String,
) {
    sealed interface Status {
        /** No pairing code was scanned yet. */
        data object Unpaired : Status
        data object Connecting : Status
        data object Online : Status
        /** The relay is reached, but MailPilot doesn't answer. */
        data object Silent : Status
        data class Offline(val why: String) : Status

        val label: String
            get() = when (this) {
                Unpaired -> "not paired"
                Connecting -> "connecting"
                Online -> "connected"
                Silent -> "no answer"
                is Offline -> "offline"
            }

        val detail: String?
            get() = when (this) {
                Unpaired -> "Open the Glasses page in MailPilot, choose Pair a phone and scan the code with the phone's camera."
                Silent -> "The relay is reached, but MailPilot doesn't answer. Is it running? Was this phone removed there?"
                is Offline -> why
                else -> null
            }
    }

    var status by mutableStateOf<Status>(Status.Unpaired)
        private set
    /** What the agents wait on, as MailPilot last sent it. */
    var attention by mutableStateOf<Attention?>(null)
        private set
    /** The PC this phone is paired with, as it calls itself. */
    var host by mutableStateOf<String?>(null)
        private set
    var pairingNote by mutableStateOf<String?>(null)
        private set
    var pairingBusy by mutableStateOf(false)
        private set
    var roundTripMs by mutableStateOf<Int?>(null)
        private set
    var lastHeardFrom by mutableStateOf<Instant?>(null)
        private set
    var warning by mutableStateOf<String?>(null)
        private set
    /** Where MailPilot's notifications come from, to subscribe to in the ntfy app; null while they are off there. */
    var notify by mutableStateOf<NotifyAddress?>(null)
        private set
    /** The device id, kept as state so the screens follow a new pairing. */
    var deviceId by mutableStateOf<String?>(null)
        private set

    data class NotifyAddress(val server: String, val topic: String) {
        /** The server as the ntfy app asks for it: nothing when it is ntfy.sh, its default. */
        val ownServer: String? get() = if (runCatching { URI(server).host }.getOrNull() == "ntfy.sh") null else server
    }

    var onAttention: ((Attention) -> Unit)? = null
    var onDone: ((AttentionDone) -> Unit)? = null
    /** The board of runs, what a prompt can choose from, and what came of something asked of a run. */
    var onBoard: ((RunBoard) -> Unit)? = null
    var onChoices: ((BoardChoices) -> Unit)? = null
    var onRunDone: ((RunDone) -> Unit)? = null
    var onStatusChanged: (() -> Unit)? = null
    /** Whether the board is on the screen now, and which board and choices the app holds: said with every "watch",
     *  so MailPilot sends the board only while it is drawn and only when it differs. */
    var boardState: () -> BoardState = { BoardState(false, null, null) }
    /** The language to tell MailPilot ("en", "nl"); null leaves it to MailPilot. */
    var language: () -> String? = { null }
    /** Whether this phone shows what waits now (on duty, or the app in front). Told to MailPilot after every hello and
     *  whenever it changes: while it does, MailPilot sends no notification. */
    var watching: () -> Boolean = { false }

    data class BoardState(val shown: Boolean, val board: String?, val choices: String?)

    private var envelope: LensEnvelope? = null
    private var relay: RelayClient? = null
    private val incoming = LensClock()
    private val outgoing = LensClock()
    private var pinger: Job? = null
    private var silentTimer: Job? = null
    private var pairingTask: Job? = null
    private var pingNumber = 0
    private val pingSentAt = HashMap<Int, Long>()
    private var unanswered = 0

    init {
        host = vault.read("host")
        val server = vault.read("notifyServer")
        val topic = vault.read("notifyTopic")
        if (server != null && !topic.isNullOrEmpty()) notify = NotifyAddress(server, topic)
        val id = vault.read("device")
        val key = vault.read("key")?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
        val made = if (id != null && key != null) LensEnvelope.of(id, key) else null
        if (made != null) {
            deviceId = id
            envelope = made
            status = Status.Connecting
        }
    }

    val paired: Boolean get() = deviceId != null
    val online: Boolean get() = status == Status.Online

    /** The speech-to-text server MailPilot told this phone to use. */
    val speech: Pair<String, String>?
        get() {
            val url = vault.read("speechUrl")?.takeIf { it.isNotEmpty() } ?: return null
            val key = vault.read("speechKey")?.takeIf { it.isNotEmpty() } ?: return null
            return url to key
        }

    // Connecting

    fun start() {
        if (paired && relay == null) connect()
    }

    /** The app came to the front, or a notification was tapped: get what waits now. Not connected, it doesn't wait
     *  out a retry pause; connected but silent for a while (the phone slept, the socket may be dead), it connects
     *  again; otherwise a hello brings the cards as they are. */
    fun wake() {
        val relay = relay ?: return
        if (!paired) return
        val last = lastHeardFrom
        if (!relay.connected) {
            relay.reconnect("The app is in front again; connecting.")
        } else if (last != null && Instant.now().toEpochMilli() - last.toEpochMilli() > STALE_MS) {
            changeStatus(Status.Connecting)
            relay.reconnect("Nothing heard from MailPilot for a while; connecting again.")
        } else {
            sayHello()
        }
    }

    private fun connect() {
        relay?.stop()
        val device = deviceId ?: return
        val client = RelayClient("phone", listOf(LensGroups.down(device))) { vault.read("relay") }
        client.onStatus = { if (client === relay) relayChanged(client) }
        client.onMessage = { group, sealed -> received(group, sealed) }
        relay = client
        changeStatus(Status.Connecting)
        client.start()
    }

    private fun relayChanged(client: RelayClient) {
        if (client.connected) {
            unanswered = 0
            pingSentAt.clear()
            changeStatus(Status.Connecting)
            sayHello()
            // MailPilot answers a hello with its settings and the cards. When nothing comes it isn't running, or
            // this phone was removed there.
            silentTimer?.cancel()
            silentTimer = Main.after(8.0) { if (status == Status.Connecting) changeStatus(Status.Silent) }
            startPinging()
        } else {
            pinger?.cancel()
            silentTimer?.cancel()
            changeStatus(Status.Offline(client.problem ?: "Not connected."))
        }
    }

    private fun changeStatus(next: Status) {
        if (status == next) return
        status = next
        Log.say("link: ${next.label}")
        onStatusChanged?.invoke()
    }

    // Sending

    /** Tells MailPilot this phone is here, and whether it watches; it answers with the cards. */
    fun sayHello() {
        val device = deviceId ?: return
        send(LensUp.Hello(device = device, app = appVersion, language = language()))
        send(watch())
    }

    /** What this phone shows now: what waits (on duty, or the app in front), and the board when the app is on the
     *  screen, with the versions it holds. */
    private fun watch(): LensUp {
        val state = boardState()
        return LensUp.Watching(
            watching(), board = state.shown,
            boardV = if (state.shown) state.board else null,
            choicesV = if (state.shown) state.choices else null,
        )
    }

    /** Tells MailPilot whether this phone shows what waits now. */
    fun sendWatching() {
        val on = watching()
        if (send(watch())) Log.say("link: watching ${if (on) "on" else "off"}${if (boardState().shown) ", board on screen" else ""}")
    }

    /** The same, waiting until the relay took it: for the moment before the app goes to the back. */
    suspend fun sendWatchingNow(): Boolean {
        val on = watching()
        val device = deviceId ?: return false
        val envelope = envelope ?: return false
        val relay = relay?.takeIf { it.connected } ?: return false
        val sealed = envelope.seal(LensDirection.Up, watch().json(), outgoing.next()) ?: return false
        val taken = relay.sendAcked(LensGroups.up(device), sealed) == true
        Log.say("link: watching ${if (on) "on" else "off"}${if (taken) "" else " (not confirmed)"}")
        return taken
    }

    /** Sends a message to MailPilot, sealed. False when not connected: the message is gone. */
    fun send(message: LensUp): Boolean {
        val device = deviceId ?: return false
        val envelope = envelope ?: return false
        val relay = relay?.takeIf { it.connected } ?: return false
        val sealed = envelope.seal(LensDirection.Up, message.json(), outgoing.next()) ?: return false
        return relay.send(LensGroups.up(device), sealed)
    }

    // Receiving

    private fun received(group: String, sealed: JsonObject) {
        // Not for this phone, not sealed with its key, or played again: ignored.
        val device = deviceId ?: return
        if (group != LensGroups.down(device)) return
        val opened = envelope?.open(LensDirection.Down, sealed) ?: return
        if (!incoming.accept(opened.at)) {
            val apart = abs(System.currentTimeMillis() - opened.at)
            if (apart > LensClock.WINDOW_MS) {
                warning = "This phone's clock and the PC's differ by ${apart / 60_000} minutes. Set both to automatic time."
                Log.say("link: a message was refused, the clocks are ${apart / 1000} s apart")
            }
            return
        }
        val message = LensDown.read(opened.message)
        if (message == null) {
            Log.say("link: a message this app doesn't read")
            return
        }
        lastHeardFrom = Instant.now()
        unanswered = 0
        warning = null
        silentTimer?.cancel()
        changeStatus(Status.Online)

        when (message) {
            is LensDown.AttentionNow -> {
                attention = message.attention
                onAttention?.invoke(message.attention)
            }
            is LensDown.Done -> onDone?.invoke(message.done)
            is LensDown.Board -> onBoard?.invoke(message.board)
            is LensDown.Choices -> onChoices?.invoke(message.choices)
            is LensDown.RunAnswer -> onRunDone?.invoke(message.done)
            is LensDown.Pong -> {
                pingSentAt[message.n]?.let { roundTripMs = (System.currentTimeMillis() - it).toInt() }
                pingSentAt.clear()
            }
            is LensDown.Config -> {
                val config = message.config
                // A fresh address for the next connect, and the speech server.
                config.relay?.takeIf { it.isNotEmpty() }?.let { vault.write("relay", it) }
                config.speechUrl?.let { vault.write("speechUrl", it) }
                config.speechKey?.let { vault.write("speechKey", it) }
                // The notifications' address comes with every config; none means they are off in MailPilot.
                val address = config.notifyTopic?.takeIf { it.isNotEmpty() }
                    ?.let { NotifyAddress(config.notifyServer ?: "https://ntfy.sh", it) }
                if (address != notify) {
                    if (address != null) {
                        vault.write("notifyServer", address.server)
                        vault.write("notifyTopic", address.topic)
                    } else {
                        vault.delete("notifyServer")
                        vault.delete("notifyTopic")
                    }
                    notify = address
                    Log.say("link: notifications ${if (address == null) "off in MailPilot" else "set up"}")
                }
            }
            is LensDown.Paired -> {}
        }
    }

    // Is MailPilot still there

    private fun startPinging() {
        pinger?.cancel()
        pinger = Main.scope.launch {
            while (isActive) {
                delay(25_000)
                ping()
            }
        }
    }

    private fun ping() {
        val relay = relay?.takeIf { it.connected } ?: return
        if (unanswered >= 2) {
            // Two in a row without an answer: MailPilot is gone, or the connection died without saying so. One new
            // connection finds out.
            unanswered = 0
            changeStatus(Status.Silent)
            relay.reconnect("MailPilot stopped answering; connecting again.")
            return
        }
        pingNumber += 1
        pingSentAt[pingNumber] = System.currentTimeMillis()
        unanswered += 1
        send(LensUp.Ping(pingNumber))
    }

    // Pairing

    /** A link the app was opened with. True when it was a pairing code. */
    fun open(url: String): Boolean {
        val scheme = url.substringBefore("://", "").lowercase()
        val host = url.substringAfter("://", "").substringBefore('?').substringBefore('/').lowercase()
        if ((scheme != LensInvite.SCHEME && scheme != "mailpilotlens") || host != "pair") return false
        pair(url)
        return true
    }

    /** Pairs with the code MailPilot shows (scanned, or pasted as text). */
    fun pair(link: String) {
        val invite = LensInvite.parse(link)
        if (invite == null) {
            pairingNote = "That isn't a MailPilot pairing code."
            return
        }
        if (pairingBusy) return
        pairingTask?.cancel()
        pairingTask = Main.scope.launch { runPairing(invite) }
    }

    /** Asks over the pairing's own two groups, sealed with the code's secret (which proves this phone saw the code),
     *  and waits for its id, key and address. */
    private suspend fun runPairing(invite: LensInvite) {
        val seal = LensEnvelope.of("pair-" + invite.pairing, invite.secret)
        if (seal == null) {
            pairingNote = "That pairing code can't be read."
            return
        }
        pairingBusy = true
        pairingNote = "Pairing…"
        Log.say("pairing: started")

        val answers = LensClock()
        var answer: LensPaired? = null
        val client = RelayClient("pairing", listOf(LensGroups.pairDown(invite.pairing))) { invite.relay }
        client.onMessage = { group, sealed ->
            if (group == LensGroups.pairDown(invite.pairing)) {
                val opened = seal.open(LensDirection.Down, sealed)
                if (opened != null && answers.accept(opened.at)) {
                    (LensDown.read(opened.message) as? LensDown.Paired)?.let { answer = it.paired }
                }
            }
        }
        client.start()
        try {
            if (!waitUntil(15.0) { client.connected }) {
                pairingNote = (client.problem ?: "The relay can't be reached.") + " The code may have run out: show a new one in MailPilot."
                Log.say("pairing: the relay wasn't reached")
                return
            }
            val ask = LensUp.Pair(name = deviceName(), app = appVersion)
            val sealed = seal.seal(LensDirection.Up, ask.json(), LensClock().next())
            if (sealed == null) {
                pairingNote = "The request couldn't be sealed. Try again."
                return
            }
            when (client.sendAcked(LensGroups.pairUp(invite.pairing), sealed)) {
                true -> Log.say("pairing: the relay took the request")
                false -> {
                    pairingNote = "The relay refused the request: this code's address has run out. Make a new code in MailPilot."
                    Log.say("pairing: the relay refused the request")
                    return
                }
                null -> Log.say("pairing: the relay didn't confirm the request; waiting anyway")
            }
            val ok = waitUntil(15.0) { answer != null }
            val paired = answer
            val key = paired?.key?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            val made = if (ok && paired != null && key != null) LensEnvelope.of(paired.device, key) else null
            if (paired == null || made == null) {
                pairingNote = "MailPilot got the request but didn't pair. Its Glasses page says why (most often: the code ran out). Make a new code and scan it."
                Log.say("pairing: no answer from MailPilot")
                return
            }

            relay?.stop()
            relay = null
            vault.write("device", paired.device)
            vault.write("key", paired.key)
            vault.write("relay", paired.relay)
            vault.write("host", paired.host ?: "")
            paired.speechUrl?.let { vault.write("speechUrl", it) }
            paired.speechKey?.let { vault.write("speechKey", it) }
            deviceId = paired.device
            envelope = made
            host = paired.host
            attention = null
            pairingNote = null
            Log.say("pairing: done")
            connect()
        } finally {
            client.stop()
            pairingBusy = false
        }
    }

    /** Forgets the pairing. MailPilot keeps the phone in its list until it is removed there. */
    fun unpair() {
        pairingTask?.cancel()
        pinger?.cancel()
        silentTimer?.cancel()
        relay?.stop()
        relay = null
        for (name in KEYS) vault.delete(name)
        deviceId = null
        envelope = null
        host = null
        attention = null
        roundTripMs = null
        notify = null
        changeStatus(Status.Unpaired)
    }

    companion object {
        private val KEYS = listOf("device", "key", "relay", "host", "speechUrl", "speechKey", "notifyServer", "notifyTopic")

        /** Not heard from MailPilot for this long (it answers a ping every 25 seconds), an open-looking connection is
         *  taken for dead when the app comes to the front. */
        private const val STALE_MS = 30_000L
    }
}
