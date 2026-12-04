package com.ultron.app.anim

import com.ultron.app.core.CharacterState
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Decides which animation plays and produces the pose for every frame.
 * - [react] is called when the conversation changes (listening, thinking, a reply with its category…).
 * - [tick] runs every frame: blinking, idle variety, new gestures while ULTRON keeps talking.
 * - [pose] returns the blended pose for the renderer.
 * Pure Kotlin, so it is unit-tested on every build.
 */
class AnimationController(seed: Long = 7L) {
    var intensity = 1f   // 0.5 … 1.5 (Studio setting)
    var speed = 1f       // 0.5 … 1.5 (Studio setting)
    /** True while ULTRON is speaking: when a gesture ends, another fitting one follows. */
    var speaking = false
    /** When false (Studio previews of one clip), idle variety doesn't replace the clip. */
    var autoIdle = true

    var clip: AnimClip = AnimationLibrary.get(Expression.IDLE, Gesture.RELAXED, Energy.CALM)
        private set
    var context = AnimContext(CharacterState.IDLE)
        private set

    private val rnd = Random(seed)
    private var clipStart = 0f
    private var from: Pose? = null
    private var blendStart = 0f
    private val recent = ArrayDeque<String>()
    private var lastEvent = 0f
    private var nextIdle = 8f
    private var nextBlink = 2f
    private var blinkStart = -10f
    private var secondBlink = false

    /** Something happened in the conversation: choose a fitting, non-repeating animation. */
    fun react(c: AnimContext, now: Float): AnimClip {
        context = c
        lastEvent = now
        val chosen = choose(c)
        play(chosen, now)
        nextIdle = now + chosen.duration(speed) + 8f + rnd.nextFloat() * 7f
        return chosen
    }

    /** Plays one specific clip (used by Studio previews). */
    fun play(c: AnimClip, now: Float) {
        from = rawPose(now)
        blendStart = now
        clip = c
        clipStart = now
        recent.addLast(c.id)
        while (recent.size > RECENT) recent.removeFirst()
    }

    fun choose(c: AnimContext): AnimClip {
        val options = AnimationLibrary.candidates(c)
        val fresh = options.filter { it.id !in recent }.ifEmpty { options }
        val varied = fresh.filter { it.gesture != clip.gesture }.ifEmpty { fresh }
        return varied[rnd.nextInt(varied.size)]
    }

    fun clipEnded(now: Float) = (now - clipStart) >= clip.duration(speed)

    /** Call once per frame before [pose]. */
    fun tick(now: Float) {
        val sleepyFace = clip.expression == Expression.SLEEPY
        if (now >= nextBlink) {
            blinkStart = now
            secondBlink = !sleepyFace && rnd.nextFloat() < 0.2f
            nextBlink = now + (if (sleepyFace) 4f else 2.5f) + rnd.nextFloat() * 3.5f
        }
        when {
            speaking && clipEnded(now) -> {
                val next = choose(context)
                play(next, now)
            }
            autoIdle && context.state == CharacterState.IDLE && context.category == null && now >= nextIdle -> {
                val sleepy = now - lastEvent > SLEEPY_AFTER
                val next = choose(AnimContext(CharacterState.IDLE, sleepy = sleepy))
                play(next, now)
                nextIdle = now + next.duration(speed) + 8f + rnd.nextFloat() * 7f
            }
        }
    }

    /** Pose without blinking, used to start smooth blends. */
    private fun rawPose(now: Float): Pose {
        val tg = (now - clipStart) * speed * clip.energy.speed
        var p = clip.poseAt(tg, intensity)
        // Always alive: breathing and a very small sway.
        val br = (sin(now * 2 * PI / 4.0).toFloat() + 1f) / 2f
        p = p.copy(
            breathe = clamp01(p.breathe + br * 0.6f),
            headTilt = p.headTilt + 0.8f * intensity * wave(now, 0.11f),
            lean = p.lean + 0.4f * intensity * wave(now, 0.07f),
        )
        val f = from
        if (f != null) {
            val k = (now - blendStart) / BLEND
            if (k < 1f) p = lerp(f, p, smoothstep(0f, 1f, k)) else from = null
        }
        return p
    }

    /** The pose to draw at time [now] (seconds). */
    fun pose(now: Float): Pose {
        val p = rawPose(now)
        return p.copy(eyeOpen = p.eyeOpen * blinkFactor(now))
    }

    private fun blinkFactor(now: Float): Float {
        val len = if (clip.expression == Expression.SLEEPY) 0.45f else 0.16f
        fun one(t: Float) = if (t in 0f..len) 1f - sin((t / len) * PI).toFloat() else 1f
        val a = one(now - blinkStart)
        val b = if (secondBlink) one(now - blinkStart - len - 0.08f) else 1f
        return minOf(a, b).coerceAtLeast(0.02f)
    }

    companion object {
        const val BLEND = 0.35f
        const val RECENT = 4
        const val SLEEPY_AFTER = 180f
    }
}
