package com.ultron.app.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

class VaultTest {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val sealer = object : Sealer {
        override fun seal(plain: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
            return VaultFormat.wrap(c.iv, c.doFinal(plain))
        }
        override fun open(sealed: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, VaultFormat.iv(sealed))) }
            return c.doFinal(VaultFormat.body(sealed))
        }
    }
    private val codec = VaultCodec(sealer)

    @Test fun roundTripAndNoPlaintext() {
        val text = """[{"text":"parking is level 3"}]"""
        val b = codec.encode(text)
        assertTrue(VaultFormat.isSealed(b))
        assertFalse(String(b, Charsets.ISO_8859_1).contains("parking"))
        assertEquals(text, codec.decode(b))
    }

    @Test fun oldPlainFilesStillRead() = assertEquals("[]", codec.decode("[]".toByteArray()))

    @Test fun tamperedDataIsRefused() {
        val b = codec.encode("hello")
        b[b.size - 1] = (b[b.size - 1].toInt() xor 1).toByte()
        assertNull(codec.decode(b))
    }
}
