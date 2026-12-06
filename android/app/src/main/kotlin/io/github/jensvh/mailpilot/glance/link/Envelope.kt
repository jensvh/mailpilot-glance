package io.github.jensvh.mailpilot.glance.link

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** Which way a message travels. Each way has a key of its own, so a message can't be turned around. */
enum class LensDirection(val word: String) {
    /** From the phone to MailPilot. */
    Up("up"),
    /** From MailPilot to the phone. */
    Down("down"),
}

/**
 * Seals what the phone and MailPilot say to each other, so the relay between them only ever carries
 * ciphertext. The same scheme as MailPilot's `LensEnvelope`:
 *
 * - AES-256-GCM with a random 12-byte nonce; the body is base64 of nonce, ciphertext and tag.
 * - One key per direction, derived with HKDF-SHA256 (no salt) from the key the phone got when it was
 *   paired: info "mailpilot-lens up" / "mailpilot-lens down".
 * - The device, the direction and the time are bound in as "lens|1|<device>|<up|down>|<time>".
 *
 * What goes through the relay: {"v":1,"d":"<device>","n":<time in ms>,"b":"<base64>"}.
 */
class LensEnvelope private constructor(val device: String, private val up: ByteArray, private val down: ByteArray) {

    /** The message, sealed, as the object that goes through the relay. */
    fun seal(direction: LensDirection, message: String, at: Long): JsonObject? = runCatching {
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key(direction), "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(bound(direction, at))
        val sealed = cipher.doFinal(message.toByteArray(Charsets.UTF_8))
        JsonObject(
            linkedMapOf(
                "v" to JsonPrimitive(LensWire.VERSION),
                "d" to JsonPrimitive(device),
                "n" to JsonPrimitive(at),
                "b" to JsonPrimitive(Base64.getEncoder().encodeToString(nonce + sealed)),
            )
        )
    }.getOrNull()

    /** The message inside and when it was sealed; null when it isn't ours, was changed, or can't be read. */
    fun open(direction: LensDirection, sealed: JsonElement): Opened? = runCatching {
        val obj = sealed.jsonObject
        val v = (obj["v"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
        if (v != LensWire.VERSION.toLong()) return null
        val d = (obj["d"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (d != device) return null
        val at = (obj["n"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
        val text = (obj["b"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val body = Base64.getDecoder().decode(text)
        if (body.size < NONCE_BYTES + TAG_BITS / 8) return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, SecretKeySpec(key(direction), "AES"),
            GCMParameterSpec(TAG_BITS, body, 0, NONCE_BYTES),
        )
        cipher.updateAAD(bound(direction, at))
        val plain = cipher.doFinal(body, NONCE_BYTES, body.size - NONCE_BYTES)
        Opened(String(plain, Charsets.UTF_8), at)
    }.getOrNull()

    /** The same, from the JSON text of a sealed message. */
    fun open(direction: LensDirection, json: String): Opened? =
        runCatching { LensWire.json.parseToJsonElement(json) }.getOrNull()?.let { open(direction, it) }

    data class Opened(val message: String, val at: Long)

    private fun key(direction: LensDirection) = if (direction == LensDirection.Up) up else down

    private fun bound(direction: LensDirection, at: Long): ByteArray =
        "lens|${LensWire.VERSION}|$device|${direction.word}|$at".toByteArray(Charsets.UTF_8)

    companion object {
        const val KEY_BYTES = 32
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
        private val random = SecureRandom()

        fun of(device: String, key: ByteArray): LensEnvelope? {
            if (key.size != KEY_BYTES) return null
            return LensEnvelope(device, hkdf(key, "mailpilot-lens up"), hkdf(key, "mailpilot-lens down"))
        }

        /** HKDF-SHA256 (RFC 5869) with no salt, so a salt of zeros, and 32 bytes out: one expand block. */
        internal fun hkdf(secret: ByteArray, info: String): ByteArray {
            val extract = Mac.getInstance("HmacSHA256")
            extract.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
            val prk = extract.doFinal(secret)
            val expand = Mac.getInstance("HmacSHA256")
            expand.init(SecretKeySpec(prk, "HmacSHA256"))
            expand.update(info.toByteArray(Charsets.UTF_8))
            expand.update(1)
            return expand.doFinal().copyOf(KEY_BYTES)
        }
    }
}

/**
 * The time a sender puts on its messages, and the check the receiver does on it: every message is newer
 * than the last one from that sender and not from long ago, so one that was recorded can't be played
 * again later.
 */
class LensClock(private val now: () -> Long = { System.currentTimeMillis() }) {
    private var sent = 0L
    private var seen = 0L

    /** The time for the next message: now, or just after the last one. */
    @Synchronized
    fun next(): Long {
        sent = max(sent + 1, now())
        return sent
    }

    /** True for a message that is newer than the last one taken and close enough to now. */
    fun accept(at: Long): Boolean {
        val current = now()
        synchronized(this) {
            if (at <= seen || abs(current - at) > WINDOW_MS) return false
            seen = at
            return true
        }
    }

    companion object {
        /** How far a message's time may be from now: two clocks are never quite the same. */
        const val WINDOW_MS = 5L * 60 * 1000
    }
}
