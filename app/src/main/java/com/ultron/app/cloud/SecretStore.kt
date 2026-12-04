package com.ultron.app.cloud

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
 * Decision D8: your API keys (Gemini, and optional backup providers) are typed in the app and stored ENCRYPTED on this phone only
 * (AES-256-GCM with a key that lives in the Android Keystore and never leaves it). Never in Git, the APK or logs.
 */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("ultron_secret", Context.MODE_PRIVATE)
    private val alias = "ultron_gemini_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build(),
        )
        return gen.generateKey()
    }

    /** [name] is the provider's secret name ("gemini", "groq", "openrouter"). */
    fun hasKey(name: String = "gemini") = prefs.contains(name)

    fun save(secret: String, name: String = "gemini"): Boolean = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ct = c.doFinal(secret.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)).commit()
    } catch (e: Exception) {
        false
    }

    fun load(name: String = "gemini"): String? = try {
        prefs.getString(name, null)?.let {
            val all = Base64.decode(it, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all, 0, 12)) }
            String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }

    fun delete(name: String = "gemini") {
        prefs.edit().remove(name).commit()
        if (prefs.all.isNotEmpty()) return   // other providers' keys still need the Keystore key
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
        } catch (_: Exception) {
        }
    }
}
