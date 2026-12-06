package io.github.jensvh.mailpilot.glance.link

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the pairing's secrets live: this phone's id and key, the relay address, the speech server and the
 *  notification topic. The iPhone app's Keychain. */
interface Vault {
    fun read(name: String): String?
    fun write(name: String, value: String)
    fun delete(name: String)
}

/**
 * The vault on Android: a private preferences file whose values are sealed with an AES key that lives in the
 * Android Keystore and never leaves it, so a copy of the app's files reveals nothing. The key is this device's only
 * (not backed up, as the iPhone's "this device only").
 */
class KeystoreVault(context: Context) : Vault {
    private val prefs: SharedPreferences = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
            }
            .generateKey()
    }

    override fun read(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return runCatching {
            val body = Base64.getDecoder().decode(stored)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, body, 0, 12))
            String(cipher.doFinal(body, 12, body.size - 12), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun write(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit(commit = true) { putString(name, Base64.getEncoder().encodeToString(sealed)) }
    }

    override fun delete(name: String) {
        prefs.edit(commit = true) { remove(name) }
    }

    private companion object {
        const val ALIAS = "io.github.jensvh.mailpilot.glance.vault"
    }
}

/** A vault in memory: for the tests. */
class MemoryVault : Vault {
    private val values = HashMap<String, String>()
    override fun read(name: String) = values[name]
    override fun write(name: String, value: String) { values[name] = value }
    override fun delete(name: String) { values.remove(name) }
}
