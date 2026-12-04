package com.ultron.app.character

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.min

/**
 * LOCAL comic/"toon" style filter. Runs fully on the phone, no AI, no internet.
 * Steps: smooth the photo → reduce colours to flat bands → boost colour → draw dark outlines on edges.
 * Honest note: this stylises a photo; it does NOT redraw you as a real anime character.
 */
object ToonFilter {
    fun apply(src: Bitmap, maxDim: Int = 1024): Bitmap {
        val scale = min(1f, maxDim.toFloat() / maxOf(src.width, src.height))
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        val small = if (scale < 1f) Bitmap.createScaledBitmap(src, w, h, true) else src.copy(Bitmap.Config.ARGB_8888, false)

        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val smooth = boxBlur(boxBlur(px, w, h, 3), w, h, 2)

        // Luminance for edge detection.
        val lum = IntArray(w * h) { i ->
            val c = smooth[i]
            (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }

        val out = IntArray(w * h)
        val hsv = FloatArray(3)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val c = smooth[i]
                // Flat colour bands + a little more saturation.
                Color.RGBToHSV(Color.red(c), Color.green(c), Color.blue(c), hsv)
                hsv[1] = (hsv[1] * 1.25f).coerceAtMost(1f)
                hsv[2] = (Math.round(hsv[2] * 6f) / 6f).coerceIn(0.05f, 1f)
                var color = Color.HSVToColor(hsv)
                // Sobel edge strength → dark outline.
                if (x in 1 until w - 1 && y in 1 until h - 1) {
                    val gx = -lum[i - w - 1] - 2 * lum[i - 1] - lum[i + w - 1] + lum[i - w + 1] + 2 * lum[i + 1] + lum[i + w + 1]
                    val gy = -lum[i - w - 1] - 2 * lum[i - w] - lum[i - w + 1] + lum[i + w - 1] + 2 * lum[i + w] + lum[i + w + 1]
                    if (abs(gx) + abs(gy) > 150) color = Color.rgb(Color.red(color) / 6, Color.green(color) / 6, Color.blue(color) / 6)
                }
                out[i] = color or (0xFF shl 24)
            }
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, w, 0, 0, w, h)
        if (small !== src) small.recycle()
        return result
    }

    /** Separable box blur using running sums (fast). */
    private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val tmp = IntArray(w * h)
        val dst = IntArray(w * h)
        pass(src, tmp, w, h, r, horizontal = true)
        pass(tmp, dst, w, h, r, horizontal = false)
        return dst
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (line in 0 until lines) {
            var sr = 0; var sg = 0; var sb = 0
            fun at(k: Int): Int {
                val kk = k.coerceIn(0, len - 1)
                return if (horizontal) src[line * w + kk] else src[kk * w + line]
            }
            for (k in -r..r) { val c = at(k); sr += Color.red(c); sg += Color.green(c); sb += Color.blue(c) }
            val n = 2 * r + 1
            for (k in 0 until len) {
                val idx = if (horizontal) line * w + k else k * w + line
                dst[idx] = Color.rgb(sr / n, sg / n, sb / n)
                val add = at(k + r + 1); val sub = at(k - r)
                sr += Color.red(add) - Color.red(sub); sg += Color.green(add) - Color.green(sub); sb += Color.blue(add) - Color.blue(sub)
            }
        }
    }
}
