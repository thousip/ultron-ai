package com.ultron.app.character

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.media.FaceDetector
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import com.ultron.app.anim.Rig
import com.ultron.app.core.CharacterCard
import com.ultron.app.core.CharacterInfo
import com.ultron.app.core.CharacterLayers
import com.ultron.app.core.VectorStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Stores characters in ULTRON's PRIVATE app storage (filesDir/characters/<id>/).
 * Personal images never leave the phone and are not part of the app or the GitHub repo.
 * Every operation returns a real result message.
 */
class CharacterRepository(private val context: Context) {
    private val root = File(context.filesDir, "characters").apply { mkdirs() }

    val builtIns = VectorStyle.entries.map { CharacterInfo("builtin_${it.name.lowercase()}", it.title, it) }

    init { migrateFromM1() }

    /** M1 stored one image in filesDir/character/. Move it into the "My character" slot. */
    private fun migrateFromM1() {
        val old = File(context.filesDir, "character")
        val oldBase = File(old, "base.img")
        val mine = File(root, MINE)
        if (oldBase.exists() && !mine.exists()) {
            mine.mkdirs()
            oldBase.renameTo(File(mine, BASE))
            File(old, "eyes_closed.img").takeIf { it.exists() }?.renameTo(File(mine, EYES))
            File(mine, NAME).writeText("My character")
        }
        if (old.exists()) old.deleteRecursively()
    }

    fun info(id: String): CharacterInfo? =
        builtIns.firstOrNull { it.id == id } ?: File(root, id).takeIf { File(it, BASE).exists() }?.let {
            CharacterInfo(id, File(it, NAME).takeIf(File::exists)?.readText() ?: id)
        }

    suspend fun privateCards(): List<CharacterCard> = withContext(Dispatchers.IO) {
        (root.listFiles() ?: emptyArray())
            .filter { File(it, BASE).exists() }
            .sortedWith(compareBy({ it.name != MINE }, { it.lastModified() }))
            .map { dir ->
                CharacterCard(
                    CharacterInfo(dir.name, File(dir, NAME).takeIf(File::exists)?.readText() ?: dir.name),
                    decode(File(dir, BASE), 320)?.asImageBitmap(),
                )
            }
    }

    /** Copies a picked image into a private character slot. */
    suspend fun importImage(id: String, name: String, uri: Uri): String = withContext(Dispatchers.IO) {
        val dir = File(root, id).apply { mkdirs() }
        val tmp = File(dir, "$BASE.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext "Couldn't open that image."
            input.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            val size = sizeOf(tmp) ?: run { tmp.delete(); return@withContext "That file isn't an image ULTRON can read." }
            File(dir, BASE).delete()
            File(dir, EYES).delete() // an old blink layer wouldn't match a new image
            File(dir, RIG).delete()  // new image → its face points are found again
            if (!tmp.renameTo(File(dir, BASE))) return@withContext "Couldn't save the image."
            File(dir, NAME).writeText(name)
            "$name saved (${size.first}×${size.second})."
        } catch (e: Exception) {
            tmp.delete()
            "Couldn't save the image: ${e.message ?: "unknown error"}"
        }
    }

    /** Saves a generated bitmap (e.g. the toon filter result) as a new private character. */
    suspend fun saveBitmap(id: String, name: String, bmp: Bitmap): String = withContext(Dispatchers.IO) {
        try {
            val dir = File(root, id).apply { mkdirs() }
            File(dir, BASE).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            File(dir, RIG).delete()
            File(dir, NAME).writeText(name)
            if (sizeOf(File(dir, BASE)) == null) "Couldn't save $name." else "$name saved."
        } catch (e: Exception) {
            "Couldn't save $name: ${e.message ?: "unknown error"}"
        }
    }

    /** Optional blink layer: a transparent PNG the same size as the character image. */
    suspend fun importEyesLayer(id: String, uri: Uri): String = withContext(Dispatchers.IO) {
        val dir = File(root, id)
        val baseSize = sizeOf(File(dir, BASE)) ?: return@withContext "Choose an image character first."
        val tmp = File(dir, "$EYES.tmp")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext "Couldn't open that image."
            input.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            val size = sizeOf(tmp)
            if (size != baseSize) {
                tmp.delete()
                return@withContext "The eyes-closed layer must be ${baseSize.first}×${baseSize.second} " +
                    "(same as the character), but it is ${size?.let { "${it.first}×${it.second}" } ?: "unreadable"}."
            }
            File(dir, EYES).delete()
            if (tmp.renameTo(File(dir, EYES))) "Eyes-closed layer saved." else "Couldn't save the layer."
        } catch (e: Exception) {
            tmp.delete()
            "Couldn't save the layer: ${e.message ?: "unknown error"}"
        }
    }

    suspend fun delete(id: String): String = withContext(Dispatchers.IO) {
        val dir = File(root, id)
        dir.deleteRecursively()
        if (dir.exists()) "Couldn't delete that character." else "Character deleted from this phone."
    }

    suspend fun load(id: String): CharacterLayers? = withContext(Dispatchers.IO) {
        builtIns.firstOrNull { it.id == id }?.let { return@withContext CharacterLayers(vector = it.vector, id = id) }
        val dir = File(root, id)
        val base = decode(File(dir, BASE), 2048) ?: return@withContext null
        val rigFile = File(dir, RIG)
        val rig = Rig.parse(rigFile.takeIf(File::exists)?.readText()) ?: guessRig(base).also { rigFile.writeText(it.serialize()) }
        CharacterLayers(
            base = base.asImageBitmap(),
            baseIsCutout = base.hasAlpha(),
            eyesClosed = decode(File(dir, EYES), 2048)?.asImageBitmap(),
            rig = rig,
            id = id,
        )
    }

    /** Saves face/body points you placed in the Studio. Returns a verified result. */
    suspend fun saveRig(id: String, rig: Rig): String = withContext(Dispatchers.IO) {
        val dir = File(root, id)
        if (!File(dir, BASE).exists()) return@withContext "Only your own image characters have face points."
        File(dir, RIG).writeText(rig.serialize())
        if (Rig.parse(File(dir, RIG).readText()) == rig) "Face points saved." else "Couldn't save the face points."
    }

    /** Forgets edited points and finds them again automatically. */
    suspend fun resetRig(id: String): Rig? = withContext(Dispatchers.IO) {
        val dir = File(root, id)
        val base = decode(File(dir, BASE), 2048) ?: return@withContext null
        guessRig(base).also { File(dir, RIG).writeText(it.serialize()) }
    }

    /**
     * Finds starting face points, on the phone only:
     * 1. Android's built-in face detector (works best on realistic faces);
     * 2. for a cut-out (transparent background), the visible figure's outline;
     * 3. otherwise a standard standing-figure layout. You can drag the points in the Studio.
     */
    private fun guessRig(bmp: Bitmap): Rig {
        try {
            val scale = minOf(1f, 640f / bmp.width)
            var w = (bmp.width * scale).toInt()
            if (w % 2 == 1) w -= 1
            val h = (bmp.height * w / bmp.width.toFloat()).toInt()
            val small = Bitmap.createScaledBitmap(bmp, w, h, true).copy(Bitmap.Config.RGB_565, false)
            val faces = arrayOfNulls<FaceDetector.Face>(1)
            val found = FaceDetector(w, h, 1).findFaces(small, faces)
            small.recycle()
            val f = faces[0]
            if (found > 0 && f != null && f.confidence() >= 0.45f && f.eyesDistance() > w * 0.02f) {
                val mid = PointF().also { f.getMidPoint(it) }
                return Rig.fromFace(mid.x, mid.y, f.eyesDistance(), w, h)
            }
        } catch (e: Exception) {
            // fall through to the layout guess
        }
        if (bmp.hasAlpha()) {
            val small = Bitmap.createScaledBitmap(bmp, 128, maxOf(1, 128 * bmp.height / bmp.width), false)
            var l = small.width; var t = small.height; var r = -1; var b = -1
            for (y in 0 until small.height) for (x in 0 until small.width) {
                if ((small.getPixel(x, y) ushr 24) > 40) {
                    if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y
                }
            }
            val sw = small.width.toFloat(); val sh = small.height.toFloat()
            small.recycle()
            if (r > l && b > t) return Rig.guess(l / sw, t / sh, (r + 1) / sw, (b + 1) / sh, cutout = true)
        }
        return Rig.guess()
    }

    /** Reads a picked photo (for the toon filter) without saving it. */
    suspend fun readPhoto(uri: Uri, maxDim: Int): Bitmap? = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "photo.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } } ?: return@withContext null
            decode(tmp, maxDim)
        } catch (e: Exception) {
            null
        } finally {
            tmp.delete() // the original photo is not kept
        }
    }

    private fun sizeOf(f: File): Pair<Int, Int>? {
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    /** Decodes with down-sampling so large images don't use too much memory. */
    private fun decode(f: File, maxDim: Int): Bitmap? {
        val (w, h) = sizeOf(f) ?: return null
        var sample = 1
        while (maxOf(w, h) / sample > maxDim) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    companion object {
        const val MINE = "mine"
        private const val BASE = "base.img"
        private const val EYES = "eyes_closed.img"
        private const val NAME = "name.txt"
        private const val RIG = "rig.txt"
    }
}
