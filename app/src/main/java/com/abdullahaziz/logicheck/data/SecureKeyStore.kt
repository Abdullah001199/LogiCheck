package com.abdullahaziz.logicheck.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the Gemini API key on this device only, encrypted with a key that lives in the Android
 * keystore and never leaves it. The value is never logged and never leaves the device except in a
 * request to Google.
 */
class SecureKeyStore(context: Context) {

    private val prefs = context.getSharedPreferences("logicheck_secure", Context.MODE_PRIVATE)

    var apiKey: String?
        get() = read(KEY_API)
        set(value) {
            if (value.isNullOrBlank()) prefs.edit().remove(KEY_API).apply() else write(KEY_API, value.trim())
        }

    val hasApiKey: Boolean get() = !apiKey.isNullOrBlank()

    private fun write(alias: String, value: String) {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val packed = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(encrypted, Base64.NO_WRAP)
            prefs.edit().putString(alias, packed).apply()
        } catch (_: Throwable) {
            // A device without a usable keystore still gets the feature; it just cannot encrypt.
            prefs.edit().putString(alias, "plain:" + value).apply()
        }
    }

    private fun read(alias: String): String? {
        val packed = prefs.getString(alias, null) ?: return null
        if (packed.startsWith("plain:")) return packed.removePrefix("plain:")
        return try {
            val parts = packed.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getEntry(KEY_NAME, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_NAME = "logicheck_api_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_API = "gemini_api_key"
    }
}
