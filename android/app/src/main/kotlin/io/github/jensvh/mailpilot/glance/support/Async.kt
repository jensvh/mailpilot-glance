package io.github.jensvh.mailpilot.glance.support

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The app's one thread for state: everything the screens read is changed on the main thread, as the
 * Swift app's @MainActor classes were. Long waits are coroutines on it, never blocked threads.
 */
object Main {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Runs `block` on the main thread after `seconds`. */
    fun after(seconds: Double, block: suspend () -> Unit): Job = scope.launch {
        rest(seconds)
        block()
    }
}

/** Checks a condition every `step` seconds until it holds or `seconds` pass. */
suspend fun waitUntil(seconds: Double, step: Double = 0.1, condition: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + (seconds * 1000).toLong()
    while (!condition()) {
        if (System.currentTimeMillis() > end) return condition()
        rest(step)
    }
    return true
}

/** Runs `op` and reports whether it finished within `seconds`. If not, it is cancelled and abandoned, so a hanging
 *  toolkit call can't block the app. */
suspend fun finishes(within: Double, op: suspend () -> Unit): Boolean =
    withTimeoutOrNull((within * 1000).toLong()) { op(); true } ?: false

/** Waits. */
suspend fun rest(seconds: Double) = delay((seconds * 1000).toLong())
