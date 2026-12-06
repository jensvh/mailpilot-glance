package io.github.jensvh.mailpilot.glance.voice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.link.LensWire
import io.github.jensvh.mailpilot.glance.link.RelayClient
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString

/**
 * Live speech to text on your own server: 16 kHz PCM over the /v1/stream WebSocket, partial and final text back.
 * The key goes in the Authorization header and never anywhere else. Audio goes from the phone straight to that
 * server, never through the relay.
 */
class SttClient {
    sealed interface State {
        data object Off : State
        data object Connecting : State
        data object Streaming : State
        data class Failed(val why: String) : State

        val label: String
            get() = when (this) {
                Off -> "off"
                Connecting -> "connecting"
                Streaming -> "on"
                is Failed -> "failed: $why"
            }
    }

    var state by mutableStateOf<State>(State.Off)
        private set

    /** Words so far of what is being said (main thread). */
    var onPartial: ((String) -> Unit)? = null
    /** A finished utterance (main thread). */
    var onFinal: ((String) -> Unit)? = null
    /** The stream ended by itself (main thread). */
    var onClosed: ((String) -> Unit)? = null

    private val lock = Any()
    private var task: WebSocket? = null
    private var buffer = java.io.ByteArrayOutputStream()
    private var openedAt = 0L

    val isOn: Boolean get() = synchronized(lock) { task != null }

    fun start(base: String, key: String) {
        stop()
        var text = base.trim()
        if (text.startsWith("https://")) text = "wss://" + text.drop(8)
        else if (text.startsWith("http://")) text = "ws://" + text.drop(7)
        text = text.trimEnd('/')
        val request = runCatching {
            Request.Builder().url(text + "/v1/stream").header("Authorization", "Bearer $key").build()
        }.getOrElse {
            state = State.Failed("bad address")
            return
        }
        openedAt = System.currentTimeMillis()
        state = State.Connecting
        val opened = client.newWebSocket(request, Listener())
        synchronized(lock) { task = opened; buffer.reset() }
    }

    fun stop() {
        val old = synchronized(lock) {
            val was = task
            task = null
            buffer.reset()
            was
        }
        old?.close(1000, null)
        if (state != State.Off) state = State.Off
    }

    private val current: WebSocket? get() = synchronized(lock) { task }

    /** Audio thread: collects about 100 ms, then sends one binary frame. */
    fun feed(pcm: ByteArray) {
        val (target, chunk) = synchronized(lock) {
            val target = task ?: return
            buffer.write(pcm)
            if (buffer.size() >= 3200) {
                val chunk = buffer.toByteArray()
                buffer.reset()
                target to chunk
            } else {
                target to null
            }
        }
        if (chunk != null) target.send(chunk.toByteString())
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            Main.scope.launch {
                if (current !== webSocket) return@launch
                state = State.Streaming
                Log.say("speech to text: stream open in ${System.currentTimeMillis() - openedAt} ms")
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) = handle(text)

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {}

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            Main.scope.launch { closed(webSocket, reason.ifEmpty { "closed ($code)" }) }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val why = response?.let { "HTTP ${it.code}" } ?: (t.message ?: t.javaClass.simpleName)
            Main.scope.launch { closed(webSocket, why) }
        }
    }

    /** Main thread. The stream is over and nobody asked for that. */
    private fun closed(which: WebSocket, why: String) {
        if (current !== which) return
        synchronized(lock) { task = null; buffer.reset() }
        which.cancel()
        state = State.Failed(why)
        Log.say("speech to text: stream closed ($why)")
        onClosed?.invoke(why)
    }

    private fun handle(text: String) {
        val json = runCatching { LensWire.json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
        fun string(key: String) = (json[key] as? JsonPrimitive)?.content
        val type = string("type") ?: ""
        val words = (string("text") ?: "").trim()
        val problem = string("error") ?: string("message") ?: ""
        Main.scope.launch {
            when (type) {
                "partial" -> onPartial?.invoke(words)
                "final" -> {
                    onPartial?.invoke("")
                    if (words.isNotEmpty()) onFinal?.invoke(words)
                }
                "error" -> Log.say("speech to text: the server reports $problem")
            }
        }
    }

    companion object {
        private val client by lazy {
            RelayClient.client.newBuilder().pingInterval(0, TimeUnit.SECONDS).build()
        }

        /** GET /health with the key; reports how long it took. `done` runs on the main thread. */
        fun health(base: String, key: String, done: (String, Boolean) -> Unit) {
            val request = runCatching {
                Request.Builder().url(base.trim() + "/health").header("Authorization", "Bearer $key").build()
            }.getOrElse {
                done("bad address", false)
                return
            }
            val started = System.currentTimeMillis()
            client.newBuilder().callTimeout(10, TimeUnit.SECONDS).build().newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Main.scope.launch { done("unreachable: ${e.message ?: e.javaClass.simpleName}", false) }
                }

                override fun onResponse(call: Call, response: Response) {
                    val ms = System.currentTimeMillis() - started
                    val code = response.code
                    response.close()
                    val text = if (code == 401) "key refused (401)" else "answered $code in $ms ms"
                    Main.scope.launch { done(text, code == 200) }
                }
            })
        }
    }
}
