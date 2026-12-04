package com.ultron.app.anim

import com.ultron.app.core.CharacterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.round

class AnimationLibraryTest {
    private val sampleTimes = listOf(0.15f, 0.4f, 0.75f, 1.1f, 1.5f, 2.0f, 2.6f)

    private fun fingerprint(c: AnimClip): List<Float> =
        sampleTimes.flatMap { t -> c.poseAt(t).signature() }.map { round(it * 10000f) / 10000f }

    @Test fun hasAtLeast1000Animations() {
        println("Animation library size: ${AnimationLibrary.all.size}")
        assertTrue("only ${AnimationLibrary.all.size}", AnimationLibrary.all.size >= 1000)
    }

    @Test fun idsAreUnique() = assertEquals(AnimationLibrary.all.size, AnimationLibrary.all.map { it.id }.toSet().size)

    /** Every clip must produce different poses over time: no two names for the same animation. */
    @Test fun everyAnimationIsGenuinelyDistinct() {
        val prints = AnimationLibrary.all.groupBy { fingerprint(it) }
        val dupes = prints.values.filter { it.size > 1 }.map { g -> g.joinToString { it.id } }
        println("Distinct pose sequences: ${prints.size} of ${AnimationLibrary.all.size}")
        assertTrue("identical animations: ${dupes.take(5)}", dupes.isEmpty())
    }

    @Test fun twentyExpressionsAndTwentyGesturesAreAllDifferent() {
        assertEquals(20, Expression.entries.size)
        assertEquals(20, Gesture.entries.size)
        assertEquals(20, Expression.entries.map { it.face().signature() }.toSet().size)
        assertEquals(20, Gesture.entries.map { g -> sampleTimes.flatMap { g.body(it, 1f).signature() } }.toSet().size)
    }

    @Test fun gesturesSettleBackToRest() {
        Gesture.entries.forEach { g ->
            val end = g.body(g.duration, 1.4f)
            assertTrue("$g hand still visible", end.handAlpha < 0.01f)
            assertTrue("$g still tilted ${end.headTilt}", kotlin.math.abs(end.headTilt) < 0.05f)
            assertTrue("$g still bouncing", kotlin.math.abs(end.bounce) < 0.01f)
        }
    }

    @Test fun posesAreFiniteEverywhere() {
        AnimationLibrary.all.forEach { c ->
            sampleTimes.forEach { t -> assertTrue(c.id, c.poseAt(t, 1.5f).signature().all { it.isFinite() }) }
        }
    }

    /** Every mood × reply category combination has fitting, allowed animations. */
    @Test fun everyMoodAndCategoryMaps() {
        var checked = 0
        for (s in CharacterState.entries) for (cat in ReplyCategory.entries.map { it as ReplyCategory? } + null) for (q in listOf(false, true)) {
            val c = AnimationLibrary.candidates(AnimContext(s, cat, q))
            assertTrue("$s/$cat", c.isNotEmpty())
            assertTrue("$s/$cat", c.all { AnimationLibrary.compatible(it.expression, it.gesture) })
            checked++
        }
        println("Mood/category mappings checked: $checked")
    }

    private fun plan(s: CharacterState, cat: ReplyCategory? = null, q: Boolean = false) = AnimationLibrary.candidates(AnimContext(s, cat, q))

    @Test fun helloSmilesAndWaves() = plan(CharacterState.GREETING, ReplyCategory.GREETING).forEach {
        assertTrue(it.gesture in setOf(Gesture.WAVE_HELLO, Gesture.WELCOMING)); assertTrue(it.expression.mouth > 0.5f)
    }
    @Test fun questionShowsThinking() = plan(CharacterState.THINKING, q = true).forEach {
        assertTrue(it.expression in setOf(Expression.THINKING, Expression.CURIOUS))
    }
    @Test fun answerFoundIsConfident() = plan(CharacterState.EXPLAINING, ReplyCategory.INFO).forEach {
        assertTrue(it.gesture in setOf(Gesture.EXPLAINING, Gesture.OPEN_HAND, Gesture.POINTING, Gesture.NODDING))
    }
    @Test fun jokeIsHappy() = plan(CharacterState.HAPPY, ReplyCategory.JOKE).forEach {
        assertTrue(it.expression in setOf(Expression.HAPPY, Expression.EXCITED))
    }
    @Test fun upsetIsSupportive() = plan(CharacterState.SUPPORTIVE, ReplyCategory.SUPPORT).forEach {
        assertEquals(Expression.SUPPORTIVE, it.expression)
    }
    @Test fun thanksIsAcknowledged() = plan(CharacterState.HAPPY, ReplyCategory.THANKS).forEach {
        assertTrue(it.gesture in setOf(Gesture.ACKNOWLEDGE, Gesture.HAND_ON_CHEST, Gesture.NODDING, Gesture.THUMBS_UP))
    }
    @Test fun goodbyeWaves() = plan(CharacterState.GREETING, ReplyCategory.FAREWELL).forEach {
        assertEquals(Gesture.WAVE_GOODBYE, it.gesture)
    }
    @Test fun idleIsCalm() = plan(CharacterState.IDLE).forEach {
        assertEquals(Expression.IDLE, it.expression); assertEquals(Energy.CALM, it.energy)
    }
    @Test fun notUnderstoodIsConfused() = plan(CharacterState.THINKING, ReplyCategory.UNKNOWN).forEach {
        assertTrue(it.expression in setOf(Expression.CONFUSED, Expression.CURIOUS))
    }
    @Test fun noSpeakingMouth() {
        // Mouth shape comes only from the expression + small gesture offsets; it never oscillates like talking.
        AnimationLibrary.all.forEach { c ->
            val m = (0..40).map { c.poseAt(it * 0.05f).mouth }
            val flips = m.zipWithNext().count { (a, b) -> kotlin.math.abs(a - b) > 0.05f }
            assertTrue("${c.id} mouth moves like talking", flips <= 2)
        }
    }
}
