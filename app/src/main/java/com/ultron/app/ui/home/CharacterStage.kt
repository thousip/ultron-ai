package com.ultron.app.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ultron.app.core.CharacterLayers
import com.ultron.app.core.CharacterState
import com.ultron.app.ui.theme.UltronColors
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Where things are in the character image, as fractions of its width/height.
 * Tuned to the owner's red/black mockup (ring around the head, figure slightly left of centre).
 * Other images still work; the ring just may not sit exactly around the head.
 */
private const val FIGURE_X = 0.48f
private const val HEAD_X = 0.50f
private const val HEAD_Y = 0.204f
private const val RING_R = 0.225f

private data class Streak(val x: Float, val y: Float, val len: Float, val width: Float, val alpha: Float)

/**
 * Draws the character and its state effects.
 * - Flat image ("scene mode"): fills the screen like a wallpaper; the ring effect glows over the painted ring.
 * - Cut-out image (transparent background): ULTRON draws its own background, ring and crown behind it.
 * Blinking and mouth movement only happen when the matching layer images exist.
 */
@Composable
fun CharacterStage(layers: CharacterLayers, state: CharacterState, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "stage")
    val breath by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(4000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
    )
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "spin")
    val pulse by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(240, easing = LinearEasing), RepeatMode.Reverse), label = "pulse",
    )
    val ripple by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "ripple")

    var eyesClosed by remember { mutableStateOf(false) }
    var mouthOpen by remember { mutableStateOf(false) }

    // Natural blinking: random gaps of 2.5–6 s, each blink 140 ms. Only if an eyes-closed layer exists.
    LaunchedEffect(layers.eyesClosed) {
        eyesClosed = false
        if (layers.eyesClosed != null) {
            while (true) {
                delay(Random.nextLong(2500, 6000))
                eyesClosed = true
                delay(140)
                eyesClosed = false
            }
        }
    }
    // Approximate mouth movement while speaking. Only if a mouth-open layer exists.
    LaunchedEffect(state, layers.mouthOpen) {
        mouthOpen = false
        if (state == CharacterState.SPEAKING && layers.mouthOpen != null) {
            while (true) {
                delay(Random.nextLong(90, 200))
                mouthOpen = !mouthOpen
            }
        }
    }

    val streaks = remember {
        val r = Random(7)
        List(16) { Streak(r.nextFloat(), r.nextFloat(), 0.2f + r.nextFloat() * 0.5f, 2f + r.nextFloat() * 14f, 0.05f + r.nextFloat() * 0.12f) }
    }

    Canvas(modifier) {
        drawBackdrop(streaks)
        val base = layers.base
        if (base == null) {
            // No character chosen yet: show the ring and crown alone.
            val c = Offset(size.width / 2, size.height * 0.40f)
            val r = size.width * 0.27f
            drawRing(state, c, r, breath, spin, pulse, ripple, onTop = false)
            drawCrown(Offset(c.x, c.y - r * 1.35f), r * 0.55f, 0.6f + 0.3f * breath)
            return@Canvas
        }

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
            s = max(size.width / iw, size.height / ih)
            ox = (size.width / 2 - FIGURE_X * iw * s).coerceIn(min(0f, size.width - iw * s), 0f)
            oy = (size.height - ih * s) / 2
        }
        val head = Offset(ox + HEAD_X * iw * s, oy + HEAD_Y * ih * s)
        val ringR = RING_R * iw * s

        if (layers.baseIsCutout) {
            drawRing(state, head, ringR, breath, spin, pulse, ripple, onTop = false)
            drawCrown(Offset(head.x, head.y - ringR * 1.25f), ringR * 0.5f, 0.6f + 0.3f * breath)
        }

        // Breathing: a very gentle scale around the chest.
        val b = 1f + 0.010f * breath
        val chest = Offset(ox + FIGURE_X * iw * s, oy + 0.55f * ih * s)
        scale(b, b, chest) {
            val dst = IntOffset(ox.roundToInt(), oy.roundToInt())
            val dstSize = IntSize((iw * s).roundToInt(), (ih * s).roundToInt())
            drawLayer(base, dst, dstSize)
            if (eyesClosed) layers.eyesClosed?.let { drawLayer(it, dst, dstSize) }
            if (mouthOpen) layers.mouthOpen?.let { drawLayer(it, dst, dstSize) }
        }

        if (!layers.baseIsCutout) {
            drawRing(state, head, ringR, breath, spin, pulse, ripple, onTop = true)
        }
        if (state == CharacterState.LISTENING || state == CharacterState.SPEAKING) {
            drawVoiceBars(Offset(size.width / 2, size.height * 0.80f), size.width * 0.5f, spin, pulse, state)
        }
    }
}

private fun DrawScope.drawLayer(img: ImageBitmap, dst: IntOffset, dstSize: IntSize) {
    drawImage(img, dstOffset = dst, dstSize = dstSize, filterQuality = FilterQuality.High)
}

/** Black background with a deep-red glow and diagonal brush streaks. */
private fun DrawScope.drawBackdrop(streaks: List<Streak>) {
    drawRect(UltronColors.Black)
    drawRect(
        Brush.radialGradient(
            listOf(UltronColors.DeepRed.copy(alpha = 0.85f), Color.Transparent),
            center = Offset(size.width / 2, size.height * 0.38f),
            radius = size.height * 0.6f,
        ),
    )
    streaks.forEach { st ->
        val start = Offset(st.x * size.width, st.y * size.height)
        val l = st.len * size.width
        drawLine(
            UltronColors.Red.copy(alpha = st.alpha), start, Offset(start.x + l * 0.82f, start.y - l * 0.57f),
            strokeWidth = st.width, cap = StrokeCap.Round,
        )
    }
}

/**
 * The glowing ring around the head. Its look changes with the state.
 * onTop = true draws with a "screen" blend so it brightens the ring painted in the image.
 */
private fun DrawScope.drawRing(
    state: CharacterState, c: Offset, r: Float,
    breath: Float, spin: Float, pulse: Float, ripple: Float, onTop: Boolean,
) {
    val red = UltronColors.Red
    val blend = if (onTop) BlendMode.Screen else BlendMode.SrcOver
    val strength = when (state) {
        CharacterState.IDLE -> 0.18f + 0.17f * breath
        CharacterState.LISTENING -> 0.70f
        CharacterState.THINKING -> 0.35f
        CharacterState.SPEAKING -> 0.30f + 0.45f * pulse
        CharacterState.WORKING -> 0.45f
    }
    drawCircle(
        Brush.radialGradient(listOf(red.copy(alpha = strength * 0.5f), Color.Transparent), center = c, radius = r * 1.6f),
        radius = r * 1.6f, center = c, blendMode = blend,
    )
    for (i in 0..2) {
        drawCircle(
            red.copy(alpha = strength * (0.55f - i * 0.15f)), radius = r, center = c,
            style = Stroke(width = r * (0.03f + i * 0.04f)), blendMode = blend,
        )
    }
    val arcBox = Size(r * 2.24f, r * 2.24f)
    val arcTopLeft = Offset(c.x - r * 1.12f, c.y - r * 1.12f)
    when (state) {
        CharacterState.LISTENING -> repeat(2) { k ->
            val p = (ripple + k * 0.5f) % 1f
            drawCircle(
                red.copy(alpha = (1f - p) * 0.6f), radius = r * (1f + 0.6f * p), center = c,
                style = Stroke(r * 0.025f), blendMode = blend,
            )
        }
        CharacterState.THINKING -> repeat(3) { k ->
            drawArc(
                red.copy(alpha = 0.9f), startAngle = spin + k * 120f, sweepAngle = 40f, useCenter = false,
                topLeft = arcTopLeft, size = arcBox, style = Stroke(r * 0.05f, cap = StrokeCap.Round), blendMode = blend,
            )
        }
        CharacterState.WORKING -> drawArc(
            Brush.sweepGradient(listOf(Color.Transparent, red), center = c),
            startAngle = spin * 1.5f, sweepAngle = 120f, useCenter = false,
            topLeft = arcTopLeft, size = arcBox, style = Stroke(r * 0.06f, cap = StrokeCap.Round), blendMode = blend,
        )
        else -> Unit
    }
}

private fun DrawScope.drawCrown(center: Offset, w: Float, alpha: Float) {
    val h = w * 0.6f
    val l = center.x - w / 2
    val t = center.y - h / 2
    val p = Path().apply {
        moveTo(l, t + h); lineTo(l, t + h * 0.25f); lineTo(l + w * 0.25f, t + h * 0.6f); lineTo(l + w * 0.5f, t)
        lineTo(l + w * 0.75f, t + h * 0.6f); lineTo(l + w, t + h * 0.25f); lineTo(l + w, t + h); close()
    }
    drawPath(p, UltronColors.Red.copy(alpha = alpha), style = Stroke(width = w * 0.07f, join = StrokeJoin.Round))
}

/** Sound bars under the character while listening or speaking. */
private fun DrawScope.drawVoiceBars(center: Offset, width: Float, spin: Float, pulse: Float, state: CharacterState) {
    val n = 13
    val gap = width / n
    val maxH = width * 0.16f
    for (i in 0 until n) {
        val phase = Math.toRadians((spin * 2 + i * 37).toDouble())
        val amp = if (state == CharacterState.SPEAKING) 0.35f + 0.65f * pulse else 0.5f
        val h = maxH * (0.25f + 0.75f * amp * ((sin(phase).toFloat() + 1f) / 2f))
        val x = center.x - width / 2 + gap * (i + 0.5f)
        drawLine(
            UltronColors.Red.copy(alpha = 0.85f), Offset(x, center.y - h / 2), Offset(x, center.y + h / 2),
            strokeWidth = gap * 0.45f, cap = StrokeCap.Round,
        )
    }
}
