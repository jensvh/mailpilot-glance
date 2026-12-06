package io.github.jensvh.mailpilot.glance.glasses

import android.app.Activity
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.SpecificDeviceSelector
import com.meta.wearable.dat.core.session.DeviceSession
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.types.Device
import com.meta.wearable.dat.core.types.DeviceCompatibility
import com.meta.wearable.dat.core.types.DeviceIdentifier
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.meta.wearable.dat.core.types.DonState
import com.meta.wearable.dat.core.types.LinkState
import com.meta.wearable.dat.core.types.RegistrationError
import com.meta.wearable.dat.core.types.RegistrationState
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import io.github.jensvh.mailpilot.glance.support.rest
import io.github.jensvh.mailpilot.glance.support.waitUntil
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The state of one part of the glasses link, as shown in the status strip. */
sealed interface Phase {
    data object Off : Phase
    data object Starting : Phase
    data object On : Phase
    data object Paused : Phase
    data object Stopping : Phase
    data class Failed(val why: String) : Phase

    val label: String
        get() = when (this) {
            Off -> "off"
            Starting -> "starting"
            On -> "on"
            Paused -> "paused"
            Stopping -> "stopping"
            is Failed -> "failed: $why"
        }
}

/**
 * Everything that goes through Meta's Device Access Toolkit, coordinated so that it can't get stuck (taken from
 * Stride Lab, where it was tried on the glasses; the camera is left out, which also leaves out the LED and the
 * muted-sound rules):
 * - one action at a time (`run`), each with a time limit;
 * - each session and display has a generation number, and callbacks from an older one are ignored;
 * - closing is confirmed: display first, then the session;
 * - one session, at least 2 s between sessions, one retry, no reopen loop.
 *
 * Rules of the glasses this follows (Meta's developer forum): the back gesture ends the app on the glasses and can't
 * be caught; one tap pauses a session, a second tap resumes; the device is picked by hand, because the automatic
 * selector is still empty at the moment of a tap.
 *
 * Main thread only. `start()` once the toolkit is initialized.
 */
class Glasses {
    // Registration and device
    var registration by mutableStateOf("unknown")
        private set
    var registered by mutableStateOf(false)
        private set
    var devices by mutableStateOf(0)
        private set
    var deviceInfo by mutableStateOf("no glasses listed")
        private set
    var connected by mutableStateOf(false)
        private set
    var worn by mutableStateOf(false)
        private set
    var battery by mutableStateOf<Int?>(null)
        private set
    var banner by mutableStateOf<String?>(
        "Not registered with the Meta AI app: open Settings and tap Register."
    )
        private set

    // What is open, what is running
    var sessionPhase by mutableStateOf<Phase>(Phase.Off)
        private set
    var status by mutableStateOf("")
        private set
    var busy by mutableStateOf<String?>(null)
        private set

    val display = GlassesDisplay()

    /** Something about the glasses changed: connected, worn, battery, the session. */
    var onChanged: (() -> Unit)? = null
    /** The glasses ended the session themselves. */
    var onSessionEnded: (() -> Unit)? = null
    /** On duty keeps its session between cards. */
    var keepSessionOpen = false
    /** The activity on screen: registration goes through the Meta AI app and needs one to start from. */
    var activity: () -> Activity? = { null }

    private var started = false
    private val known = HashMap<DeviceIdentifier, Device>()
    private var deviceWatches: List<Job> = emptyList()
    private var wasConnected = false

    private var session: DeviceSession? = null
    private var sessionGen = 0
    private var sessionJobs: List<Job> = emptyList()
    private var closingSession = false
    private var lastSessionEnd = 0L
    private var pauseTimer: Job? = null
    private var idleTimer: Job? = null
    private var sessionRefusals = 0

    private var lastWork: Job? = null
    private var currentWorker: Job? = null
    private var queueGen = 0
    private var busyId = 0L
    private var busyCount = 0L

    init {
        display.onLog = { Log.say(it) }
    }

    /** Listens to the toolkit. Only after `Wearables.initialize` worked. */
    fun start() {
        if (started) return
        started = true
        Main.scope.launch {
            Wearables.registrationState.collect { state ->
                registration = state.name.lowercase()
                val was = registered
                registered = state == RegistrationState.REGISTERED
                Log.say("registration: $registration")
                if (was && !registered && session != null) {
                    run("registration lost") { closeSession("the registration was lost") }
                }
                updateBanner()
                onChanged?.invoke()
            }
        }
        Main.scope.launch {
            Wearables.registrationErrorStream.collect { error ->
                // Meta: "already registered" is a success.
                if (error == RegistrationError.ALREADY_REGISTERED) say("Already registered with the Meta AI app.")
                else if (error == RegistrationError.META_AI_NOT_INSTALLED) say("The Meta AI app isn't installed on this phone.")
                else say("registration failed: ${error.description}")
            }
        }
        Main.scope.launch {
            Wearables.devices.collect { list ->
                devices = list.size
                Log.say("glasses listed: ${list.size}")
                watchDevices(list)
            }
        }
    }

    /** The line shown under the status strip. */
    fun say(text: String) {
        status = text
        Log.say(text)
    }

    fun clearStatus() {
        status = ""
        sessionRefusals = 0
        updateBanner()
    }

    val hasSession: Boolean get() = session != null
    /** The glasses refused a session twice in a row: only switching them off and on helps. */
    val refusing: Boolean get() = sessionRefusals >= 2

    // Action queue

    /**
     * Runs one action at a time, in order. Each gets a time limit; when it takes longer it is abandoned with a
     * message. `preempt` (going off duty, the reset buttons) cancels the running action and drops the waiting ones.
     */
    fun run(label: String, timeout: Double = 30.0, preempt: Boolean = false, work: suspend () -> Unit) {
        if (preempt) {
            queueGen += 1
            currentWorker?.cancel()
        }
        val gen = queueGen
        val previous = if (preempt) null else lastWork
        lastWork = Main.scope.launch {
            previous?.join()
            if (gen != queueGen) return@launch
            busyCount += 1
            val id = busyCount
            busyId = id
            busy = label
            val worker = Main.scope.launch { work() }
            currentWorker = worker
            val finished = withTimeoutOrNull((timeout * 1000).toLong()) { worker.join(); true } ?: false
            if (!finished) {
                worker.cancel()
                say("“$label” took more than ${timeout.toInt()} s and was stopped. If things stay stuck, use Reset.")
            }
            if (busyId == id) {
                busy = null
                currentWorker = null
            }
            scheduleIdleClose()
        }
    }

    // Devices

    private fun watchDevices(ids: Set<DeviceIdentifier>) {
        deviceWatches.forEach { it.cancel() }
        known.keys.retainAll(ids)
        deviceWatches = ids.mapNotNull { id ->
            val flow = Wearables.devicesMetadata[id] ?: return@mapNotNull null
            Main.scope.launch {
                flow.collect { device ->
                    known[id] = device
                    refreshDevice()
                }
            }
        }
        refreshDevice()
    }

    fun refreshDevice() {
        val device = preferredDevice()
        if (device == null) {
            deviceInfo = "no glasses listed"
            connected = false
            worn = false
            battery = null
            wasConnected = false
            updateBanner()
            onChanged?.invoke()
            return
        }
        connected = device.linkState == LinkState.CONNECTED
        worn = device.donState == DonState.DONNED
        battery = device.batteryLevel.takeIf { it > 0 }
        val name = device.name.ifEmpty { "glasses" }
        val info = "$name: ${device.linkState.name.lowercase()}, ${device.compatibility.displayString}, ${device.donState.name.lowercase()}" +
            (if (device.isDisplayCapable()) ", has display" else ", no display") +
            (battery?.let { ", battery $it%" } ?: "")
        if (info != deviceInfo) {
            deviceInfo = info
            Log.say("glasses: $info")
        }
        // Lost the link: whatever ran on it is gone.
        if (wasConnected && !connected && session != null) {
            run("glasses disconnected") { closeSession("the glasses disconnected") }
        }
        wasConnected = connected
        updateBanner()
        onChanged?.invoke()
    }

    private fun updateBanner() {
        banner = when {
            !registered -> "Not registered with the Meta AI app: open Settings and tap Register."
            devices == 0 -> "No glasses listed: check they are paired in the Meta AI app."
            !connected -> "The glasses are not connected: open the Meta AI app and check they show as connected."
            sessionRefusals >= 2 -> "The glasses keep refusing. Switch them off and on with the power switch, then try again."
            else -> null
        }
    }

    /** Worn and connected first, then connected, then compatible. */
    private fun preferredDevice(): Device? {
        fun rank(d: Device): Int = when {
            d.linkState == LinkState.CONNECTED && d.donState == DonState.DONNED -> 0
            d.linkState == LinkState.CONNECTED -> 1
            d.compatibility == DeviceCompatibility.COMPATIBLE -> 2
            else -> 3
        }
        return known.values.minByOrNull { rank(it) }
    }

    private fun preferredId(): DeviceIdentifier? {
        val best = preferredDevice() ?: return null
        return known.entries.firstOrNull { it.value === best }?.key
    }

    // Registration

    fun register() {
        if (registered) {
            say("Already registered with the Meta AI app. To start over: Unregister, then Register again.")
            return
        }
        if (!started) {
            say("The glasses toolkit isn't ready: allow Nearby devices for Glance, then try again.")
            return
        }
        val from = activity() ?: return say("Open the app to register.")
        run("registering") {
            runCatching { Wearables.startRegistration(from) }
                .onSuccess { say("registration started: confirm in the Meta AI app") }
                .onFailure { say("registration failed: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    fun unregister() {
        if (!started) return
        val from = activity() ?: return say("Open the app to unregister.")
        run("unregistering") {
            closeSession("unregistering")
            runCatching { Wearables.startUnregistration(from) }
                .onFailure { say("unregister failed: ${it.message ?: it.javaClass.simpleName}") }
        }
    }

    /** The Meta AI app calls back through an intent. Reports whether it was one for the toolkit. */
    fun handle(intent: Intent): Boolean {
        if (!started) return false
        val result = runCatching {
            Wearables.handleIntent(intent) { request ->
                activity()?.let { request.continueRegistration(it) }
            }
        }.getOrElse {
            say("callback failed: ${it.message ?: it.javaClass.simpleName}")
            return false
        }
        val handled = result.getOrNull() == true
        Log.say(if (handled) "Meta AI app answered" else "a link that isn't for the toolkit")
        return handled
    }

    // Session

    /** The open session if it is healthy, otherwise a new one. */
    suspend fun ensureSession(): DeviceSession? {
        session?.let { current ->
            when (current.state.value) {
                DeviceSessionState.STARTED -> return current
                DeviceSessionState.PAUSED -> {
                    say("The session is paused on the glasses: tap the side of the glasses once to resume.")
                    return null
                }
                DeviceSessionState.IDLE, DeviceSessionState.STARTING -> {
                    if (waitUntil(10.0, 0.2) { current.state.value == DeviceSessionState.STARTED }) return current
                    closeSession("it did not start", quiet = true)
                }
                else -> closeSession("it was ${current.state.value.name.lowercase()}", quiet = true)
            }
        }
        for (attempt in 1..2) {
            val (opened, retry) = openSession()
            if (opened != null) {
                sessionRefusals = 0
                updateBanner()
                return opened
            }
            if (!retry || attempt != 1 || !currentCoroutineContext().isActive) break
            say("trying once more…")
        }
        sessionRefusals += 1
        updateBanner()
        return null
    }

    private suspend fun openSession(): Pair<DeviceSession?, Boolean> {
        if (!registered) {
            say("Not registered: tap Register with the Meta AI app in Settings first.")
            return null to false
        }
        if (preferredDevice()?.linkState != LinkState.CONNECTED) {
            waitUntil(5.0, 0.25) { preferredDevice()?.linkState == LinkState.CONNECTED }
        }
        val device = preferredDevice()
        val id = preferredId()
        if (device == null || id == null) {
            say("No glasses listed. Check the glasses are paired in the Meta AI app.")
            return null to false
        }
        if (device.linkState != LinkState.CONNECTED) {
            say("The glasses are not connected (${device.linkState.name.lowercase()}). Open the Meta AI app, check they show as connected, then try again.")
            return null to false
        }
        when (device.compatibility) {
            DeviceCompatibility.DEVICE_UPDATE_REQUIRED -> {
                say("The glasses need a software update (Meta AI app → glasses settings).")
                return null to false
            }
            DeviceCompatibility.SDK_UPDATE_REQUIRED -> {
                say("These glasses need a newer toolkit version in MailPilot Glance.")
                return null to false
            }
            else -> {}
        }
        // Meta: leave at least 2 seconds between sessions.
        val gap = 2.0 - (System.currentTimeMillis() - lastSessionEnd) / 1000.0
        if (gap > 0) rest(gap)
        if (!currentCoroutineContext().isActive) return null to false

        say("opening a session on ${device.name.ifEmpty { "the glasses" }}…")
        sessionGen += 1
        val gen = sessionGen
        sessionPhase = Phase.Starting
        val result = runCatching { Wearables.createSession(SpecificDeviceSelector(id)) }.getOrElse {
            sessionPhase = Phase.Failed(it.message ?: "unknown")
            lastSessionEnd = System.currentTimeMillis()
            say("session failed: ${it.message ?: it.javaClass.simpleName}")
            return null to false
        }
        val opened = result.getOrNull()
        if (opened == null) {
            val error = result.errorOrNull()
            val why = explain(error, result.exceptionOrNull())
            sessionPhase = Phase.Failed(why)
            lastSessionEnd = System.currentTimeMillis()
            say("session failed: $why")
            return null to (error == DeviceSessionError.NO_ELIGIBLE_DEVICE || error == DeviceSessionError.SESSION_ALREADY_EXISTS)
        }
        session = opened
        observe(opened, gen)
        runCatching { opened.start() }.onFailure {
            if (session === opened && sessionGen == gen) dropSession()
            sessionPhase = Phase.Failed(it.message ?: "unknown")
            say("session failed: ${it.message ?: it.javaClass.simpleName}")
            return null to false
        }
        waitUntil(15.0, 0.2) {
            opened.state.value == DeviceSessionState.STARTED || opened.state.value == DeviceSessionState.STOPPED
        }
        if (opened.state.value == DeviceSessionState.STARTED && session === opened) {
            sessionPhase = Phase.On
            say("session started")
            onChanged?.invoke()
            return opened to false
        }
        say("The session did not start (${opened.state.value.name.lowercase()}).")
        closeSession("it did not start", quiet = true)
        return null to true
    }

    private fun observe(opened: DeviceSession, gen: Int) {
        sessionJobs = sessionJobs + Main.scope.launch {
            opened.state.collect { state ->
                if (sessionGen != gen) return@collect
                sessionStateChanged(state)
            }
        } + Main.scope.launch {
            opened.errors.collect { error ->
                if (sessionGen != gen) return@collect
                say("session error: ${explain(error, null)}")
            }
        }
    }

    private fun sessionStateChanged(state: DeviceSessionState) {
        Log.say("session: ${state.name.lowercase()}")
        when (state) {
            DeviceSessionState.STARTED -> {
                if (sessionPhase == Phase.Paused) say("resumed on the glasses")
                pauseTimer?.cancel()
                sessionPhase = Phase.On
                onChanged?.invoke()
            }
            DeviceSessionState.PAUSED -> {
                sessionPhase = Phase.Paused
                say("Paused on the glasses: tap the side of the glasses once to resume.")
                onChanged?.invoke()
                // Off duty a paused session is closed after 30 s; on duty it waits for the tap.
                pauseTimer?.cancel()
                pauseTimer = Main.after(30.0) {
                    if (sessionPhase == Phase.Paused && !keepSessionOpen) {
                        run("closing a paused session") { closeSession("paused for 30 s") }
                    }
                }
            }
            DeviceSessionState.STOPPING -> if (!closingSession) sessionPhase = Phase.Stopping
            DeviceSessionState.STOPPED -> {
                val intended = closingSession
                val link = preferredDevice()?.linkState?.name?.lowercase() ?: "unknown"
                dropSession()
                if (!intended) {
                    // The glasses give no reason. Link up: the back gesture, tap-and-hold or a call. Link down: out of reach.
                    say("The glasses ended the session (link: $link). The next card opens a new one.")
                    onSessionEnded?.invoke()
                }
                onChanged?.invoke()
            }
            else -> {}
        }
    }

    /** The session is gone: drop everything that hung off it. */
    private fun dropSession() {
        sessionGen += 1
        sessionJobs.forEach { it.cancel() }
        sessionJobs = emptyList()
        pauseTimer?.cancel()
        display.dropAll()
        session = null
        lastSessionEnd = System.currentTimeMillis()
        sessionPhase = Phase.Off
    }

    /** Closes the display and then the session, each confirmed with a time limit. Afterwards nothing is held,
     *  whatever the glasses said. */
    suspend fun closeSession(reason: String, quiet: Boolean = false) {
        val current = session
        if (current == null) {
            if (sessionPhase != Phase.Off) sessionPhase = Phase.Off
            return
        }
        closingSession = true
        try {
            if (!quiet) say("closing the session ($reason)…")
            sessionPhase = Phase.Stopping
            display.closeDisplay()
            runCatching { current.stop() }
            val stopped = waitUntil(3.0, 0.1) { current.state.value == DeviceSessionState.STOPPED }
            if (session === current) dropSession()
            if (!quiet) say(if (stopped) "session closed" else "session dropped (the glasses did not confirm)")
            onChanged?.invoke()
        } finally {
            closingSession = false
        }
    }

    /** A session nobody uses is closed after a minute (not while on duty). */
    private fun scheduleIdleClose() {
        idleTimer?.cancel()
        if (session == null || keepSessionOpen) return
        idleTimer = Main.after(60.0) {
            if (session != null && !display.isOpen && !keepSessionOpen && busy == null) {
                run("closing the unused session") { closeSession("unused for a minute") }
            }
        }
    }

    // The lens

    /**
     * Puts a card on the lens. An open display is updated in place. `reopen` shows it on a new session instead:
     * after the back gesture the app is closed on the glasses without a word to the phone, and only a new session
     * brings a card back.
     */
    suspend fun show(view: LensView, reopen: Boolean): Boolean {
        val current = session
        if (!reopen && display.isOpen && current != null && current.state.value == DeviceSessionState.STARTED) {
            if (display.show(current, view, fresh = false)) return true
            Log.say("display: updating the card failed (${display.lastError}); opening it again")
        }
        var target = ensureSession() ?: return false
        if (reopen && display.usedInSession) {
            Log.say("display: reopening on a new session")
            closeSession("reopening the lens", quiet = true)
            target = ensureSession() ?: return false
        }
        var ok = display.show(target, view, fresh = true)
        if (!ok && display.needsNewSession) {
            closeSession("the display was stuck", quiet = true)
            ensureSession()?.let { fresh -> ok = display.show(fresh, view, fresh = true) }
        }
        if (!ok) say("display: ${display.lastError}")
        return ok
    }

    suspend fun closeCard() = display.closeDisplay()

    // Closing

    /** Closes everything that runs on the glasses; keeps the registration. */
    suspend fun closeEverything() {
        if (session != null) closeSession("stop everything") else dropSession()
    }

    /** The app is being closed: release the glasses at once, without waiting for answers (there is no time). */
    fun shutdownNow() {
        idleTimer?.cancel()
        pauseTimer?.cancel()
        currentWorker?.cancel()
        display.shutdownNow()
        session?.let { runCatching { it.stop() } }
        session = null
        sessionPhase = Phase.Off
    }

    companion object {
        fun explain(error: DeviceSessionError?, thrown: Throwable?): String = when (error) {
            null -> thrown?.message ?: "unknown"
            DeviceSessionError.NO_ELIGIBLE_DEVICE -> "no eligible glasses (not connected, or not registered for this app)"
            DeviceSessionError.SESSION_ALREADY_EXISTS -> "a session is already running"
            DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED -> "the toolkit app on the glasses needs an update (Meta AI app → glasses → updates)"
            DeviceSessionError.THERMAL_CRITICAL, DeviceSessionError.THERMAL_EMERGENCY -> "the glasses are too hot"
            DeviceSessionError.BATTERY_CRITICAL -> "the glasses' battery is too low"
            DeviceSessionError.CAPABILITY_ALREADY_ADDED -> "the session still holds the old one"
            else -> error.description
        }
    }
}
