package com.ultron.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.ultron.app.diag.DiagLog
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-256-GCM with a key that lives only in the Android Keystore (never leaves the phone's secure hardware/software). */
object KeystoreSealer : Sealer {
    private const val ALIAS = "ultron_data_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return gen.generateKey()
    }

    override fun seal(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return VaultFormat.wrap(c.iv, c.doFinal(plain))
    }

    override fun open(sealed: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, VaultFormat.iv(sealed))) }
        return c.doFinal(VaultFormat.body(sealed))
    }
}

/**
 * Feature 18: an encrypted private file. Old plain files are read once and re-written encrypted on the next save.
 * If a sealed file can't be opened, it is kept aside as "<name>.unreadable" (never silently overwritten).
 */
class PrivateFile(dir: File, private val name: String, private val codec: VaultCodec = VaultCodec(KeystoreSealer)) {
    private val file = File(dir, name)

    fun exists() = file.exists()

    fun read(): String? {
        if (!file.exists()) return null
        val text = codec.decode(file.readBytes())
        if (text == null) {
            DiagLog.add(DiagLog.Cat.SYSTEM, "$name: could not be decrypted; kept aside")
            file.renameTo(File(file.parentFile, "$name.unreadable"))
        }
        return text
    }

    fun write(text: String): Boolean = try {
        val tmp = File(file.parentFile, "$name.tmp")
        tmp.writeBytes(codec.encode(text))
        tmp.renameTo(file)
    } catch (e: Exception) {
        DiagLog.add(DiagLog.Cat.SYSTEM, "$name: save failed (${e.javaClass.simpleName})"); false
    }

    fun delete() = !file.exists() || file.delete()
}
