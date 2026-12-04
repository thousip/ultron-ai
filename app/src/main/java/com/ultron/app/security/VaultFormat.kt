package com.ultron.app.security

/** File format for ULTRON's encrypted private files (Feature 18): "UV1" + 12-byte IV + AES-GCM ciphertext. Pure, unit-tested. */
object VaultFormat {
    val MAGIC = byteArrayOf('U'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
    const val IV = 12

    fun isSealed(b: ByteArray) = b.size > MAGIC.size + IV && b.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)
    fun wrap(iv: ByteArray, ct: ByteArray): ByteArray { require(iv.size == IV); return MAGIC + iv + ct }
    fun iv(b: ByteArray) = b.copyOfRange(MAGIC.size, MAGIC.size + IV)
    fun body(b: ByteArray) = b.copyOfRange(MAGIC.size + IV, b.size)
}

/** Encrypt/decrypt with some key. On the phone: the Android Keystore; in unit tests: a software key. */
interface Sealer {
    fun seal(plain: ByteArray): ByteArray
    /** Throws if the data was changed or the key is gone. */
    fun open(sealed: ByteArray): ByteArray
}

/** Reads old plain files (migration) and writes everything sealed. Pure logic around a [Sealer]. */
class VaultCodec(private val sealer: Sealer) {
    /** Returns null if the file is sealed but cannot be opened (key lost / data damaged). */
    fun decode(bytes: ByteArray): String? =
        if (!VaultFormat.isSealed(bytes)) bytes.toString(Charsets.UTF_8)
        else try { sealer.open(bytes).toString(Charsets.UTF_8) } catch (_: Exception) { null }

    fun encode(text: String): ByteArray = sealer.seal(text.toByteArray(Charsets.UTF_8))
}
