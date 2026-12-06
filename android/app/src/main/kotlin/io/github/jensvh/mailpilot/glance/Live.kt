package io.github.jensvh.mailpilot.glance

import androidx.compose.runtime.snapshotFlow
import io.github.jensvh.mailpilot.glance.glasses.LensTap
import io.github.jensvh.mailpilot.glance.link.Link
import io.github.jensvh.mailpilot.glance.support.Main
import io.github.jensvh.mailpilot.glance.ui.Shell
import io.github.jensvh.mailpilot.glance.voice.SttClient
import java.net.URI
import kotlinx.coroutines.launch

/**
 * Joins the screens to the real things. The screens only know `Shell` (plain values and functions) and the board;
 * this keeps the shell's values in step with the link, the glasses and the microphone, and sends what the screens ask
 * for to the coordinator. Nothing else in the app touches both sides.
 */
class Live(private val duty: OnDuty) {
    val shell = Shell()

    /** Everything the shell shows, read in one go. */
    private data class View(
        val link: Shell.LinkState,
        val linkDetail: String?,
        val host: String?,
        val deviceShort: String?,
        val pingMs: Int?,
        val pairingNote: String?,
        val pairingBusy: Boolean,
        val notifyTopic: String?,
        val notifyServer: String?,
        val speechHost: String?,
        val duty: Shell.Duty,
        val lens: String,
        val voice: String,
        val partial: String,
        val heard: String?,
        val banner: String?,
        val glasses: Shell.GlassesState,
        val glassesRegistered: Boolean,
        val glassesRegistration: String,
        val glassesInfo: String,
        val glassesStatus: String,
    )

    init {
        shell.version = duty.appVersion
        shell.toggleDuty = { if (duty.stage == OnDuty.Stage.Off) duty.start() else duty.stop() }
        shell.pair = { duty.link.pair(it) }
        shell.unpair = { duty.unpair() }
        shell.answer = { card, option -> duty.answer(card, option) }
        shell.answerWords = { card, words -> duty.answerWords(card, words) }
        shell.later = { duty.later(it) }
        shell.sendHeard = { duty.tap(LensTap.SEND) }
        shell.againHeard = { duty.tap(LensTap.AGAIN) }
        shell.cancelHeard = { duty.tap(LensTap.CANCEL) }
        shell.talk = { duty.talk() }
        shell.showOnLens = { duty.reopenLens() }
        shell.registerGlasses = { duty.glasses.register() }
        shell.unregisterGlasses = { duty.glasses.unregister() }
        shell.testSpeech = { testSpeech() }

        // Whatever changes in any of them: read all of it again. Only what differs is set, so the screens draw
        // again only for that.
        put(read())
        Main.scope.launch { snapshotFlow { read() }.collect { put(it) } }
    }

    private fun read(): View {
        val link = duty.link
        val glasses = duty.glasses
        return View(
            link = state(link.status),
            linkDetail = link.status.detail,
            host = link.host,
            deviceShort = link.deviceId?.take(8),
            pingMs = link.roundTripMs,
            pairingNote = link.pairingNote,
            pairingBusy = link.pairingBusy,
            notifyTopic = link.notify?.topic,
            notifyServer = link.notify?.ownServer,
            speechHost = link.speech?.let { runCatching { URI(it.first).host }.getOrNull() ?: it.first },
            duty = stage(duty.stage),
            lens = duty.lens,
            voice = duty.ears.mode.word,
            partial = duty.ears.partial,
            heard = if (duty.isOn) duty.cards.heard else null,
            banner = duty.banner ?: glasses.banner ?: link.warning ?: duty.ears.problem,
            glasses = when {
                !glasses.connected -> Shell.GlassesState.None
                glasses.worn -> Shell.GlassesState.Worn
                else -> Shell.GlassesState.Connected
            },
            glassesRegistered = glasses.registered,
            glassesRegistration = glasses.registration,
            glassesInfo = glasses.deviceInfo,
            glassesStatus = glasses.status,
        )
    }

    private fun put(v: View) {
        with(shell) {
            if (link != v.link) link = v.link
            if (linkDetail != v.linkDetail) linkDetail = v.linkDetail
            if (host != v.host) host = v.host
            if (deviceShort != v.deviceShort) deviceShort = v.deviceShort
            if (pingMs != v.pingMs) pingMs = v.pingMs
            if (pairingNote != v.pairingNote) pairingNote = v.pairingNote
            if (pairingBusy != v.pairingBusy) pairingBusy = v.pairingBusy
            if (notifyTopic != v.notifyTopic) notifyTopic = v.notifyTopic
            if (notifyServer != v.notifyServer) notifyServer = v.notifyServer
            if (speechHost != v.speechHost) speechHost = v.speechHost
            if (duty != v.duty) duty = v.duty
            if (lens != v.lens) lens = v.lens
            if (voice != v.voice) voice = v.voice
            if (partial != v.partial) partial = v.partial
            if (heard != v.heard) heard = v.heard
            if (banner != v.banner) banner = v.banner
            if (glasses != v.glasses) glasses = v.glasses
            if (glassesRegistered != v.glassesRegistered) glassesRegistered = v.glassesRegistered
            if (glassesRegistration != v.glassesRegistration) glassesRegistration = v.glassesRegistration
            if (glassesInfo != v.glassesInfo) glassesInfo = v.glassesInfo
            if (glassesStatus != v.glassesStatus) glassesStatus = v.glassesStatus
        }
    }

    private fun state(status: Link.Status): Shell.LinkState = when (status) {
        Link.Status.Unpaired -> Shell.LinkState.Unpaired
        Link.Status.Connecting -> Shell.LinkState.Connecting
        Link.Status.Online -> Shell.LinkState.Online
        Link.Status.Silent -> Shell.LinkState.Silent
        is Link.Status.Offline -> Shell.LinkState.Offline
    }

    private fun stage(stage: OnDuty.Stage): Shell.Duty = when (stage) {
        OnDuty.Stage.Off -> Shell.Duty.Off
        OnDuty.Stage.Starting -> Shell.Duty.Starting
        OnDuty.Stage.On -> Shell.Duty.On
        OnDuty.Stage.Ending -> Shell.Duty.Ending
    }

    private fun testSpeech() {
        val speech = duty.link.speech ?: return
        shell.speechCheck = "Asking…"
        SttClient.health(speech.first, speech.second) { text, _ -> shell.speechCheck = text }
    }
}
