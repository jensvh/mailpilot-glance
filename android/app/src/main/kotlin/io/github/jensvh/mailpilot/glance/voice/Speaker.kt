package io.github.jensvh.mailpilot.glance.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jensvh.mailpilot.glance.link.LensSay
import io.github.jensvh.mailpilot.glance.support.Log
import io.github.jensvh.mailpilot.glance.support.Main
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Says what MailPilot wants said, with the phone's own voices: instant, free, and they work with the screen off.
 * Each piece is said with a voice of its language, so a Dutch subject inside an English sentence sounds right.
 *
 * The sound is voice communication, so it goes where the call audio goes: the glasses while their headset link is up
 * (see `Audio`). Main thread only; the engine's callbacks hop to it.
 */
class Speaker(context: Context) {
    var speaking by mutableStateOf(false)
        private set

    /** A speech message was said to the end (true) or cut off (false). Main thread. */
    var onFinished: ((String, Boolean) -> Unit)? = null
    /** How fast it talks: 1 is the phone's normal speed. */
    var rate: Double = 1.0
    /** The language of text that doesn't say which it is. */
    var language = "en"

    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        Main.scope.launch {
            ready = status == TextToSpeech.SUCCESS
            Log.say(if (ready) "speech: the phone's voice is ready" else "speech: the phone has no voice ($status)")
        }
    }

    /** The utterances still to be said, in order, and the message each belongs to. */
    private data class Job(val utterance: String, val id: String)
    private val jobs = mutableListOf<Job>()
    private val voices = HashMap<String, Voice?>()
    private var number = 0
    /** The engine says nothing about how far it is; it counts as busy from a speak until the last one is done. */
    private var engineBusy = false

    init {
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) { Main.scope.launch { ended(utteranceId, done = true) } }
            override fun onStop(utteranceId: String, interrupted: Boolean) { Main.scope.launch { ended(utteranceId, done = false) } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) { Main.scope.launch { ended(utteranceId, done = false) } }
            override fun onError(utteranceId: String, errorCode: Int) { Main.scope.launch { ended(utteranceId, done = false) } }
        })
    }

    /** Says the pieces one after the other. `lead`: a short silence first, for a sound that plays before it. */
    fun speak(id: String, parts: List<LensSay>, lead: Double = 0.0) {
        val wanted = parts.filter { it.text.isNotBlank() }
        if (wanted.isEmpty()) return
        // It counts as speaking from now on, before the first callback: whoever asks gets the truth.
        speaking = true
        if (!ready) {
            Log.say("speech: the voice isn't ready; skipped")
            Main.after(0.05) { settle() }
        }
        tts.setSpeechRate(rate.toFloat().coerceIn(0.5f, 2f))
        for ((index, part) in wanted.withIndex()) {
            if (index == 0 && lead > 0) tts.playSilentUtterance((lead * 1000).toLong(), TextToSpeech.QUEUE_ADD, null)
            number += 1
            val utterance = "u$number"
            voice(part.lang ?: guess(part.text))?.let { tts.voice = it }
            jobs += Job(utterance, id)
            engineBusy = true
            tts.speak(part.text, TextToSpeech.QUEUE_ADD, null, utterance)
        }
    }

    /** Something is still being said, or waits to be: by its own count, or by the engine's. */
    val busy: Boolean get() = jobs.isNotEmpty() || (ready && tts.isSpeaking)

    /** Stops at once. What was being said, and what waited, counts as cut off. */
    fun stop() {
        if (!busy && !speaking) return
        val cut = jobs.map { it.id }.distinct()
        jobs.clear()
        tts.stop()
        speaking = false
        engineBusy = false
        for (id in cut) onFinished?.invoke(id, false)
    }

    fun shutdown() = tts.shutdown()

    // Voices

    /** The best voice on this phone for a language: Belgian first for Dutch and French. */
    private fun voice(language: String): Voice? {
        val short = language.lowercase().take(2)
        if (voices.containsKey(short)) return voices[short]
        if (!ready) return null
        val codes = when (short) {
            "nl" -> listOf("nl-BE", "nl-NL")
            "fr" -> listOf("fr-BE", "fr-FR")
            else -> listOf("en-GB", "en-US")
        }
        val all = runCatching { tts.voices }.getOrNull().orEmpty().filter { !it.isNetworkConnectionRequired }
        var best: Voice? = null
        for (code in codes) {
            val locale = Locale.forLanguageTag(code)
            for (candidate in all.filter { it.locale.language == locale.language && it.locale.country == locale.country }) {
                if (best == null || candidate.quality > best.quality) best = candidate
            }
            if (best != null) break
        }
        if (best == null) best = all.firstOrNull { it.locale.language == short }
        voices[short] = best
        best?.let { Log.say("voice for $short: ${it.name} (${it.locale.toLanguageTag()})") }
        return best
    }

    /** English, Dutch or French; short text is taken to be in the user's language. */
    private fun guess(text: String): String {
        if (text.length < 16) return language
        val words = text.lowercase().split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }
        val scores = COMMON.mapValues { (_, common) -> words.count { it in common } }
        val top = scores.maxByOrNull { it.value } ?: return language
        if (top.value == 0 || scores.values.count { it == top.value } > 1) return language
        return top.key
    }

    // The engine's callbacks

    /** One utterance is over. */
    private fun ended(utterance: String, done: Boolean) {
        val index = jobs.indexOfFirst { it.utterance == utterance }
        if (index < 0) return  // stop() counted them already
        val job = jobs.removeAt(index)
        val more = jobs.any { it.id == job.id }
        // Not speaking any more is true before anyone is told it finished.
        if (jobs.isEmpty()) {
            speaking = false
            engineBusy = false
        }
        if (!more) onFinished?.invoke(job.id, done)
    }

    /** The engine went quiet without a word about the rest (it happens): what waited counts as said. */
    fun settle() {
        if (ready && tts.isSpeaking) return
        if (jobs.isEmpty() && !speaking) return
        val said = jobs.map { it.id }.distinct()
        jobs.clear()
        speaking = false
        engineBusy = false
        Log.say("speech: the voice went quiet without saying so; carrying on")
        for (id in said) onFinished?.invoke(id, true)
    }

    private companion object {
        /** The commonest short words of each language: enough to tell a sentence's language apart. */
        val COMMON = mapOf(
            "en" to setOf("the", "and", "is", "to", "of", "you", "it", "on", "for", "with", "this", "that", "wants", "agent", "run", "what", "should"),
            "nl" to setOf("de", "het", "een", "en", "is", "van", "op", "je", "niet", "dat", "wil", "voor", "met", "wat", "moet", "wordt"),
            "fr" to setOf("le", "la", "les", "et", "est", "un", "une", "des", "pour", "vous", "pas", "que", "avec", "veut", "faut"),
        )
    }
}
