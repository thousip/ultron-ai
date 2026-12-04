package com.ultron.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ultron.app.core.CharacterLayers
import com.ultron.app.core.CharacterState
import com.ultron.app.core.CharacterState.CONFIDENT
import com.ultron.app.core.CharacterState.ERROR
import com.ultron.app.core.CharacterState.EXPLAINING
import com.ultron.app.core.CharacterState.GREETING
import com.ultron.app.core.CharacterState.HAPPY
import com.ultron.app.core.CharacterState.IDLE
import com.ultron.app.core.CharacterState.LISTENING
import com.ultron.app.core.CharacterState.SUCCESS
import com.ultron.app.core.CharacterState.SUPPORTIVE
import com.ultron.app.core.CharacterState.THINKING
import com.ultron.app.core.CharacterState.WORKING
import com.ultron.app.ui.theme.UltronColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Where things are in the owner's mockup image (fractions of width/height).
 * Other images still work; the ring may just not sit exactly around the head.
 */
private const val FIGURE_X = 0.48f
private const val HEAD_X = 0.50f
private const val HEAD_Y = 0.204f
private const val RING_R = 0.225f

private data class Streak(val x: Float, val y: Float, val len: Float, val width: Float, val alpha: Float)

/** Whole-body motion for a state: real movement of the drawing, never distortion. */
private class Motion(val dx: Float, val dy: Float, val rot: Float, val scale: Float)

private fun motionFor(state: CharacterState, t: Float, unit: Float): Motion {
    val breath = (sin(t * 2 * PI / 4.0).toFloat() + 1f) / 2f
    return when (state) {
        IDLE -> Motion(0f, 0f, 0f, 1f + 0.010f * breath)
        LISTENING -> Motion(0f, 0f, 0f, 1.025f + 0.006f * breath)                  // leans in
        THINKING -> Motion(0f, 0f, -3f + sin(t * 1.2f) * 0.8f, 1.0f)                 // head tilt
        GREETING -> Motion(0f, 0f, sin(t * 5f) * 4f, 1.01f)                          // friendly sway
        HAPPY -> Motion(0f, -abs(sin(t * 6f)) * unit * 0.012f, 0f, 1.01f)            // little bounce
        EXPLAINING -> Motion(0f, sin(t * 3f) * unit * 0.004f, 0f, 1.005f + 0.004f * breath) // gentle nod
        SUPPORTIVE -> Motion(0f, 0f, sin(t * 1.4f) * 1.5f, 1.0f + 0.008f * breath)   // slow, calm sway
        CONFIDENT -> Motion(0f, 0f, 0f, 1.04f)                                       // stands tall
        SUCCESS -> Motion(0f, -abs(sin(t * 7f)) * unit * 0.01f, 0f, 1.02f)
        ERROR -> Motion(sin(t * 40f) * unit * 0.006f * max(0f, 1f - (t % 2.5f)), 0f, 0f, 1f) // short shake
        WORKING -> Motion(0f, 0f, 0f, 1f + 0.006f * breath)
    }
}

/**
 * Draws the selected character and its state effects.
 * - Built-in characters (drawn in code): real facial expressions, blinking and body motion.
 * - Image characters: body/camera motion + glow, ring and particle effects. Their face can't change,
 *   except blinking when an optional eyes-closed layer exists. No lip-sync, no talking mouth.
 */
@Composable
fun CharacterStage(layers: CharacterLayers, state: CharacterState, level: Float, modifier: Modifier = Modifier) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }
    var stateStart by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state) { stateStart = time }

    var blink by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2500, 6000))
            blink = true
            delay(140)
            blink = false
        }
    }
    val streaks = remember {
        val r = Random(7)
        List(16) { Streak(r.nextFloat(), r.nextFloat(), 0.2f + r.nextFloat() * 0.5f, 2f + r.nextFloat() * 14f, 0.05f + r.nextFloat() * 0.12f) }
    }

    Canvas(modifier) {
        val t = time
        val st = t - stateStart
        val unit = min(size.width, size.height)
        drawBackdrop(streaks)
        val base = layers.base
        val m = motionFor(state, st, unit)

        if (layers.vector != null || base == null) {
            // Built-in vector character.
            val c = Offset(size.width / 2, size.height * 0.40f)
            val r = size.width * 0.27f
            drawRing(state, c, r * 1.15f, t, level, onTop = false)
            drawCrown(Offset(c.x, c.y - r * 1.55f), r * 0.55f, if (state == CONFIDENT) 1f else 0.55f + 0.25f * sin(t))
            translate(m.dx, m.dy) {
                rotate(m.rot, c) {
                    scale(m.scale, m.scale, c) {
                        drawVectorCharacter(layers.vector ?: com.ultron.app.core.VectorStyle.CORE, c, r, expressionFor(state, blink, t))
                    }
                }
            }
            drawStateParticles(state, c, r * 1.15f, st, unit)
            if (state == LISTENING) drawVoiceBars(Offset(size.width / 2, size.height * 0.78f), size.width * 0.5f, t, level)
            return@Canvas
        }

        // Image character.
        val iw = base.width.toFloat()
        val ih = base.height.toFloat()
        val s: Float
        val ox: Float
        val oy: Float
        if (layers.baseIsCutout) {
            s = min(size.width * 0.92f / iw, size.height * 0.80f / ih)
            ox = (size.width - iw * s) / 2
            oy = size.height - ih * s
        } else {
            // 4% overscan so motion never reveals the image edge.
            s = max(size.width / iw, size.height / ih) * 1.04f
            ox = (size.width / 2 - FIGURE_X * iw * s).coerceIn(min(0f, size.width - iw * s), 0f)
            oy = (size.height - ih * s) / 2
        }
        val head = Offset(ox + HEAD_X * iw * s, oy + HEAD_Y * ih * s)
        val ringR = RING_R * iw * s
        if (layers.baseIsCutout) {
            drawRing(state, head, ringR, t, level, onTop = false)
            drawCrown(Offset(head.x, head.y - ringR * 1.25f), ringR * 0.5f, if (state == CONFIDENT) 1f else 0.6f)
        }
        val pivot = Offset(ox + FIGURE_X * iw * s, oy + 0.85f * ih * s) // feet/hips: sways look natural
        translate(m.dx, m.dy) {
            rotate(m.rot * 0.5f, pivot) {
                scale(m.scale, m.scale, pivot) {
                    val dst = IntOffset(ox.roundToInt(), oy.roundToInt())
                    val dstSize = IntSize((iw * s).roundToInt(), (ih * s).roundToInt())
                    drawImg(base, dst, dstSize)
                    if (blink) layers.eyesClosed?.let { drawImg(it, dst, dstSize) }
                }
            }
        }
        if (!layers.baseIsCutout) {
            drawRing(state, head, ringR, t, level, onTop = true)
            if (state == CONFIDENT) {
                val crown = Offset(ox + 0.53f * iw * s, oy + 0.085f * ih * s)
                drawCircle(
                    Brush.radialGradient(listOf(UltronColors.Red.copy(alpha = 0.6f), Color.Transparent), crown, ringR * 0.5f),
                    ringR * 0.5f, crown, blendMode = BlendMode.Screen,
                )
            }
        }
        drawStateParticles(state, head, ringR, st, unit)
        if (state == ERROR) drawRect(UltronColors.Red.copy(alpha = 0.18f * max(0f, 1f - st)))
        if (state == LISTENING) drawVoiceBars(Offset(size.width / 2, size.height * 0.78f), size.width * 0.5f, t, level)
    }
}

private fun DrawScope.drawImg(img: ImageBitmap, dst: IntOffset, dstSize: IntSize) =
    drawImage(img, dstOffset = dst, dstSize = dstSize, filterQuality = FilterQuality.High)

/** Black background with a deep-red glow and diagonal brush streaks. */
private fun DrawScope.drawBackdrop(streaks: List<Streak>) {
    drawRect(UltronColors.Black)
    drawRect(
        Brush.radialGradient(
            listOf(UltronColors.DeepRed.copy(alpha = 0.85f), Color.Transparent),
            center = Offset(size.width / 2, size.height * 0.38f), radius = size.height * 0.6f,
        ),
    )
    streaks.forEach { s ->
        val start = Offset(s.x * size.width, s.y * size.height)
        val l = s.len * size.width
        drawLine(UltronColors.Red.copy(alpha = s.alpha), start, Offset(start.x + l * 0.82f, start.y - l * 0.57f), s.width, StrokeCap.Round)
    }
}

/** The glowing ring around the head. onTop = "screen" blend that brightens a ring painted in the image. */
private fun DrawScope.drawRing(state: CharacterState, c: Offset, r: Float, t: Float, level: Float, onTop: Boolean) {
    val red = UltronColors.Red
    val blend = if (onTop) BlendMode.Screen else BlendMode.SrcOver
    val breath = (sin(t * 2 * PI / 4.0).toFloat() + 1f) / 2f
    val strength = when (state) {
        IDLE -> 0.18f + 0.17f * breath
        LISTENING -> 0.55f + 0.4f * level
        THINKING -> 0.35f
        EXPLAINING -> 0.35f + 0.15f * breath
        SUPPORTIVE -> 0.30f + 0.15f * breath
        CONFIDENT, SUCCESS -> 0.85f
        ERROR -> 0.6f
        else -> 0.45f
    }
    val tint = if (state == SUPPORTIVE) Color(0xFFFF5C8A) else red
    drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = strength * 0.5f), Color.Transparent), c, r * 1.6f), r * 1.6f, c, blendMode = blend)
    for (i in 0..2) {
        drawCircle(tint.copy(alpha = strength * (0.55f - i * 0.15f)), r, c, style = Stroke(r * (0.03f + i * 0.04f)), blendMode = blend)
    }
    val box = Size(r * 2.24f, r * 2.24f)
    val tl = Offset(c.x - r * 1.12f, c.y - r * 1.12f)
    when (state) {
        LISTENING -> repeat(2) { k ->
            val p = ((t / 1.4f) + k * 0.5f) % 1f
            drawCircle(red.copy(alpha = (1f - p) * 0.6f), r * (1f + 0.6f * p), c, style = Stroke(r * 0.025f), blendMode = blend)
        }
        THINKING -> repeat(3) { k ->
            drawArc(red.copy(alpha = 0.9f), t * 150f + k * 120f, 40f, false, tl, box, style = Stroke(r * 0.05f, cap = StrokeCap.Round), blendMode = blend)
        }
        WORKING -> drawArc(
            Brush.sweepGradient(listOf(Color.Transparent, red), c), t * 220f, 120f, false, tl, box,
            style = Stroke(r * 0.06f, cap = StrokeCap.Round), blendMode = blend,
        )
        else -> Unit
    }
}

/** Sparkles, hearts, thought dots, check mark or "!" depending on the state. */
private fun DrawScope.drawStateParticles(state: CharacterState, c: Offset, r: Float, st: Float, unit: Float) {
    when (state) {
        THINKING -> repeat(3) { k ->
            val a = ((sin(st * 4f - k * 0.8f) + 1f) / 2f)
            drawCircle(Color.White.copy(alpha = 0.3f + 0.6f * a), unit * 0.012f, Offset(c.x + r * (0.9f + k * 0.18f), c.y - r * (0.9f + k * 0.2f)))
        }
        GREETING, HAPPY, SUCCESS -> {
            val n = if (state == SUCCESS) 10 else 7
            repeat(n) { k ->
                val ang = k * (2 * PI / n) + st * 0.6f
                val rr = r * (1.25f + 0.12f * sin(st * 3f + k))
                val p = Offset(c.x + cos(ang).toFloat() * rr, c.y + sin(ang).toFloat() * rr)
                val tw = (sin(st * 6f + k * 1.7f) + 1f) / 2f
                drawSparkle(p, unit * (0.012f + 0.01f * tw), if (state == SUCCESS) Color(0xFFFFD54F) else Color.White, 0.4f + 0.6f * tw)
            }
            if (state == SUCCESS && st < 2.5f) drawCheck(Offset(c.x + r * 1.1f, c.y - r * 1.1f), unit * 0.05f)
        }
        SUPPORTIVE -> repeat(4) { k ->
            val p = ((st * 0.25f) + k * 0.25f) % 1f
            val pos = Offset(c.x + (k - 1.5f) * r * 0.6f + sin(st + k) * r * 0.1f, c.y + r * 0.6f - p * r * 2.2f)
            drawHeart(pos, unit * 0.022f, Color(0xFFFF5C8A).copy(alpha = (1f - p) * 0.8f))
        }
        ERROR -> if (st < 2.5f) drawBang(Offset(c.x + r * 1.1f, c.y - r * 1.0f), unit * 0.05f)
        else -> Unit
    }
}

private fun DrawScope.drawSparkle(p: Offset, s: Float, color: Color, alpha: Float) {
    val path = Path().apply {
        moveTo(p.x, p.y - s); lineTo(p.x + s * 0.25f, p.y - s * 0.25f); lineTo(p.x + s, p.y); lineTo(p.x + s * 0.25f, p.y + s * 0.25f)
        lineTo(p.x, p.y + s); lineTo(p.x - s * 0.25f, p.y + s * 0.25f); lineTo(p.x - s, p.y); lineTo(p.x - s * 0.25f, p.y - s * 0.25f); close()
    }
    drawPath(path, color.copy(alpha = alpha))
}

private fun DrawScope.drawHeart(p: Offset, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(p.x, p.y + s * 0.9f)
        cubicTo(p.x - s * 1.4f, p.y - s * 0.1f, p.x - s * 0.6f, p.y - s * 1.1f, p.x, p.y - s * 0.35f)
        cubicTo(p.x + s * 0.6f, p.y - s * 1.1f, p.x + s * 1.4f, p.y - s * 0.1f, p.x, p.y + s * 0.9f)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawCheck(p: Offset, s: Float) {
    drawCircle(Color(0xFF2E7D32).copy(alpha = 0.9f), s, p)
    val path = Path().apply { moveTo(p.x - s * 0.45f, p.y); lineTo(p.x - s * 0.1f, p.y + s * 0.35f); lineTo(p.x + s * 0.5f, p.y - s * 0.35f) }
    drawPath(path, Color.White, style = Stroke(s * 0.18f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawBang(p: Offset, s: Float) {
    drawCircle(UltronColors.Red, s, p)
    drawLine(Color.White, Offset(p.x, p.y - s * 0.55f), Offset(p.x, p.y + s * 0.15f), s * 0.2f, StrokeCap.Round)
    drawCircle(Color.White, s * 0.11f, Offset(p.x, p.y + s * 0.45f))
}

fun DrawScope.drawCrown(center: Offset, w: Float, alpha: Float) {
    val h = w * 0.6f
    val l = center.x - w / 2
    val t = center.y - h / 2
    val p = Path().apply {
        moveTo(l, t + h); lineTo(l, t + h * 0.25f); lineTo(l + w * 0.25f, t + h * 0.6f); lineTo(l + w * 0.5f, t)
        lineTo(l + w * 0.75f, t + h * 0.6f); lineTo(l + w, t + h * 0.25f); lineTo(l + w, t + h); close()
    }
    drawPath(p, UltronColors.Red.copy(alpha = alpha.coerceIn(0f, 1f)), style = Stroke(w * 0.07f, join = StrokeJoin.Round))
}

/** Sound bars that follow your real voice level while listening. */
private fun DrawScope.drawVoiceBars(center: Offset, width: Float, t: Float, level: Float) {
    val n = 13
    val gap = width / n
    val maxH = width * 0.16f
    for (i in 0 until n) {
        val wave = (sin(t * 8f + i * 0.7f) + 1f) / 2f
        val h = maxH * (0.15f + 0.85f * level * (0.5f + 0.5f * wave))
        val x = center.x - width / 2 + gap * (i + 0.5f)
        drawLine(UltronColors.Red.copy(alpha = 0.85f), Offset(x, center.y - h / 2), Offset(x, center.y + h / 2), gap * 0.45f, StrokeCap.Round)
    }
}
