package com.ultron.app.anim

import com.ultron.app.anim.Emote.ANGER
import com.ultron.app.anim.Emote.BLUSH
import com.ultron.app.anim.Emote.CHECK
import com.ultron.app.anim.Emote.CROSS
import com.ultron.app.anim.Emote.DOTS
import com.ultron.app.anim.Emote.EXCLAIM
import com.ultron.app.anim.Emote.HEART
import com.ultron.app.anim.Emote.NOTE
import com.ultron.app.anim.Emote.NONE
import com.ultron.app.anim.Emote.QUESTION
import com.ultron.app.anim.Emote.SPARKLE
import com.ultron.app.anim.Emote.STAR
import com.ultron.app.anim.Emote.SWEAT
import com.ultron.app.anim.Emote.TEAR
import com.ultron.app.anim.Emote.ZZZ
import com.ultron.app.anim.Emote.BULB

/**
 * The 20 facial expressions. Each one is a set of face values (see [Pose]) plus an optional symbol.
 * Columns: eyeOpen, eyeSmile, browY, browTilt, mouth, gazeX, gazeY, blush, symbol.
 */
enum class Expression(
    val label: String,
    val eyeOpen: Float, val eyeSmile: Float, val browY: Float, val browTilt: Float, val mouth: Float,
    val gazeX: Float, val gazeY: Float, val blush: Float, val emote: Emote,
) {
    IDLE("Idle", 1.00f, 0.00f, 0.00f, 0.00f, 0.15f, 0.0f, 0.0f, 0.0f, NONE),
    LISTENING("Listening", 1.10f, 0.00f, 0.35f, 0.00f, 0.10f, 0.0f, 0.0f, 0.0f, NONE),
    THINKING("Thinking", 0.85f, 0.00f, 0.20f, -0.30f, -0.10f, -0.6f, -0.6f, 0.0f, DOTS),
    CURIOUS("Curious", 1.10f, 0.00f, 0.55f, -0.20f, 0.05f, 0.4f, -0.2f, 0.0f, QUESTION),
    CONFUSED("Confused", 0.95f, 0.00f, 0.10f, -0.60f, -0.30f, 0.3f, 0.0f, 0.0f, SWEAT),
    SURPRISED("Surprised", 1.20f, 0.00f, 1.00f, 0.00f, -0.10f, 0.0f, 0.0f, 0.0f, EXCLAIM),
    HAPPY("Happy", 0.75f, 0.80f, 0.30f, 0.00f, 0.90f, 0.0f, 0.0f, 0.35f, NOTE),
    EXCITED("Excited", 1.15f, 0.30f, 0.80f, 0.00f, 1.00f, 0.0f, 0.0f, 0.40f, STAR),
    SAD("Sad", 0.80f, 0.00f, -0.30f, -0.80f, -0.70f, 0.0f, 0.5f, 0.0f, TEAR),
    ANGRY("Angry", 0.90f, 0.00f, -0.60f, 1.00f, -0.60f, 0.0f, 0.0f, 0.0f, ANGER),
    CONFIDENT("Confident", 0.85f, 0.20f, 0.00f, 0.50f, 0.50f, 0.0f, 0.0f, 0.0f, SPARKLE),
    SLEEPY("Sleepy", 0.35f, 0.00f, -0.20f, -0.30f, 0.00f, 0.0f, 0.3f, 0.0f, ZZZ),
    SHY("Shy", 0.80f, 0.40f, 0.10f, -0.40f, 0.30f, -0.5f, 0.4f, 0.80f, BLUSH),
    SERIOUS("Serious", 0.90f, 0.00f, -0.20f, 0.40f, -0.10f, 0.0f, 0.0f, 0.0f, NONE),
    SARCASTIC("Sarcastic", 0.70f, 0.10f, 0.40f, 0.60f, 0.35f, 0.5f, 0.0f, 0.0f, NONE),
    SUPPORTIVE("Supportive", 0.90f, 0.30f, 0.20f, -0.50f, 0.45f, 0.0f, 0.1f, 0.30f, HEART),
    GREETING("Greeting", 1.00f, 0.60f, 0.40f, 0.00f, 0.80f, 0.0f, 0.0f, 0.25f, SPARKLE),
    SUCCESS("Success", 0.90f, 0.70f, 0.50f, 0.00f, 1.00f, 0.0f, 0.0f, 0.20f, CHECK),
    ERROR("Error", 1.05f, 0.00f, -0.10f, -0.70f, -0.50f, 0.0f, 0.0f, 0.0f, CROSS),
    WORKING("Working", 0.90f, 0.00f, -0.10f, 0.30f, 0.00f, 0.0f, 0.5f, 0.0f, BULB),
    ;

    fun face(): Pose = Pose(
        eyeOpen = eyeOpen, eyeSmile = eyeSmile, browY = browY, browTilt = browTilt, mouth = mouth,
        gazeX = gazeX, gazeY = gazeY, blush = blush, emote = emote, emoteAlpha = if (emote == NONE) 0f else 1f,
    )
}
