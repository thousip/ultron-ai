package com.ultron.app.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RigTest {
    @Test fun saveAndLoadGiveTheSamePoints() {
        val r = Rig.guess().with(Rig.Point.EYE_L, 0.3f, 0.2f).withEyeSize(true, 0.6f)
        assertEquals(r, Rig.parse(r.serialize()))
        assertEquals("edited", Rig.parse(r.serialize())!!.source)
    }
    @Test fun oldFormatStillLoads() {
        val old = "0.5,0.2,0.08,0.4,0.22,0.45,0.22,0.41,0.26,0.51,0.31,0.48,0.69;default"
        val r = Rig.parse(old)!!
        assertEquals(1f, r.eyeLSize); assertEquals(1f, r.eyeRSize)
    }
    @Test fun brokenTextIsRejected() {
        assertNull(Rig.parse(null)); assertNull(Rig.parse("")); assertNull(Rig.parse("1,2,3")); assertNull(Rig.parse("a,b"))
    }
    @Test fun pointsStayInsideThePicture() {
        val r = Rig.guess().with(Rig.Point.HEAD, 1.7f, -0.4f)
        assertEquals(1f, r.headX); assertEquals(0f, r.headY)
    }
    @Test fun cutoutGuessUsesTheFigure() {
        val r = Rig.guess(0.2f, 0.1f, 0.8f, 0.95f, cutout = true)
        assertTrue(r.headY < 0.25f && r.headX in 0.45f..0.55f && r.hipY > r.neckY)
    }
}
