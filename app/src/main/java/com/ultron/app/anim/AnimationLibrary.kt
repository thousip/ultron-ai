package com.ultron.app.anim

import com.ultron.app.core.CharacterState

/** What ULTRON's reply was about. Sent by the brain so the character can react to the conversation. */
enum class ReplyCategory {
    GREETING, FAREWELL, HOW_ARE_YOU, JOKE, THANKS, SUPPORT, MOTIVATE, INFO, IDENTITY, ABILITIES,
    GOOD_MORNING, GOOD_NIGHT, UNKNOWN, ACTION_DONE, ACTION_FAILED, CONFIRM, BLOCKED,
}

/** How strongly and how fast a gesture is played. */
enum class Energy(val label: String, val amp: Float, val speed: Float) {
    CALM("Calm", 0.6f, 0.8f), NORMAL("Normal", 1f, 1f), LIVELY("Lively", 1.4f, 1.25f)
}

/** One animation: an expression + a gesture + an energy. */
data class AnimClip(val expression: Expression, val gesture: Gesture, val energy: Energy) {
    val id get() = "${expression.name}.${gesture.name}.${energy.name}"
    val label get() = "${expression.label} · ${gesture.label} · ${energy.label}"

    /** Seconds the gesture lasts at the given global speed. */
    fun duration(speed: Float = 1f) = gesture.duration / (energy.speed * speed)

    /** The pose at gesture time [tg] (seconds, already scaled by speed). */
    fun poseAt(tg: Float, intensity: Float = 1f): Pose {
        val f = expression.face()
        val b = gesture.body(tg.coerceAtMost(gesture.duration), energy.amp * intensity)
        val persistent = expression.emote in setOf(Emote.ZZZ, Emote.DOTS, Emote.BLUSH)
        val emoteA = f.emoteAlpha * smoothstep(0f, 0.4f, tg) * (if (persistent) 1f else 1 - smoothstep(3.5f, 4.5f, tg))
        val k = intensity.coerceIn(0.3f, 1.6f)
        return b.copy(
            eyeOpen = f.eyeOpen, eyeSmile = f.eyeSmile * k.coerceAtMost(1.2f), browY = f.browY * k, browTilt = f.browTilt * k,
            mouth = (f.mouth * k + b.mouth).coerceIn(-1f, 1f),
            gazeX = (f.gazeX + b.gazeX).coerceIn(-1f, 1f), gazeY = (f.gazeY + b.gazeY).coerceIn(-1f, 1f),
            blush = f.blush, emote = f.emote, emoteAlpha = emoteA,
        )
    }
}

/** What's happening, as seen by the animation controller. */
data class AnimContext(
    val state: CharacterState,
    val category: ReplyCategory? = null,
    val question: Boolean = false,
    val sleepy: Boolean = false,
)

/**
 * The animation library: every compatible combination of 20 expressions × 20 gestures × 3 energies.
 * A few combinations that look wrong (e.g. Sleepy + Celebrating) are left out.
 */
object AnimationLibrary {
    private val incompatible: Map<Expression, Set<Gesture>> = mapOf(
        Expression.SLEEPY to setOf(Gesture.CELEBRATING, Gesture.EXCITED_MOVE, Gesture.BODY_BOUNCE, Gesture.POINTING, Gesture.THUMBS_UP),
        Expression.SAD to setOf(Gesture.CELEBRATING, Gesture.EXCITED_MOVE, Gesture.THUMBS_UP, Gesture.CONFIDENT_POSE),
        Expression.ANGRY to setOf(Gesture.WAVE_HELLO, Gesture.WELCOMING, Gesture.HAND_ON_CHEST, Gesture.CELEBRATING),
        Expression.ERROR to setOf(Gesture.CELEBRATING, Gesture.THUMBS_UP, Gesture.EXCITED_MOVE),
        Expression.EXCITED to setOf(Gesture.DISAPPOINTED, Gesture.RELAXED),
        Expression.HAPPY to setOf(Gesture.DISAPPOINTED),
        Expression.SUCCESS to setOf(Gesture.DISAPPOINTED, Gesture.SHOULDER_SHRUG),
    )

    fun compatible(x: Expression, g: Gesture) = incompatible[x]?.contains(g) != true

    val all: List<AnimClip> = Expression.entries.flatMap { x ->
        Gesture.entries.filter { compatible(x, it) }.flatMap { g -> Energy.entries.map { AnimClip(x, g, it) } }
    }
    private val byId = all.associateBy { it.id }

    fun get(x: Expression, g: Gesture, e: Energy = Energy.NORMAL): AnimClip = byId["${x.name}.${g.name}.${e.name}"] ?: AnimClip(x, g, e)

    /** Which expressions, gestures and energies fit a situation. */
    data class Plan(val expressions: List<Expression>, val gestures: List<Gesture>, val energies: List<Energy>)

    private val calm = listOf(Energy.CALM)
    private val normal = listOf(Energy.CALM, Energy.NORMAL)
    private val lively = listOf(Energy.NORMAL, Energy.LIVELY)

    fun plan(c: AnimContext): Plan {
        when (c.state) {
            CharacterState.LISTENING -> if (c.category == null) return Plan(listOf(Expression.LISTENING, Expression.CURIOUS), listOf(Gesture.HEAD_TILT, Gesture.RELAXED, Gesture.NODDING), calm)
            CharacterState.THINKING -> if (c.category == null) return Plan(
                if (c.question) listOf(Expression.THINKING, Expression.CURIOUS) else listOf(Expression.THINKING),
                listOf(Gesture.THINKING_POSE, Gesture.LOOKING_AROUND, Gesture.HEAD_TILT), normal,
            )
            CharacterState.WORKING -> if (c.category == null) return Plan(listOf(Expression.WORKING, Expression.SERIOUS), listOf(Gesture.NODDING, Gesture.THINKING_POSE, Gesture.RELAXED), normal)
            CharacterState.IDLE -> if (c.category == null) return if (c.sleepy) {
                Plan(listOf(Expression.SLEEPY), listOf(Gesture.RELAXED, Gesture.HEAD_TILT, Gesture.NODDING), calm)
            } else {
                Plan(listOf(Expression.IDLE), listOf(Gesture.RELAXED, Gesture.LOOKING_AROUND, Gesture.HEAD_TILT, Gesture.BODY_BOUNCE), calm)
            }
            else -> Unit
        }
        return when (c.category) {
            ReplyCategory.GREETING -> Plan(listOf(Expression.GREETING, Expression.HAPPY), listOf(Gesture.WAVE_HELLO, Gesture.WELCOMING), lively)
            ReplyCategory.GOOD_MORNING -> Plan(listOf(Expression.GREETING, Expression.EXCITED), listOf(Gesture.WAVE_HELLO, Gesture.WELCOMING), lively)
            ReplyCategory.FAREWELL -> Plan(listOf(Expression.GREETING, Expression.HAPPY, Expression.SUPPORTIVE), listOf(Gesture.WAVE_GOODBYE), normal)
            ReplyCategory.GOOD_NIGHT -> Plan(listOf(Expression.SLEEPY, Expression.SUPPORTIVE), listOf(Gesture.WAVE_GOODBYE, Gesture.RELAXED), calm)
            ReplyCategory.HOW_ARE_YOU -> Plan(listOf(Expression.HAPPY, Expression.CONFIDENT), listOf(Gesture.BODY_BOUNCE, Gesture.THUMBS_UP, Gesture.NODDING), lively)
            ReplyCategory.JOKE -> Plan(listOf(Expression.HAPPY, Expression.EXCITED), listOf(Gesture.BODY_BOUNCE, Gesture.EXCITED_MOVE, Gesture.CELEBRATING), lively)
            ReplyCategory.THANKS -> Plan(listOf(Expression.HAPPY, Expression.SHY, Expression.SUPPORTIVE), listOf(Gesture.ACKNOWLEDGE, Gesture.HAND_ON_CHEST, Gesture.NODDING, Gesture.THUMBS_UP), normal)
            ReplyCategory.SUPPORT -> Plan(listOf(Expression.SUPPORTIVE), listOf(Gesture.HAND_ON_CHEST, Gesture.HEAD_TILT, Gesture.OPEN_HAND, Gesture.RELAXED), calm)
            ReplyCategory.MOTIVATE -> Plan(listOf(Expression.CONFIDENT, Expression.EXCITED), listOf(Gesture.CONFIDENT_POSE, Gesture.THUMBS_UP, Gesture.POINTING), lively)
            ReplyCategory.INFO -> Plan(listOf(Expression.CONFIDENT, Expression.SERIOUS, Expression.HAPPY), listOf(Gesture.EXPLAINING, Gesture.OPEN_HAND, Gesture.POINTING, Gesture.NODDING), normal)
            ReplyCategory.IDENTITY -> Plan(listOf(Expression.CONFIDENT), listOf(Gesture.HAND_ON_CHEST, Gesture.CONFIDENT_POSE), normal)
            ReplyCategory.ABILITIES -> Plan(listOf(Expression.CONFIDENT, Expression.HAPPY), listOf(Gesture.EXPLAINING, Gesture.OPEN_HAND), normal)
            ReplyCategory.UNKNOWN -> Plan(listOf(Expression.CONFUSED, Expression.CURIOUS), listOf(Gesture.SHOULDER_SHRUG, Gesture.HEAD_TILT), normal)
            ReplyCategory.ACTION_DONE -> Plan(listOf(Expression.SUCCESS, Expression.CONFIDENT), listOf(Gesture.THUMBS_UP, Gesture.CELEBRATING, Gesture.NODDING), lively)
            ReplyCategory.ACTION_FAILED -> Plan(listOf(Expression.ERROR, Expression.SAD, Expression.CONFUSED), listOf(Gesture.DISAPPOINTED, Gesture.SHOULDER_SHRUG), normal)
            ReplyCategory.CONFIRM -> Plan(listOf(Expression.CURIOUS, Expression.SERIOUS), listOf(Gesture.OPEN_HAND, Gesture.HEAD_TILT), normal)
            ReplyCategory.BLOCKED -> Plan(listOf(Expression.SERIOUS), listOf(Gesture.OPEN_HAND, Gesture.HEAD_TILT), calm)
            null -> when (c.state) {
                CharacterState.GREETING -> plan(c.copy(category = ReplyCategory.GREETING))
                CharacterState.HAPPY -> Plan(listOf(Expression.HAPPY, Expression.EXCITED), listOf(Gesture.BODY_BOUNCE, Gesture.EXCITED_MOVE), lively)
                CharacterState.EXPLAINING -> plan(c.copy(category = ReplyCategory.INFO))
                CharacterState.SUPPORTIVE -> plan(c.copy(category = ReplyCategory.SUPPORT))
                CharacterState.CONFIDENT -> Plan(listOf(Expression.CONFIDENT), listOf(Gesture.CONFIDENT_POSE, Gesture.THUMBS_UP), normal)
                CharacterState.SUCCESS -> plan(c.copy(category = ReplyCategory.ACTION_DONE))
                CharacterState.ERROR -> Plan(listOf(Expression.ERROR, Expression.CONFUSED), listOf(Gesture.DISAPPOINTED, Gesture.SHOULDER_SHRUG), normal)
                else -> Plan(listOf(Expression.IDLE), listOf(Gesture.RELAXED), calm)
            }
        }
    }

    /** All library clips that fit a situation. Never empty. */
    fun candidates(c: AnimContext): List<AnimClip> {
        val p = plan(c)
        return p.expressions.flatMap { x -> p.gestures.flatMap { g -> p.energies.map { e -> get(x, g, e) } } }
            .filter { compatible(it.expression, it.gesture) }
            .ifEmpty { listOf(get(Expression.IDLE, Gesture.RELAXED, Energy.CALM)) }
    }
}
