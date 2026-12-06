package io.github.jensvh.mailpilot.glance.glasses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.meta.wearable.dat.core.session.DeviceSession
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.meta.wearable.dat.display.Display
import com.meta.wearable.dat.display.addDisplay
import com.meta.wearable.dat.display.types.DisplayState
import com.meta.wearable.dat.display.views.ContentScope
import io.github.jensvh.mailpilot.glance.support.Main
import io.github.jensvh.mailpilot.glance.support.finishes
import io.github.jensvh.mailpilot.glance.support.rest
import io.github.jensvh.mailpilot.glance.support.waitUntil
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What goes on the lens: the toolkit builds it when it is sent. */
typealias LensView = ContentScope.() -> Unit

/**
 * The lens (the toolkit's display), taken from Stride Lab.
 *
 * - The display doesn't wait for the glasses the way a camera does: asked for while the glasses are still arriving, it
 *   fails once. It is retried.
 * - Closing is confirmed: clear, stop, wait for stopped.
 * - Each instance has a generation number; callbacks from an older one are ignored.
 *
 * Main thread only.
 */
class GlassesDisplay {
    var phase by mutableStateOf<Phase>(Phase.Off)
        private set
    /** How long the last card took to send. */
    var sendMs by mutableStateOf<Int?>(null)
        private set
    var lastError = ""
        private set
    /** Set when the session refuses a new display (already added): only a new session can bring it back. */
    var needsNewSession = false
        private set
    var lastSentAt: Long? = null
        private set
    /** A card was shown in this session (it may have been closed on the glasses since, which the toolkit doesn't
     *  report). */
    var usedInSession = false
        private set

    var onLog: ((String) -> Unit)? = null

    private var display: Display? = null
    private var displayGen = 0
    private var displayWatch: Job? = null
    private var closingDisplay = false

    val isOpen: Boolean get() = display != null

    /** Sends a view to the lens. fresh: restart the display first (a display can report "started" while the lens
     *  shows Meta's home). */
    suspend fun show(session: DeviceSession, view: LensView, fresh: Boolean): Boolean {
        val target = attachDisplay(session, fresh) ?: return false
        return try {
            val started = System.currentTimeMillis()
            val result = target.sendContent(view)
            val failure = result.errorOrNull()
            if (failure != null || result.isFailure) {
                lastError = "sending the card failed: ${failure?.description ?: result.exceptionOrNull()?.message ?: "unknown"}"
                onLog?.invoke("display: $lastError")
                return false
            }
            sendMs = (System.currentTimeMillis() - started).toInt()
            lastSentAt = System.currentTimeMillis()
            usedInSession = true
            onLog?.invoke("display: card sent in ${sendMs ?: 0} ms")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            lastError = "sending the card failed: ${e.message ?: e.javaClass.simpleName}"
            onLog?.invoke("display: $lastError")
            false
        }
    }

    private suspend fun attachDisplay(session: DeviceSession, fresh: Boolean): Display? {
        needsNewSession = false
        display?.let { current -> if (current.state.value == DisplayState.STARTED && !fresh) return current }
        if (display != null) {
            onLog?.invoke("display: restarting it")
            closeDisplay(clear = false)
        }
        phase = Phase.Starting
        var lastFailure = ""
        for (attempt in 1..10) {
            if (!currentCoroutineContext().isActive) break
            val result = runCatching { session.addDisplay() }.getOrElse { e ->
                lastFailure = e.message ?: e.javaClass.simpleName
                null
            }
            val capability = result?.getOrNull()
            if (capability != null) {
                displayGen += 1
                val gen = displayGen
                display = capability
                displayWatch?.cancel()
                displayWatch = Main.scope.launch {
                    capability.state.collect { displayStateChanged(it, gen) }
                }
                // On Android the display starts by itself once added.
                waitUntil(5.0, 0.1) { capability.state.value == DisplayState.STARTED }
                if (capability.state.value == DisplayState.STARTED && displayGen == gen) {
                    phase = Phase.On
                    onLog?.invoke("display: started (attempt $attempt)")
                    return capability
                }
                lastFailure = "the display did not start (${capability.state.value})"
                closeDisplay(clear = false)
                phase = Phase.Starting
            } else if (result != null) {
                val error = result.errorOrNull()
                lastFailure = error?.description ?: result.exceptionOrNull()?.message ?: "unknown"
                if (error == DeviceSessionError.CAPABILITY_ALREADY_ADDED) {
                    needsNewSession = true
                    lastError = "the session still holds the old display"
                    phase = Phase.Failed(lastError)
                    onLog?.invoke("display: $lastError, a new session is needed")
                    return null
                }
            }
            onLog?.invoke("display: attempt $attempt failed: $lastFailure")
            rest(0.75)
        }
        lastError = "could not open the display: $lastFailure"
        phase = Phase.Failed(lastFailure)
        return null
    }

    private fun displayStateChanged(state: DisplayState, gen: Int) {
        if (gen != displayGen) return
        onLog?.invoke("display: $state")
        if ((state == DisplayState.STOPPED || state == DisplayState.CLOSED) && !closingDisplay && display != null) {
            // Stopped by the glasses: let go of it.
            displayGen += 1
            display = null
            displayWatch?.cancel()
            displayWatch = null
            phase = Phase.Off
        }
    }

    /** Clears the lens, stops the display and waits until it has stopped. */
    suspend fun closeDisplay(clear: Boolean = true) {
        val closing = display
        if (closing == null) {
            if (phase != Phase.Off && phase != Phase.Starting) phase = Phase.Off
            return
        }
        closingDisplay = true
        try {
            displayGen += 1
            display = null
            phase = Phase.Stopping
            if (clear) finishes(2.0) { runCatching { closing.clearDisplay() } }
            runCatching { closing.stop() }
            waitUntil(2.0, 0.1) { closing.state.value == DisplayState.STOPPED || closing.state.value == DisplayState.CLOSED }
            displayWatch?.cancel()
            displayWatch = null
            lastSentAt = null
            phase = Phase.Off
        } finally {
            closingDisplay = false
        }
    }

    /** The session ended: everything on it is gone. */
    fun dropAll() {
        displayGen += 1
        display = null
        displayWatch?.cancel()
        displayWatch = null
        lastSentAt = null
        usedInSession = false
        if (phase != Phase.Off) phase = Phase.Off
    }

    /** The app is closing: no time to wait for answers. */
    fun shutdownNow() {
        display?.let { runCatching { it.stop() } }
        dropAll()
    }
}
