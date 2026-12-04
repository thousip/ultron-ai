package com.ultron.app.anim

import kotlin.math.abs

/**
 * The 20 body/hand gestures. Each is a small program over time t (seconds) with strength a.
 * It returns body movement plus an optional hand sign. Everything settles back to rest at [duration].
 */
enum class Gesture(val label: String, val duration: Float) {
    WAVE_HELLO("Wave hello", 2.4f),
    WAVE_GOODBYE("Wave goodbye", 2.8f),
    THUMBS_UP("Thumbs up", 1.8f),
    POINTING("Pointing", 2.0f),
    THINKING_POSE("Thinking pose", 3.0f),
    CELEBRATING("Celebrating", 2.2f),
    WELCOMING("Welcoming", 2.4f),
    EXPLAINING("Explaining", 3.0f),
    OPEN_HAND("Open-hand presentation", 2.2f),
    HAND_ON_CHEST("Hand on chest", 2.6f),
    SHOULDER_SHRUG("Shoulder shrug", 1.6f),
    HEAD_TILT("Head tilt", 2.0f),
    NODDING("Nodding", 1.8f),
    LOOKING_AROUND("Looking around", 3.6f),
    BODY_BOUNCE("Small bounce", 2.0f),
    CONFIDENT_POSE("Confident pose", 2.2f),
    DISAPPOINTED("Disappointed", 2.4f),
    EXCITED_MOVE("Excited movement", 2.0f),
    RELAXED("Relaxed posture", 4.0f),
    ACKNOWLEDGE("Acknowledge", 1.4f),
    ;

    /** Body + hand values at time [t] with strength [a] (1 = normal). Face values stay 0 except gaze. */
    fun body(t: Float, a: Float): Pose {
        val d = duration
        val e = envelope(t, d)
        return when (this) {
            WAVE_HELLO -> Pose(
                headTilt = 6f * a * e, bounce = 0.4f * a * e * abs(wave(t, 1.1f)), lean = 1.5f * a * e,
                hand = HandSign.WAVE, handAlpha = e, handSide = 1, handAngle = 22f * a * wave(t, 2.2f), handLift = 0.8f * e,
            )
            WAVE_GOODBYE -> Pose(
                headTilt = -5f * a * e, headNod = 0.6f * a * smoothstep(d - 1.2f, d - 0.5f, t) * e, lean = -1.2f * a * e,
                hand = HandSign.WAVE, handAlpha = e, handSide = -1, handAngle = 30f * a * wave(t, 1.4f), handLift = 0.7f * e,
            )
            THUMBS_UP -> Pose(
                headNod = 0.7f * a * e * smoothstep(0.2f, 0.5f, t) * (1 - smoothstep(0.6f, 0.9f, t)), lean = 2f * a * e,
                hand = HandSign.THUMBS_UP, handAlpha = e, handSide = 1, handScale = pop(t), handLift = 0.6f * e,
            )
            POINTING -> Pose(
                lean = 3f * a * e, headTurn = 0.5f * a * e, gazeX = 0.5f * e,
                hand = HandSign.POINT, handAlpha = e, handSide = 1, handAngle = -10f + 6f * a * wave(t, 0.8f),
                handLift = 0.5f * e + 0.15f * a * e * abs(wave(t, 1f)),
            )
            THINKING_POSE -> Pose(
                headTilt = 7f * a * e * smoothstep(0f, 1.2f, t), gazeX = -0.4f * e, gazeY = -0.4f * e,
                hand = HandSign.CHIN, handAlpha = e, handSide = -1, handAngle = 4f * wave(t, 0.4f),
            )
            CELEBRATING -> Pose(
                bounce = 1.0f * a * e * abs(wave(t, 1.5f)), shoulder = 0.5f * a * e * abs(wave(t, 1.5f)), headTilt = 4f * a * e * wave(t, 0.75f),
                hand = HandSign.FIST, handAlpha = e, handSide = 1, handLift = 0.5f * e + 0.4f * a * e * abs(wave(t, 1.5f)),
            )
            WELCOMING -> Pose(
                lean = a * e * lerp(-2f, 2f, smoothstep(0f, d, t)), headTilt = 4f * a * e,
                hand = HandSign.OPEN_PALM, handAlpha = e, handSide = -1, handAngle = lerp(-30f, 10f, smoothstep(0f, d * 0.7f, t)) * a,
                handLift = 0.4f * e,
            )
            EXPLAINING -> Pose(
                headNod = 0.25f * a * e * wave(t, 1.6f), headTurn = 0.25f * a * e * wave(t, 0.5f),
                hand = HandSign.OPEN_PALM, handAlpha = e, handSide = 1, handAngle = -20f + 8f * a * wave(t, 1.6f), handLift = 0.45f * e,
            )
            OPEN_HAND -> Pose(
                lean = 2.5f * a * e, shoulder = 0.3f * a * e,
                hand = HandSign.OPEN_PALM, handAlpha = e, handSide = 1, handAngle = -60f, handLift = 0.3f * e, handScale = pop(t, 5f),
            )
            HAND_ON_CHEST -> Pose(
                headNod = 0.5f * a * e, headTilt = 3f * a * e, breathe = 0.6f * e,
                hand = HandSign.CHEST, handAlpha = e, handSide = 0,
            )
            SHOULDER_SHRUG -> Pose(
                shoulder = 1.0f * a * envelope(t, d, 0.25f, 0.6f), headTilt = 6f * a * e, mouth = -0.1f * e,
            )
            HEAD_TILT -> Pose(headTilt = 9f * a * e, gazeX = 0.3f * e)
            NODDING -> Pose(headNod = 0.8f * a * e * wave(t, 2.5f).coerceAtLeast(0f))
            LOOKING_AROUND -> Pose(
                headTurn = 0.8f * a * e * wave(t, 0.28f), gazeX = 0.8f * e * wave(t, 0.28f), headTilt = 2f * a * e * wave(t, 0.56f),
            )
            BODY_BOUNCE -> Pose(bounce = 0.8f * a * e * abs(wave(t, 1.25f)), lean = 1.2f * a * e * wave(t, 0.625f))
            CONFIDENT_POSE -> Pose(
                lean = -2f * a * e, headTilt = -3f * a * e, headNod = -0.4f * a * e, shoulder = 0.3f * a * e, breathe = 0.5f * e,
            )
            DISAPPOINTED -> Pose(
                headNod = 0.9f * a * e, shoulder = -0.5f * a * e, lean = 1f * a * e, gazeY = 0.5f * e,
            )
            EXCITED_MOVE -> Pose(
                bounce = 1.0f * a * e * abs(wave(t, 1.75f)), headTilt = 6f * a * e * wave(t, 0.9f),
                hand = HandSign.PEACE, handAlpha = e, handSide = 1, handScale = pop(t), handAngle = 8f * wave(t, 1.75f), handLift = 0.6f * e,
            )
            RELAXED -> Pose(lean = 1.2f * a * wave(t, 0.25f) * e, headTilt = 2f * a * wave(t, 0.25f, 1f) * e, breathe = 0.4f * e)
            ACKNOWLEDGE -> Pose(
                headNod = 0.7f * a * smoothstep(0.1f, 0.4f, t) * (1 - smoothstep(0.5f, 0.9f, t)), headTilt = 3f * a * e,
                hand = HandSign.HEART, handAlpha = 0.9f * e, handSide = 1, handScale = pop(t, 5f), handLift = 0.5f * e,
            )
        }
    }
}
