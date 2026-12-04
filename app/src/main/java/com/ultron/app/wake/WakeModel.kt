package com.ultron.app.wake

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Downloads (only when you tap Download) and checks the free offline Vosk model. Stored in ULTRON's private storage. */
class WakeModel(private val ctx: Context) {
    val dir: File get() = File(ctx.filesDir, "wake/model")
    /** Installed only if EVERY required model file exists and isn't empty (audit D2). */
    fun missing(): List<String> = WakeWord.missingFiles { File(dir, it).let { f -> f.isFile && f.length() > 0 } }
    fun ready() = missing().isEmpty()

    fun delete() { File(ctx.filesDir, "wake").deleteRecursively() }

    /** Returns null on success, or an honest error. [progress] gets 0..100. */
    suspend fun download(progress: (Int) -> Unit): String? = withContext(Dispatchers.IO) {
        val root = File(ctx.filesDir, "wake").apply { mkdirs() }
        val zip = File(root, "model.zip")
        val tmp = File(root, "tmp")
        try {
            val conn = URL(WakeWord.MODEL_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000; conn.readTimeout = 30_000
            if (conn.responseCode != 200) return@withContext "download failed (HTTP ${conn.responseCode})"
            val total = conn.contentLengthLong
            val md = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input -> zip.outputStream().use { out ->
                val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); md.update(buf, 0, n); done += n
                    if (total > 0) { val p = (done * 100 / total).toInt(); if (p != last) { last = p; progress(p) } }
                }
            } }
            conn.disconnect()
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            if (sha != WakeWord.MODEL_SHA256) return@withContext "the downloaded file didn't match the expected checksum, so it was deleted"
            tmp.deleteRecursively(); tmp.mkdirs()
            ZipInputStream(zip.inputStream().buffered()).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    val rel = WakeWord.safeEntry(e.name) ?: continue
                    val f = File(tmp, rel)
                    if (!f.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) continue
                    if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { zin.copyTo(it) } }
                }
            }
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) return@withContext "couldn't install the model"
            if (!ready()) return@withContext "the model files are incomplete"
            null
        } catch (e: Exception) {
            "download failed (${e.javaClass.simpleName}). Check the internet connection"
        } finally {
            zip.delete(); tmp.deleteRecursively()
        }
    }
}
