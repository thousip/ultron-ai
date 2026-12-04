package com.ultron.app.anim

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Little anime-style symbols drawn near the head ("manpu"). Drawn on top; they never change the image. */
enum class Emote { NONE, BLUSH, SWEAT, ANGER, QUESTION, EXCLAIM, ZZZ, SPARKLE, HEART, NOTE, BULB, TEAR, STAR, DOTS, CHECK, CROSS }

/**
 * Gesture signs. A flat picture has no separate arms, so hand gestures are shown as animated hand
 * signs beside the character while the body moves (honest approximation, see docs/animation.md).
 */
enum class HandSign { NONE, WAVE, THUMBS_UP, POINT, OPEN_PALM, FIST, PEACE, HEART, CHIN, CHEST }

/**
 * One frame of character animation. Every character (built-in or your own image) is driven by this.
 * Face values deform the face; body values move head/shoulders/body; the rest are overlays.
 */
data class Pose(
    // face
    val eyeOpen: Float = 1f,      // 0 closed … 1 normal … 1.2 wide
    val eyeSmile: Float = 0f,     // 0 … 1 lower eyelids raised (smiling eyes)
    val browY: Float = 0f,        // -1 lowered … 1 raised
    val browTilt: Float = 0f,     // -1 worried (inner ends up) … 1 angry (inner ends down)
    val mouth: Float = 0f,        // -1 frown … 1 smile (shape only: no talking mouth)
    val gazeX: Float = 0f,        // -1 … 1
    val gazeY: Float = 0f,        // -1 up … 1 down
    val blush: Float = 0f,        // 0 … 1
    // body
    val headTilt: Float = 0f,     // degrees
    val headNod: Float = 0f,      // + down, in head radii × 0.12
    val headTurn: Float = 0f,     // -1 … 1
    val lean: Float = 0f,         // degrees, whole upper body
    val bounce: Float = 0f,       // + up, in head radii × 0.1
    val shoulder: Float = 0f,     // + up (shrug), - droop
    val breathe: Float = 0f,      // 0 … 1
    // overlays
    val emote: Emote = Emote.NONE,
    val emoteAlpha: Float = 0f,
    val hand: HandSign = HandSign.NONE,
    val handAlpha: Float = 0f,
    val handSide: Int = 1,        // 1 = right of the character on screen, -1 = left
    val handAngle: Float = 0f,    // degrees
    val handLift: Float = 0f,     // 0 … 1
    val handScale: Float = 1f,
) {
    /** Numbers that describe this pose (used to prove animations are really different). */
    fun signature(): List<Float> = listOf(
        eyeOpen, eyeSmile, browY, browTilt, mouth, gazeX, gazeY, blush, headTilt, headNod, headTurn, lean, bounce,
        shoulder, breathe, emote.ordinal.toFloat(), emoteAlpha, hand.ordinal.toFloat(), handAlpha, handSide.toFloat(),
        handAngle, handLift, handScale,
    )
}

fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Smoothly blends two poses. Symbols switch half-way and fade, so nothing pops. */
fun lerp(a: Pose, b: Pose, t: Float): Pose {
    val late = t >= 0.5f
    return Pose(
        lerp(a.eyeOpen, b.eyeOpen, t), lerp(a.eyeSmile, b.eyeSmile, t), lerp(a.browY, b.browY, t),
        lerp(a.browTilt, b.browTilt, t), lerp(a.mouth, b.mouth, t), lerp(a.gazeX, b.gazeX, t), lerp(a.gazeY, b.gazeY, t),
        lerp(a.blush, b.blush, t), lerp(a.headTilt, b.headTilt, t), lerp(a.headNod, b.headNod, t),
        lerp(a.headTurn, b.headTurn, t), lerp(a.lean, b.lean, t), lerp(a.bounce, b.bounce, t),
        lerp(a.shoulder, b.shoulder, t), lerp(a.breathe, b.breathe, t),
        emote = if (late) b.emote else a.emote,
        emoteAlpha = if (late) b.emoteAlpha * (t - 0.5f) * 2 else a.emoteAlpha * (1 - t * 2),
        hand = if (late) b.hand else a.hand,
        handAlpha = if (late) b.handAlpha * (t - 0.5f) * 2 else a.handAlpha * (1 - t * 2),
        handSide = if (late) b.handSide else a.handSide,
        handAngle = lerp(a.handAngle, b.handAngle, t), handLift = lerp(a.handLift, b.handLift, t),
        handScale = lerp(a.handScale, b.handScale, t),
    )
}

// ---------- small timing helpers ----------
fun clamp01(x: Float) = x.coerceIn(0f, 1f)
fun smoothstep(e0: Float, e1: Float, x: Float): Float {
    val t = clamp01((x - e0) / (e1 - e0))
    return t * t * (3 - 2 * t)
}
/** Rises at the start and settles back to 0 at the end of a gesture. */
fun envelope(t: Float, dur: Float, attack: Float = 0.3f, release: Float = 0.45f): Float =
    smoothstep(0f, attack, t) * (1 - smoothstep(dur - release, dur, t))
fun wave(t: Float, hz: Float, phase: Float = 0f) = sin((t * hz * 2 * PI + phase).toFloat())
/** A springy pop: overshoots a little, then settles at 1. */
fun pop(t: Float, speed: Float = 6f): Float = if (t <= 0f) 0f else (1 - exp(-speed * t) * kotlin.math.cos(speed * 1.6f * t)).toFloat()
