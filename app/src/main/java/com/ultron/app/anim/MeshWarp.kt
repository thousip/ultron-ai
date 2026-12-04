package com.ultron.app.anim

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Animates a flat character picture by bending a grid laid over it (2D mesh deformation).
 *
 * Two grids are drawn with the same [deform] function:
 *  1. a coarse BODY grid over the whole picture (head tilt/nod, shoulders, breathing, lean, bounce);
 *  2. a dense HEAD grid over a square around the head (blinking, brows, mouth corners, gaze),
 *     drawn on top. Face effects fade to zero before the edge of the head square, and inside the
 *     square the body motion is a pure rotation + shift, so both grids line up with no seam.
 *
 * Every movement is small and local, so the character's face, clothes and proportions stay the same.
 * Pure Kotlin (no Android), so it is unit-tested on every build.
 */
class MeshWarp(val w: Float, val h: Float, val rig: Rig, val cutout: Boolean) {
    val r = rig.headR * h
    private val hx = rig.headX * w
    private val hy = rig.headY * h
    private val eyes = floatArrayOf(rig.eyeLX * w, rig.eyeLY * h, rig.eyeRX * w, rig.eyeRY * h)
    private val eyeMidX = (eyes[0] + eyes[2]) / 2
    private val eyeDist = sqrt((eyes[2] - eyes[0]).let { it * it } + (eyes[3] - eyes[1]).let { it * it })
    private val erx = (0.45f * eyeDist).coerceIn(0.10f * r, 0.22f * r)
    private val ery = 0.45f * erx
    private val eyeSize = floatArrayOf(rig.eyeLSize, rig.eyeRSize)
    private val mx = rig.mouthX * w
    private val my = rig.mouthY * h
    private val nx = rig.neckX * w
    private val ny = rig.neckY * h
    private val px = rig.hipX * w
    private val py = max(rig.hipY * h, hy + 2.5f * r)
    /** Body motion is full strength above this line (covers the whole head square). */
    private val top = max(ny, hy + HEAD_BOX * r)
    private val faceX = (eyeMidX + mx) / 2
    private val faceY = ((eyes[1] + eyes[3]) / 2 + my) / 2
    /** Full pictures (with a background) lean less, because the background would bend too. */
    private val leanScale = if (cutout) 1f else 0.5f

    /** The head square (pixels): left, top, right, bottom, clamped to the picture. */
    val patch: IntArray = intArrayOf(
        (hx - PATCH * r).toInt().coerceIn(0, w.toInt() - 2),
        (hy - PATCH * r).toInt().coerceIn(0, h.toInt() - 2),
        (hx + PATCH * r).toInt().coerceIn(2, w.toInt()),
        (hy + PATCH * r).toInt().coerceIn(2, h.toInt()),
    )

    /** Where a picture point (x, y) goes for pose [p]. Writes x, y into [out] at [i]. */
    fun deform(x: Float, y: Float, p: Pose, out: FloatArray, i: Int, face: Boolean = true) {
        var ax = x
        var ay = y
        // 1. Face (small local changes around eyes, brows and mouth corners).
        if (face) {
            for (k in 0..1) {
                val ex = eyes[k * 2]
                val ey = eyes[k * 2 + 1]
                val inner = if (ex < eyeMidX) 1f else -1f // direction toward the other eye
                val erx = this.erx * eyeSize[k]
                val ery = this.ery * eyeSize[k]
                // Eye: squash toward the lid line to blink / widen, raise the lower lid to smile, slide the iris to look.
                val ux = (x - ex) / (erx * 1.5f)
                val uy = (y - ey) / (ery * 1.7f)
                val d = sqrt(ux * ux + uy * uy)
                if (d < 1f) {
                    val wv = 1f - smoothstep(0.5f, 1f, d)
                    val lid = ey + 0.25f * ery
                    ay += (lid - y) * (1f - p.eyeOpen) * wv
                    // Smiling eyes and gaze fade out as the eye closes (a closed eye can't look anywhere),
                    // which also keeps the grid from folding over itself.
                    val open = p.eyeOpen.coerceIn(0f, 1f)
                    ay -= p.eyeSmile * 0.55f * ery * wv * open * smoothstep(ey - 0.6f * ery, ey + 0.2f * ery, y)
                    val core = (1f - d * 1.6f).coerceAtLeast(0f) * open
                    ax += p.gazeX * 0.22f * erx * core
                    ay += p.gazeY * 0.18f * ery * core
                }
                // Brow: above the eye. browY lifts both; browTilt moves the inner end down (angry) or up (worried).
                val by = ey - 2.0f * ery
                val bx = (x - ex) / (erx * 1.6f)
                val bv = (y - by) / (ery * 1.5f)
                val bd = bx * bx + bv * bv
                if (bd < 1f) {
                    val wb = (1f - bd) * (1f - bd)
                    val innerness = ((x - ex) * inner / erx).coerceIn(-1f, 1f)
                    ay += (-p.browY * 0.5f * ery + p.browTilt * 0.35f * ery * innerness) * wb
                }
            }
            // Mouth corners: up for a smile, down for a frown. (Shape only, it never "talks".)
            for (side in intArrayOf(-1, 1)) {
                val cx = mx + side * 0.16f * r
                val u = ((x - cx) / (0.12f * r)).let { it * it } + ((y - my) / (0.10f * r)).let { it * it }
                if (u < 1f) ay -= p.mouth * 0.045f * r * (1f - u) * (1f - u)
            }
            // Turning: the face slides a little more than the head outline (parallax).
            val fu = ((x - faceX) / (0.75f * r)).let { it * it } + ((y - faceY) / (0.75f * r)).let { it * it }
            if (fu < 1f) ax += p.headTurn * 0.06f * r * (1f - fu) * (1f - fu)
        }
        // 2. Head: tilt around the neck, nod and turn. Full strength inside the head square.
        val hd = max(abs(x - hx), abs(y - hy)) / (HEAD_BOX * r)
        val hw = if (hd <= 1f) 1f else 1f - smoothstep(1f, 1.55f, hd)
        if (hw > 0f) {
            rotate(ax, ay, nx, ny, p.headTilt * hw).let { (rx, ry) -> ax = rx; ay = ry }
            ax += p.headTurn * 0.08f * r * hw
            ay += p.headNod * 0.12f * r * hw
        }
        // 3. Shoulders and breathing (below the head square only).
        if (y > top) {
            val v = (y - (top + 0.5f * r)) / (0.8f * r)
            if (v * v < 1f) {
                val ws = (1f - v * v) * (1f - v * v) * smoothstep(top, top + 0.25f * r, y) *
                    (1f - smoothstep(3f * r, 3.6f * r, abs(x - nx)))
                ay -= p.shoulder * 0.12f * r * ws
            }
            val cx = nx
            val cy = top + 1.1f * r
            val u2 = ((x - cx) * (x - cx) + (y - cy) * (y - cy)) / (1.1f * r * 1.1f * r)
            if (u2 < 1f) {
                val wb = (1f - u2) * (1f - u2)
                ax += (x - cx) * 0.025f * p.breathe * wb
                ay += (y - cy) * 0.02f * p.breathe * wb - 0.02f * r * p.breathe * wb
            }
        }
        // 4. Whole upper body: lean around the hips and bounce. Full strength above [top].
        val lw = 1f - smoothstep(top, py, y)
        val hz = 1f - smoothstep(2.6f * r, 3.4f * r, abs(x - nx))
        val bw = lw * hz
        if (bw > 0f) {
            rotate(ax, ay, px, py, p.lean * leanScale * bw).let { (rx, ry) -> ax = rx; ay = ry }
            ay -= p.bounce * 0.1f * r * bw
        }
        out[i] = ax
        out[i + 1] = ay
    }

    /** Grid over the whole picture: (cols+1)×(rows+1) points, x/y pairs. */
    fun bodyMesh(p: Pose, cols: Int, rows: Int, out: FloatArray = FloatArray((cols + 1) * (rows + 1) * 2)): FloatArray {
        var i = 0
        for (row in 0..rows) {
            val y = h * row / rows
            for (c in 0..cols) {
                deform(w * c / cols, y, p, out, i)
                i += 2
            }
        }
        return out
    }

    /** Dense grid over the head square, in picture coordinates. */
    fun headMesh(p: Pose, cols: Int, rows: Int, out: FloatArray = FloatArray((cols + 1) * (rows + 1) * 2)): FloatArray {
        val (l, t, rr, b) = patch.let { listOf(it[0].toFloat(), it[1].toFloat(), it[2].toFloat(), it[3].toFloat()) }
        var i = 0
        for (row in 0..rows) {
            val y = t + (b - t) * row / rows
            for (c in 0..cols) {
                deform(l + (rr - l) * c / cols, y, p, out, i)
                i += 2
            }
        }
        return out
    }

    /** Where a landmark ends up (for symbols and gesture signs). */
    fun point(x: Float, y: Float, p: Pose): Pair<Float, Float> {
        val o = FloatArray(2)
        deform(x, y, p, o, 0, face = false)
        return o[0] to o[1]
    }

    fun headCenter(p: Pose) = point(hx, hy, p)
    fun neck(p: Pose) = point(nx, ny, p)
    fun eye(k: Int, p: Pose) = point(eyes[k * 2], eyes[k * 2 + 1], p)
    val eyeRadius get() = erx

    companion object {
        const val PATCH = 1.25f
        const val HEAD_BOX = 1.3f

        fun rotate(x: Float, y: Float, cx: Float, cy: Float, deg: Float): Pair<Float, Float> {
            if (deg == 0f) return x to y
            val a = deg * PI.toFloat() / 180f
            val c = cos(a)
            val s = sin(a)
            val dx = x - cx
            val dy = y - cy
            return (cx + dx * c - dy * s) to (cy + dx * s + dy * c)
        }
    }
}
