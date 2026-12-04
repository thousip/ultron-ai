package com.ultron.app.character

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import com.ultron.app.core.CharacterLayers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The images that make up the character. Layers must be the same size as the base image. */
enum class Layer(val file: String, val label: String) {
    BASE("base.img", "Character image"),
    EYES_CLOSED("eyes_closed.img", "Eyes-closed layer"),
    MOUTH_OPEN("mouth_open.img", "Mouth-open layer"),
}

/**
 * Stores the character images in ULTRON's PRIVATE app storage.
 * They are never uploaded anywhere and are deleted if the app is uninstalled.
 * Every import returns a real result message (success or the exact reason it failed).
 */
class CharacterRepository(private val context: Context) {
    private val dir = File(context.filesDir, "character").apply { mkdirs() }

    private fun fileOf(layer: Layer) = File(dir, layer.file)

    suspend fun import(layer: Layer, uri: Uri): String = withContext(Dispatchers.IO) {
        val tmp = File(dir, layer.file + ".tmp")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext "Couldn't open that image."
            input.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }

            val size = sizeOf(tmp)
            if (size == null) {
                tmp.delete()
                return@withContext "That file isn't an image ULTRON can read."
            }
            if (layer != Layer.BASE) {
                val baseSize = sizeOf(fileOf(Layer.BASE))
                if (baseSize == null) {
                    tmp.delete()
                    return@withContext "Choose the main character image first."
                }
                if (baseSize != size) {
                    tmp.delete()
                    return@withContext "${layer.label} must be the same size as the character " +
                        "(${baseSize.first}×${baseSize.second}), but it is ${size.first}×${size.second}."
                }
            }
            val target = fileOf(layer)
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return@withContext "Couldn't save the image."
            }
            "${layer.label} saved (${size.first}×${size.second})."
        } catch (e: Exception) {
            tmp.delete()
            "Couldn't save the image: ${e.message ?: "unknown error"}"
        }
    }

    /** Removes one layer. Removing the base removes every layer. */
    fun remove(layer: Layer): String {
        val targets = if (layer == Layer.BASE) Layer.entries else listOf(layer)
        targets.forEach { fileOf(it).delete() }
        val gone = targets.none { fileOf(it).exists() }
        return if (gone) "${layer.label} removed." else "Couldn't remove ${layer.label}."
    }

    suspend fun load(): CharacterLayers = withContext(Dispatchers.IO) {
        val base = decode(fileOf(Layer.BASE))
        CharacterLayers(
            base = base?.asImageBitmap(),
            baseIsCutout = base?.hasAlpha() == true,
            eyesClosed = if (base != null) decode(fileOf(Layer.EYES_CLOSED))?.asImageBitmap() else null,
            mouthOpen = if (base != null) decode(fileOf(Layer.MOUTH_OPEN))?.asImageBitmap() else null,
        )
    }

    private fun sizeOf(f: File): Pair<Int, Int>? {
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outWidth to o.outHeight else null
    }

    /** Decodes with down-sampling so large images don't use too much memory. */
    private fun decode(f: File): Bitmap? {
        val (w, h) = sizeOf(f) ?: return null
        var sample = 1
        while (maxOf(w, h) / sample > 2048) sample *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
