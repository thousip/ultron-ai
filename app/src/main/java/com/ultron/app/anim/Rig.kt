package com.ultron.app.anim

/**
 * Face/body points on a character image, as fractions of the image (0..1).
 * headR is the head radius as a fraction of the image HEIGHT.
 * These points let ULTRON animate a flat picture: blink the eyes, raise the brows,
 * curve the mouth corners, tilt/nod the head and move the shoulders and body.
 */
data class Rig(
    val headX: Float, val headY: Float, val headR: Float,
    val eyeLX: Float, val eyeLY: Float,
    val eyeRX: Float, val eyeRY: Float,
    val mouthX: Float, val mouthY: Float,
    val neckX: Float, val neckY: Float,
    val hipX: Float, val hipY: Float,
    /** Eye sizes (1 = normal). A far eye in a side view is small, so its blink area must be small too. */
    val eyeLSize: Float = 1f, val eyeRSize: Float = 1f,
    /** How the points were found: "default", "detected" (Android face detector) or "edited" (by you). */
    val source: String = "default",
) {
    fun serialize(): String = listOf(headX, headY, headR, eyeLX, eyeLY, eyeRX, eyeRY, mouthX, mouthY, neckX, neckY, hipX, hipY, eyeLSize, eyeRSize)
        .joinToString(",") + ";" + source

    /** A point the user can drag in the Studio. */
    enum class Point(val label: String) { HEAD("Head"), EYE_L("Eye (left)"), EYE_R("Eye (right)"), MOUTH("Mouth"), NECK("Neck"), HIP("Hips") }

    fun get(p: Point): Pair<Float, Float> = when (p) {
        Point.HEAD -> headX to headY
        Point.EYE_L -> eyeLX to eyeLY
        Point.EYE_R -> eyeRX to eyeRY
        Point.MOUTH -> mouthX to mouthY
        Point.NECK -> neckX to neckY
        Point.HIP -> hipX to hipY
    }

    fun with(p: Point, x: Float, y: Float): Rig {
        val cx = x.coerceIn(0f, 1f)
        val cy = y.coerceIn(0f, 1f)
        return when (p) {
            Point.HEAD -> copy(headX = cx, headY = cy)
            Point.EYE_L -> copy(eyeLX = cx, eyeLY = cy)
            Point.EYE_R -> copy(eyeRX = cx, eyeRY = cy)
            Point.MOUTH -> copy(mouthX = cx, mouthY = cy)
            Point.NECK -> copy(neckX = cx, neckY = cy)
            Point.HIP -> copy(hipX = cx, hipY = cy)
        }.copy(source = "edited")
    }

    fun withEyeSize(left: Boolean, s: Float) =
        (if (left) copy(eyeLSize = s.coerceIn(0.3f, 1.8f)) else copy(eyeRSize = s.coerceIn(0.3f, 1.8f))).copy(source = "edited")

    fun withHeadSize(r: Float) = copy(headR = r.coerceIn(0.02f, 0.3f), source = "edited")

    companion object {
        fun parse(s: String?): Rig? = try {
            val (nums, src) = s!!.trim().split(";").let { it[0] to it.getOrElse(1) { "default" } }
            val v = nums.split(",").map { it.toFloat() }
            require((v.size == 13 || v.size == 15) && v.all { it.isFinite() })
            Rig(
                v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11], v[12],
                v.getOrElse(13) { 1f }, v.getOrElse(14) { 1f }, src,
            )
        } catch (e: Exception) {
            null
        }

        /**
         * Starting guess for an image when no face was detected.
         * For a full picture: a standing figure in the middle (matches the ULTRON reference layout).
         * For a cut-out: uses the visible figure's bounding box (fractions of the image).
         */
        fun guess(boxL: Float = 0f, boxT: Float = 0f, boxR: Float = 1f, boxB: Float = 1f, cutout: Boolean = false): Rig {
            if (!cutout) return Rig(
                0.500f, 0.215f, 0.078f, 0.396f, 0.222f, 0.454f, 0.218f, 0.414f, 0.256f, 0.510f, 0.311f, 0.480f, 0.688f,
                eyeLSize = 0.55f, eyeRSize = 1f,
            )
            val h = boxB - boxT
            val cx = (boxL + boxR) / 2
            val r = 0.075f * h
            val hy = boxT + r * 1.15f
            return Rig(
                cx, hy, r, cx - 0.35f * r * 0.6f, hy + 0.05f * r, cx + 0.35f * r * 0.6f, hy + 0.05f * r,
                cx, hy + 0.55f * r, cx, hy + 1.3f * r, cx, boxT + h * 0.55f,
            )
        }

        /**
         * Builds a rig from Android's face detector result (eye midpoint and eye distance, in pixels).
         * [aspect] = image height / width.
         */
        fun fromFace(midX: Float, midY: Float, eyeDist: Float, w: Int, h: Int): Rig {
            val fx = { px: Float -> (px / w).coerceIn(0f, 1f) }
            val fy = { py: Float -> (py / h).coerceIn(0f, 1f) }
            val r = eyeDist * 1.3f
            return Rig(
                fx(midX), fy(midY + 0.2f * eyeDist), r / h,
                fx(midX - eyeDist / 2), fy(midY), fx(midX + eyeDist / 2), fy(midY),
                fx(midX), fy(midY + 1.0f * eyeDist), fx(midX), fy(midY + 2.0f * eyeDist),
                fx(midX), fy(midY + 2.0f * eyeDist + 4.5f * r),
                source = "detected",
            )
        }
    }
}
