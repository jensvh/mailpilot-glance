package io.github.jensvh.mailpilot.glance.link

import io.github.jensvh.mailpilot.glance.support.Log
import java.util.Base64
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The link against a real MailPilot, by hand only: pairs with a fresh code from a MailPilot sandbox, says hello, and
 * waits for MailPilot's answer and its board. Skipped unless GLANCE_PAIR holds a pairing link. With the relay on the
 * build machine itself, GLANCE_RELAY_HOST names how this container reaches it (host.docker.internal).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SandboxRoundTripTest {
    private val pairing: String? = System.getenv("GLANCE_PAIR")?.takeIf { it.isNotBlank() }
    private val relayHost: String? = System.getenv("GLANCE_RELAY_HOST")?.takeIf { it.isNotBlank() }

    private fun reach(url: String): String = relayHost?.let { url.replace("//localhost:", "//$it:") } ?: url

    /** The pairing link with its relay address made reachable from here. */
    private fun reachable(link: String): String {
        val r = Regex("[?&]r=([^&]+)").find(link)?.groupValues?.get(1) ?: return link
        val address = String(Base64.getUrlDecoder().decode(r.padEnd((r.length + 3) / 4 * 4, '=')))
        val again = Base64.getUrlEncoder().withoutPadding().encodeToString(reach(address).toByteArray())
        return link.replace("r=$r", "r=$again")
    }

    @Test
    fun pairsSaysHelloAndGetsTheBoard() {
        assumeTrue("GLANCE_PAIR not set: the sandbox round trip is run by hand", pairing != null)
        val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(main)
        val memory = MemoryVault()
        val vault = object : Vault {
            override fun read(name: String) = memory.read(name)?.let { if (name == "relay") reach(it) else it }
            override fun write(name: String, value: String) = memory.write(name, value)
            override fun delete(name: String) = memory.delete(name)
        }
        var board: RunBoard? = null
        var attention: Attention? = null
        try { runBlocking {
            val link = withContext(main) {
                Link(vault, { "Glance JVM check" }, "0.4.0-check").also { link ->
                    link.watching = { true }
                    link.boardState = { Link.BoardState(true, null, null) }
                    link.onBoard = { board = it }
                    link.onAttention = { attention = it }
                    link.pair(reachable(pairing!!))
                }
            }
            val paired = waitFor(30) { withContext(main) { link.paired } }
            println("paired: $paired (${withContext(main) { link.pairingNote }})")
            assertTrue("pairing failed: ${withContext(main) { link.pairingNote }}", paired)
            withContext(main) { link.start() }
            val online = waitFor(30) { withContext(main) { link.online } }
            println("status: ${withContext(main) { link.status.label }}, host ${withContext(main) { link.host }}")
            assertTrue("never online: ${withContext(main) { link.status.detail }}", online)
            withContext(main) { link.sendWatching() }
            val gotBoard = waitFor(20) { board != null }
            println("board: ${board?.let { "${it.runs.size} runs, ${it.waiting.size} waiting, ${it.repos.size} to release" } ?: "none"}")
            println("attention: ${attention?.let { "${it.cards.size} cards" } ?: "none"}")
            println("speech server given: ${withContext(main) { link.speech != null }}")
            val ping = waitFor(40) { withContext(main) { link.roundTripMs != null } }
            println("ping round trip: ${withContext(main) { link.roundTripMs }} ms ($ping)")
            assertTrue("no board from MailPilot", gotBoard)
        } } finally { Log.lines.takeLast(40).forEach { println("log: $it") } }
    }

    private suspend fun waitFor(seconds: Int, check: suspend () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + seconds * 1000L
        while (System.currentTimeMillis() < end) {
            if (check()) return true
            kotlinx.coroutines.delay(200)
        }
        return check()
    }
}
