package com.ultron.app.anim

import com.ultron.app.core.CharacterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AnimationControllerTest {
    @Test fun helloMakesItWave() {
        val c = AnimationController(1)
        val clip = c.react(AnimContext(CharacterState.GREETING, ReplyCategory.GREETING), 1f)
        assertTrue(clip.gesture in setOf(Gesture.WAVE_HELLO, Gesture.WELCOMING))
        val p = c.pose(2f)
        assertTrue(p.hand != HandSign.NONE && p.handAlpha > 0.3f)
        assertTrue(p.mouth > 0.4f)
    }

    @Test fun neverRepeatsTheSameClipBackToBack() {
        val c = AnimationController(2)
        var last = ""
        repeat(40) { i ->
            val clip = c.react(AnimContext(CharacterState.HAPPY, ReplyCategory.JOKE), i * 3f)
            assertNotEquals(last, clip.id)
            last = clip.id
        }
    }

    @Test fun variesOverManyReactions() {
        val c = AnimationController(3)
        val seen = (0 until 30).map { c.react(AnimContext(CharacterState.SUPPORTIVE, ReplyCategory.SUPPORT), it * 3f).id }.toSet()
        assertTrue("only ${seen.size} different", seen.size >= 4)
    }

    @Test fun blinksRegularly() {
        val c = AnimationController(4)
        var minEye = 9f
        var t = 0f
        while (t < 10f) { c.tick(t); minEye = minOf(minEye, c.pose(t).eyeOpen); t += 1f / 60f }
        assertTrue("never blinked", minEye < 0.2f)
    }

    @Test fun switchingIsSmooth() {
        val c = AnimationController(5)
        c.react(AnimContext(CharacterState.HAPPY, ReplyCategory.JOKE), 0f)
        val before = c.pose(1.0f)
        c.react(AnimContext(CharacterState.ERROR, ReplyCategory.ACTION_FAILED), 1.0f)
        val after = c.pose(1.0f + 1f / 30f)
        assertTrue(abs(after.headTilt - before.headTilt) < 3f)
        assertTrue(abs(after.mouth - before.mouth) < 0.3f)
    }

    @Test fun keepsGesturingWhileSpeaking() {
        val c = AnimationController(6)
        c.speaking = true
        val first = c.react(AnimContext(CharacterState.EXPLAINING, ReplyCategory.INFO), 0f)
        var t = 0f
        while (t < first.duration() + 0.5f) { c.tick(t); t += 0.05f }
        assertNotEquals(first.id, c.clip.id)
    }

    @Test fun idleGetsVarietyAndLaterSleepy() {
        val c = AnimationController(7)
        c.react(AnimContext(CharacterState.IDLE), 0f)
        val ids = mutableSetOf<String>()
        var t = 0f
        while (t < 400f) { c.tick(t); ids += c.clip.id; t += 0.1f }
        assertTrue("idle never changed", ids.size >= 3)
        assertEquals(Expression.SLEEPY, c.clip.expression)
    }

    @Test fun intensityAndSpeedChangeTheMotion() {
        val clip = AnimationLibrary.get(Expression.HAPPY, Gesture.HEAD_TILT, Energy.NORMAL)
        val weak = AnimationController(8).apply { intensity = 0.5f; play(clip, 0f) }.pose(1f)
        val strong = AnimationController(8).apply { intensity = 1.5f; play(clip, 0f) }.pose(1f)
        assertTrue(abs(strong.headTilt) > abs(weak.headTilt) + 3f)
        val slow = AnimationController(9).apply { speed = 0.5f }
        val fast = AnimationController(9).apply { speed = 1.5f }
        assertTrue(fast.run { play(clip, 0f); clip.duration(speed) } < slow.run { play(clip, 0f); clip.duration(speed) })
    }
}
