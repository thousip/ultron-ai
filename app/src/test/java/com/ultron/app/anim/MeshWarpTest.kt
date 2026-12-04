package com.ultron.app.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class MeshWarpTest {
    private val w = 941f
    private val h = 1672f
    private val rig = Rig.guess()
    private val warp = MeshWarp(w, h, rig, cutout = false)
    private fun at(x: Float, y: Float, p: Pose, face: Boolean = true) = FloatArray(2).also { warp.deform(x, y, p, it, 0, face) }

    @Test fun restPoseChangesNothing() {
        val m = warp.bodyMesh(Pose(), 24, 42)
        var i = 0
        for (r in 0..42) for (c in 0..24) {
            assertEquals(w * c / 24, m[i], 0.01f); assertEquals(h * r / 42, m[i + 1], 0.01f); i += 2
        }
    }

    @Test fun blinkClosesTheEyeButNotTheBrow() {
        val ex = rig.eyeRX * w
        val ey = rig.eyeRY * h
        val er = warp.eyeRadius
        val top = at(ex, ey - 0.4f * er, Pose(eyeOpen = 0f))
        val bottom = at(ex, ey + 0.4f * er, Pose(eyeOpen = 0f))
        assertTrue("eye still open: ${bottom[1] - top[1]}", abs(bottom[1] - top[1]) < 1.0f)
        val brow = at(ex, ey - 2.0f * 0.45f * er, Pose(eyeOpen = 0f))
        assertTrue("brow moved ${brow[1] - (ey - 0.9f * er)}", abs(brow[1] - (ey - 2.0f * 0.45f * er)) < 1.0f)
    }

    @Test fun smileLiftsMouthCorners() {
        val r = rig.headR * h
        val corner = at(rig.mouthX * w + 0.16f * r, rig.mouthY * h, Pose(mouth = 1f))
        assertTrue(corner[1] < rig.mouthY * h - 0.03f * r)
    }

    /** Inside the head square the body motion is an exact rotation + shift, so the two grids line up. */
    @Test fun headSquareMovesRigidly() {
        val p = Pose(headTilt = 8f, headNod = 1f, headTurn = 0.7f, lean = 4f, bounce = 1f)
        val (l, t, r, b) = warp.patch.map { it.toFloat() }
        val a = at(l + 2, t + 2, p, false); val c = at(r - 2, b - 2, p, false); val mid = at((l + r) / 2, (t + b) / 2, p, false)
        assertEquals((a[0] + c[0]) / 2, mid[0], 0.05f)
        assertEquals((a[1] + c[1]) / 2, mid[1], 0.05f)
    }

    @Test fun headTiltLeavesFarBackgroundAlone() {
        val corner = at(20f, 20f, Pose(headTilt = 9f, headNod = 1f))
        assertEquals(20f, corner[0], 0.01f); assertEquals(20f, corner[1], 0.01f)
        val feet = at(w / 2, h - 5f, Pose(lean = 4f, bounce = 1.4f, headTilt = 9f))
        assertEquals(w / 2, feet[0], 0.01f)
    }

    /** No folding: for any pose in range, grid points keep their order (the picture never flips). */
    @Test fun neverFoldsForRandomPoses() {
        val rnd = Random(1)
        repeat(300) {
            val p = Pose(
                eyeOpen = rnd.nextFloat() * 1.25f, eyeSmile = rnd.nextFloat(), browY = rnd.nextFloat() * 2 - 1, browTilt = rnd.nextFloat() * 2 - 1,
                mouth = rnd.nextFloat() * 2 - 1, gazeX = rnd.nextFloat() * 2 - 1, gazeY = rnd.nextFloat() * 2 - 1,
                headTilt = rnd.nextFloat() * 26 - 13, headNod = rnd.nextFloat() * 2.6f - 1.3f, headTurn = rnd.nextFloat() * 2 - 1,
                lean = rnd.nextFloat() * 10 - 5, bounce = rnd.nextFloat() * 1.6f, shoulder = rnd.nextFloat() * 2.2f - 1.1f, breathe = rnd.nextFloat(),
            )
            val n = 36
            val m = warp.headMesh(p, n, n)
            for (row in 0..n) for (c in 0 until n) {
                val i = (row * (n + 1) + c) * 2
                assertTrue("x fold $p", m[i + 2] > m[i])
                assertTrue(m[i].isFinite() && m[i + 1].isFinite())
            }
            for (c in 0..n) for (row in 0 until n) {
                val i = (row * (n + 1) + c) * 2
                assertTrue("y fold $p", m[i + (n + 1) * 2 + 1] > m[i + 1] - 0.01f)
            }
        }
    }
}
