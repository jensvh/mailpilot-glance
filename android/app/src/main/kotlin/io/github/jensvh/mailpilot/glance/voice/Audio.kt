package io.github.jensvh.mailpilot.glance.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaMetadata
import android.media.MediaRecorder
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import java.util.concurrent.Executor
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.launch

/**
 * Microphone and sound through the glasses' Bluetooth headset link (or, with no glasses, the phone's own microphone
 * and loudspeaker). One recorder gives the level meter and 16 kHz PCM for the speech server; short sounds play as
 * voice communication, so they go where the call audio goes.
 *
 * `running` means the headset link (the communication device) is up. It is never switched as a side effect: on these
 * glasses, bringing it up while a toolkit session is open ends that session (seen on the iPhone, Meta ios#342), and
 * switching it on and off a few times can make the glasses refuse sessions (ios#375). `OnDuty` brings it up once,
 * before any session, and takes it down once, after the last one. Main thread, except where it says otherwise.
 */
class Audio(private val context: Context) {
    var running by mutableStateOf(false)
        private set
    var level by mutableStateOf(0.0)
        private set
    var input by mutableStateOf("—")
        private set
    var output by mutableStateOf("—")
        private set
    var viaGlasses by mutableStateOf(false)
        private set

    /** Called on the recording thread with 16 kHz, 16-bit mono PCM. */
    @Volatile var onPCM: ((ByteArray) -> Unit)? = null
    var onRouteChanged: (() -> Unit)? = null
    /** A media button: a tap on the glasses' frame arrives as play/pause. */
    var onMediaKey: ((String) -> Unit)? = null
    /** A call or another app took the sound (true), or gave it back (false). */
    var onInterrupted: ((Boolean) -> Unit)? = null

    private val manager = context.getSystemService(AudioManager::class.java)
    private val main: Executor = Executor { Main.scope.launch { it.run() } }
    private var recorder: AudioRecord? = null
    private var reader: Thread? = null
    private var focus: AudioFocusRequest? = null
    private var media: MediaSession? = null
    private val lock = Any()
    private var peak = 0f

    private val voiceAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val routeListener = AudioManager.OnCommunicationDeviceChangedListener {
        refreshRoute()
        Log.say("audio route: in $input, out $output")
        onRouteChanged?.invoke()
    }

    // Start and stop

    /** Starts, once the microphone was allowed (the activity asks for it before going on duty). */
    fun start(): Boolean {
        if (running) return true
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.say("microphone permission denied: allow it in Android's settings, Apps, Glance, Permissions")
            return false
        }
        return begin()
    }

    private fun begin(): Boolean {
        // Communication mode + the glasses as communication device = Android routes the glasses' microphone and
        // speakers. Without a headset the sound goes to the loudspeaker, not the earpiece.
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        val devices = manager.availableCommunicationDevices
        val glasses = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
        val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        (glasses ?: speaker)?.let { if (!manager.setCommunicationDevice(it)) Log.say("audio: the phone refused ${describe(it)}") }
        manager.addOnCommunicationDeviceChangedListener(main, routeListener)
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(voiceAttributes)
            .setOnAudioFocusChangeListener({ change ->
                val began = change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                if (began || change == AudioManager.AUDIOFOCUS_GAIN) {
                    Log.say(if (began) "audio interrupted (a call or another app)" else "audio interruption ended")
                    if (!began && running && recorder?.recordingState != AudioRecord.RECORDSTATE_RECORDING) startRecorder()
                    onInterrupted?.invoke(began)
                }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
            .build()
        manager.requestAudioFocus(request)
        focus = request
        refreshRoute()
        if (!startRecorder()) {
            release()
            return false
        }
        setUpMediaKeys()
        running = true
        Log.say("audio on: in $input, out $output")
        return true
    }

    fun stop() {
        if (!running) return
        running = false
        stopRecorder()
        // Give the glasses' media buttons and sound back to other apps.
        release()
        level = 0.0
        Log.say("audio off (headset link released)")
    }

    private fun release() {
        media?.run { isActive = false; release() }
        media = null
        runCatching { manager.removeOnCommunicationDeviceChangedListener(routeListener) }
        focus?.let { manager.abandonAudioFocusRequest(it) }
        focus = null
        manager.clearCommunicationDevice()
        manager.mode = AudioManager.MODE_NORMAL
    }

    /** A fresh recorder each time: after a route change an old one can keep the previous microphone. */
    @SuppressLint("MissingPermission")
    private fun startRecorder(): Boolean {
        stopRecorder()
        val minimum = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minimum <= 0) {
            Log.say("no usable microphone ($minimum)")
            return false
        }
        val made = runCatching {
            AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
                )
                .setBufferSizeInBytes(maxOf(minimum, CHUNK * 2 * 4))
                .build()
        }.getOrNull()
        if (made == null || made.state != AudioRecord.STATE_INITIALIZED) {
            made?.release()
            Log.say("the microphone could not be opened")
            return false
        }
        // In communication mode a voice-communication recorder takes the communication device's microphone.
        runCatching { made.startRecording() }.onFailure {
            made.release()
            Log.say("the microphone failed: ${it.message}")
            return false
        }
        recorder = made
        reader = Thread({ read(made) }, "glance-mic").apply { isDaemon = true; start() }
        return true
    }

    private fun stopRecorder() {
        val old = recorder ?: return
        recorder = null
        runCatching { old.stop() }
        reader?.join(500)
        reader = null
        old.release()
    }

    /** Recording thread. */
    private fun read(from: AudioRecord) {
        val samples = ShortArray(CHUNK)
        var lastLevelAt = 0L
        while (recorder === from) {
            val n = from.read(samples, 0, samples.size)
            if (n <= 0) {
                if (n < 0) break
                continue
            }
            var sum = 0.0
            for (i in 0 until n) {
                val s = samples[i] / 32768.0
                sum += s * s
            }
            val rms = sqrt(sum / n).toFloat()
            synchronized(lock) { peak = maxOf(peak, rms) }
            onPCM?.let { feed ->
                val bytes = ByteArray(n * 2)
                for (i in 0 until n) {
                    bytes[i * 2] = (samples[i].toInt() and 0xFF).toByte()
                    bytes[i * 2 + 1] = (samples[i].toInt() shr 8 and 0xFF).toByte()
                }
                feed(bytes)
            }
            val now = System.currentTimeMillis()
            if (now - lastLevelAt > 100) {
                lastLevelAt = now
                val value = min(1.0, rms * 6.0)
                Main.scope.launch { level = value }
            }
        }
    }

    /** The loudest the microphone has been since `resetPeak()`. */
    val currentPeak: Float get() = synchronized(lock) { peak }

    fun resetPeak() = synchronized(lock) { peak = 0f }

    // Short sounds

    /** The sound that goes with something: the microphone opened or closed, done, a problem, a question, something
     *  new. */
    fun earcon(name: String) {
        when (name) {
            "wake" -> tones(listOf(660.0 to 0.07, 990.0 to 0.09))
            "sleep" -> tones(listOf(660.0 to 0.07, 440.0 to 0.1))
            "done" -> tones(listOf(880.0 to 0.09))
            "error" -> tones(listOf(220.0 to 0.12, 0.0 to 0.05, 220.0 to 0.14))
            "ask" -> tones(listOf(740.0 to 0.08, 988.0 to 0.12))
            "push" -> tones(listOf(988.0 to 0.07, 0.0 to 0.04, 1319.0 to 0.1))
        }
    }

    /** Plays tones one after the other; a frequency of 0 is a pause. */
    private fun tones(parts: List<Pair<Double, Double>>) {
        if (!running) return
        val rate = TONE_RATE.toDouble()
        val total = (parts.sumOf { it.second } * rate).toInt()
        if (total <= 0) return
        val samples = ShortArray(total)
        var at = 0
        for ((frequency, seconds) in parts) {
            val count = min((seconds * rate).toInt(), total - at)
            if (count <= 0) continue
            for (i in 0 until count) {
                val t = i / rate
                val fade = min(1.0, min(t, seconds - t) / 0.008)
                val value = if (frequency > 0) sin(2.0 * PI * frequency * t) * 0.28 * fade else 0.0
                samples[at + i] = (value * Short.MAX_VALUE).toInt().toShort()
            }
            at += count
        }
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(voiceAttributes)
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(TONE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(total * 2)
                .build()
        }.getOrNull() ?: return
        track.write(samples, 0, total)
        track.notificationMarkerPosition = total
        track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(t: AudioTrack) { t.release() }
            override fun onPeriodicNotification(t: AudioTrack) {}
        })
        runCatching { track.play() }.onFailure { track.release() }
        // A marker can be missed: the track is released a moment after it must have ended anyway.
        Main.after(total / rate + 1.0) { runCatching { track.release() } }
    }

    // Route

    private fun refreshRoute() {
        val device = manager.communicationDevice
        input = device?.let { describe(it) } ?: "none"
        output = input
        viaGlasses = device?.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || device?.type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }

    private fun describe(device: AudioDeviceInfo): String {
        val kind = when (device.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth headset"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth audio"
            AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE"
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "phone mic"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "phone speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "phone earpiece"
            else -> "type ${device.type}"
        }
        return "${device.productName} ($kind)"
    }

    // Media buttons (taps on the glasses)

    private fun setUpMediaKeys() {
        val session = MediaSession(context, "Glance")
        session.setCallback(object : MediaSession.Callback() {
            private fun key(name: String) {
                Log.say("media button: $name")
                onMediaKey?.invoke(name)
            }
            override fun onPlay() = key("play")
            override fun onPause() = key("pause")
            override fun onSkipToNext() = key("next")
            override fun onSkipToPrevious() = key("previous")
            override fun onStop() = key("stop")
        })
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "MailPilot Glance")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "On duty")
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP
                )
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build()
        )
        session.isActive = true
        media = session
    }

    private companion object {
        const val RATE = 16_000
        const val TONE_RATE = 44_100
        /** 50 ms of microphone audio per read. */
        const val CHUNK = 800
    }
}
