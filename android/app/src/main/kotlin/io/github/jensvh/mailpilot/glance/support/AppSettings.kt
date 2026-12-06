package io.github.jensvh.mailpilot.glance.support

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit
import java.util.Locale

/** What can be chosen in Settings. Nothing secret here: keys live in the Vault. `store` null: kept in memory only
 *  (the demo). Every value is Compose state, so the screens follow it. */
class AppSettings(private val store: SharedPreferences?) {

    private val languageState = mutableStateOf(store?.getString("language", null) ?: "auto")
    private val speechRateState = mutableStateOf(store?.getFloat("speechRate", 1f)?.toDouble() ?: 1.0)
    private val useLensState = mutableStateOf(store?.getBoolean("useLens", true) ?: true)
    private val readCardsState = mutableStateOf(store?.getBoolean("readCards", true) ?: true)
    private val bargeInState = mutableStateOf(store?.getBoolean("bargeIn", false) ?: false)
    private val listenSecondsState = mutableStateOf(store?.getInt("listenSeconds", 8) ?: 8)

    /** "auto" (the phone's language), "en" or "nl". */
    var language: String
        get() = languageState.value
        set(value) { languageState.value = value; store?.edit { putString("language", value) } }

    /** How fast it talks: 1 is the phone's normal speed. */
    var speechRate: Double
        get() = speechRateState.value
        set(value) { speechRateState.value = value; store?.edit { putFloat("speechRate", value.toFloat()) } }

    /** Show cards on the glasses. Off: the phone alone, its voice and its own screen. */
    var useLens: Boolean
        get() = useLensState.value
        set(value) { useLensState.value = value; store?.edit { putBoolean("useLens", value) } }

    /** Read a new card out loud. Off: a short sound only; "why" still reads it. */
    var readCards: Boolean
        get() = readCardsState.value
        set(value) { readCardsState.value = value; store?.edit { putBoolean("readCards", value) } }

    /** Keep listening while it speaks, so you can answer over it. Only when the microphone doesn't pick up the
     *  glasses' own speakers. */
    var bargeIn: Boolean
        get() = bargeInState.value
        set(value) { bargeInState.value = value; store?.edit { putBoolean("bargeIn", value) } }

    /** How long the microphone stays open for an answer after a card came. */
    var listenSeconds: Int
        get() = listenSecondsState.value
        set(value) { listenSecondsState.value = value; store?.edit { putInt("listenSeconds", value) } }

    /** "en" or "nl": the chosen language, or the phone's when it is one of the two. */
    val spokenLanguage: String
        get() {
            if (language == "en" || language == "nl") return language
            val phone = Locale.getDefault().language.lowercase()
            return if (phone.startsWith("nl")) "nl" else "en"
        }
}
