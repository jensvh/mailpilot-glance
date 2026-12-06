package io.github.jensvh.mailpilot.glance.link

import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * A connection to the relay between this phone and MailPilot: Azure Web PubSub, subprotocol
 * json.webpubsub.azure.v1, the same few frames MailPilot's own `LensRelay` uses.
 *
 * It reads its groups, writes to a group, and reconnects by itself with a growing pause. Delivery is best effort on
 * purpose: MailPilot sends the whole state after every change, and a phone that reconnects says hello and gets the
 * current one. Everything that passes here is sealed already. Main thread only; OkHttp's callbacks hop to it.
 */
class RelayClient(
    private val name: String,
    private val groups: List<String>,
    /** Asked again on every (re)connect: MailPilot renews it. */
    private val address: () -> String?,
) {
    var connected = false
        private set
    /** Why it isn't connected, in a sentence; null while it is, or before it tried. */
    var problem: String? = null
        private set

    var onStatus: (() -> Unit)? = null
    /** A message arrived: the group it was sent to, and the sealed object. */
    var onMessage: ((String, JsonObject) -> Unit)? = null

    private var socket: WebSocket? = null
    private var generation = 0
    private var running = false
    private var attempt = 0
    private var ackId = 0
    private val waitingAcks = HashSet<Int>()
    /** Sends that wait to hear whether the relay took them. */
    private val sendAcks = HashMap<Int, (Boolean) -> Unit>()
    private var retry: Job? = null
    private var setupLimit: Job? = null

    fun start() {
        if (running) return
        running = true
        attempt = 0
        connect()
    }

    fun stop() {
        running = false
        generation += 1
        retry?.cancel()
        setupLimit?.cancel()
        socket?.close(1001, null)
        socket = null
        setStatus(false, null)
    }

    /** Drops the connection and connects again right away. */
    fun reconnect(why: String) {
        if (!running) return
        attempt = 0
        dropped(generation, why, soon = true)
    }

    /** Sends a sealed message to a group. False when not connected: the message is gone. */
    fun send(group: String, data: JsonObject): Boolean {
        if (!connected) return false
        return write(frame("sendToGroup", "group" to JsonPrimitive(group), "dataType" to JsonPrimitive("json"), "noEcho" to JsonPrimitive(true), "data" to data))
    }

    /** Sends and waits for the relay to say it took the message: true when it did, false when it refused (no right
     *  to that group, or an address that ran out), null when it didn't answer within 10 seconds. */
    suspend fun sendAcked(group: String, data: JsonObject): Boolean? {
        if (!connected) return false
        ackId += 1
        val id = ackId
        val answer = CompletableDeferred<Boolean>()
        sendAcks[id] = { ok -> answer.complete(ok) }
        val written = write(
            frame(
                "sendToGroup", "group" to JsonPrimitive(group), "dataType" to JsonPrimitive("json"),
                "noEcho" to JsonPrimitive(true), "ackId" to JsonPrimitive(id), "data" to data,
            )
        )
        if (!written) {
            sendAcks.remove(id)
            return false
        }
        val result = withTimeoutOrNull(10_000) { answer.await() }
        sendAcks.remove(id)
        return result
    }

    // Connecting

    private fun connect() {
        if (!running) return
        generation += 1
        val gen = generation
        val url = address()
        if (url == null) {
            running = false
            setStatus(false, "No relay address. Pair this phone again.")
            return
        }
        val request = runCatching {
            Request.Builder().url(url).header("Sec-WebSocket-Protocol", SUBPROTOCOL).build()
        }.getOrElse {
            running = false
            setStatus(false, "No relay address. Pair this phone again.")
            return
        }
        socket = client.newWebSocket(request, Listener(gen))

        // Connected once every group is joined: a message for a group it isn't in yet would be lost.
        waitingAcks.clear()
        for (group in groups) {
            ackId += 1
            waitingAcks += ackId
            write(frame("joinGroup", "group" to JsonPrimitive(group), "ackId" to JsonPrimitive(ackId)))
        }
        setupLimit?.cancel()
        setupLimit = Main.after(15.0) {
            if (gen == generation && !connected) dropped(gen, "The relay didn't answer in time.")
        }
    }

    private fun frame(type: String, vararg fields: Pair<String, JsonElement>): JsonObject =
        JsonObject(linkedMapOf<String, JsonElement>("type" to JsonPrimitive(type)).apply { putAll(fields) })

    /** OkHttp queues what is written before the socket opens and sends it once it does. */
    private fun write(frame: JsonObject): Boolean = socket?.send(frame.toString()) ?: false

    private inner class Listener(private val gen: Int) : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
            Main.scope.launch { if (gen == generation) take(text) }
        }

        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) = onMessage(webSocket, bytes.utf8())

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            Main.scope.launch { dropped(gen, "The relay ended the connection.") }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val why = explain(t, response)
            Main.scope.launch { dropped(gen, why) }
        }
    }

    private fun take(text: String) {
        val frame = runCatching { LensWire.json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        fun string(obj: JsonObject?, key: String) = (obj?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
        when (string(frame, "type")) {
            "message" -> {
                if (string(frame, "from") != "group") return
                val group = string(frame, "group") ?: return
                when (val data = frame["data"]) {
                    is JsonObject -> onMessage?.invoke(group, data)
                    is JsonPrimitive -> if (data.isString) {
                        runCatching { LensWire.json.parseToJsonElement(data.content).jsonObject }.getOrNull()
                            ?.let { onMessage?.invoke(group, it) }
                    }
                    else -> {}
                }
            }
            "ack" -> {
                val id = (frame["ackId"] as? JsonPrimitive)?.intOrNull ?: return
                val error = frame["error"] as? JsonObject
                // "Duplicate" means the relay had it already: as good as done.
                val ok = (frame["success"] as? JsonPrimitive)?.booleanOrNull == true || string(error, "name") == "Duplicate"
                sendAcks.remove(id)?.let { answer ->
                    if (!ok) Log.say("relay ($name): a message was refused: ${string(error, "message") ?: "no reason given"}")
                    answer(ok)
                    return
                }
                if (id !in waitingAcks) return
                if (!ok) {
                    dropped(generation, "The relay refused this phone. Pair it again in MailPilot.")
                    return
                }
                waitingAcks.remove(id)
                if (waitingAcks.isEmpty() && !connected) {
                    attempt = 0
                    setupLimit?.cancel()
                    setStatus(true, null)
                }
            }
            "system" -> if (string(frame, "event") == "disconnected") {
                Log.say("relay ($name): the relay ended the connection: ${string(frame, "message") ?: "no reason given"}")
            }
        }
    }

    private fun dropped(gen: Int, why: String, soon: Boolean = false) {
        if (gen != generation) return
        generation += 1
        setupLimit?.cancel()
        socket?.cancel()
        socket = null
        val waiting = sendAcks.values.toList()
        sendAcks.clear()
        for (answer in waiting) answer(false)
        setStatus(false, why)
        if (!running) return
        // Half a second, doubling to ten, with some spread so two ends don't knock in step.
        val wait = min(10.0, 0.5 * 2.0.pow(min(attempt, 5)))
        attempt += 1
        val delay = if (soon) 0.2 else wait / 2 + Random.nextDouble(0.0, wait / 2)
        retry?.cancel()
        retry = Main.after(delay) { connect() }
    }

    private fun setStatus(nowConnected: Boolean, why: String?) {
        if (connected == nowConnected && problem == why) return
        connected = nowConnected
        problem = why
        Log.say("relay ($name): ${if (nowConnected) "connected" else why ?: "stopped"}")
        onStatus?.invoke()
    }

    companion object {
        private const val SUBPROTOCOL = "json.webpubsub.azure.v1"

        /** One client for every connection. A ping every 20 seconds keeps the connection from going idle, and
         *  notices a dead one (no pong: the socket fails). */
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .pingInterval(20, TimeUnit.SECONDS)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.SECONDS)
                .build()
        }

        /** Why the relay can't be reached, as a sentence. */
        fun explain(error: Throwable, response: Response?): String {
            val code = response?.code
            if (code == 401 || code == 403) return "The relay refused this phone's address. Pair it again in MailPilot."
            if (code != null && code != 101) return "The relay refused the connection. If this stays, pair the phone again in MailPilot."
            return when (error) {
                is UnknownHostException -> "The relay can't be reached."
                is ConnectException, is NoRouteToHostException -> "The relay can't be reached."
                is SocketTimeoutException -> "The relay didn't answer in time."
                is SSLException -> "The relay refused the connection. If this stays, pair the phone again in MailPilot."
                else -> "The connection dropped (${error.message ?: error.javaClass.simpleName})."
            }
        }
    }
}
