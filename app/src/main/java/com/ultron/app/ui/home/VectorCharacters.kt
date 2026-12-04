package com.ultron.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.ultron.app.core.CharacterState
import com.ultron.app.core.VectorStyle
import com.ultron.app.ui.theme.UltronColors
import kotlin.math.sin

/** A facial expression for the built-in characters. The mouth shape is fixed per mood (no talking mouth). */
data class Expression(
    val eyeOpen: Float = 1f,       // 0 closed … 1 open … 1.15 wide
    val happyEyes: Boolean = false, // ^ ^ smiling eyes
    val lookX: Float = 0f,          // -1 left … 1 right
    val lookY: Float = 0f,          // -1 up … 1 down
    val brow: Float = 0f,           // -1 worried/soft … 0 neutral … 1 determined
    val smile: Float = 0.3f,        // -1 frown … 1 big smile
    val blush: Boolean = false,
)

fun expressionFor(state: CharacterState, blink: Boolean, t: Float): Expression {
    val e = when (state) {
        CharacterState.IDLE -> Expression(smile = 0.3f)
        CharacterState.LISTENING -> Expression(eyeOpen = 1.15f, brow = 0.2f, smile = 0.25f)
        CharacterState.THINKING -> Expression(eyeOpen = 0.85f, lookX = -0.7f, lookY = -0.7f, brow = 0.3f, smile = 0f)
        CharacterState.GREETING -> Expression(happyEyes = true, smile = 0.9f, blush = true)
        CharacterState.HAPPY -> Expression(happyEyes = true, smile = 1f, blush = true)
        CharacterState.EXPLAINING -> Expression(lookX = sin(t * 0.8f) * 0.3f, smile = 0.4f, brow = 0.1f)
        CharacterState.SUPPORTIVE -> Expression(eyeOpen = 0.85f, brow = -0.6f, smile = 0.5f, blush = true)
        CharacterState.CONFIDENT -> Expression(eyeOpen = 0.8f, brow = 0.8f, smile = 0.6f)
        CharacterState.SUCCESS -> Expression(happyEyes = true, smile = 1f)
        CharacterState.ERROR -> Expression(brow = -1f, smile = -0.5f)
        CharacterState.WORKING -> Expression(eyeOpen = 0.9f, lookY = 0.6f, brow = 0.4f, smile = 0.1f)
    }
    return if (blink && !e.happyEyes) e.copy(eyeOpen = 0.06f) else e
}

private val Glow = Color(0xFFFF6B6B)

/** Draws one built-in character centred at [c] with size [r]. */
fun DrawScope.drawVectorCharacter(style: VectorStyle, c: Offset, r: Float, e: Expression) {
    when (style) {
        VectorStyle.CORE -> {
            drawCircle(Brush.radialGradient(listOf(Color(0xFF2A0707), Color.Black), c, r), r, c)
            drawCircle(UltronColors.Red, r, c, style = Stroke(r * 0.05f))
            drawCircle(UltronColors.Red.copy(alpha = 0.25f), r * 1.06f, c, style = Stroke(r * 0.08f))
            eyesNeon(c, r, e, spacing = 0.38f, w = 0.24f, h = 0.32f, y = -0.1f)
            mouthLine(c, r, e, y = 0.38f, w = 0.26f)
        }
        VectorStyle.VISOR -> {
            val tl = Offset(c.x - r, c.y - r * 1.05f)
            drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF240606), Color.Black)), tl, Size(r * 2, r * 2.1f), CornerRadius(r * 0.6f))
            drawRoundRect(UltronColors.Red, tl, Size(r * 2, r * 2.1f), CornerRadius(r * 0.6f), style = Stroke(r * 0.05f))
            val vTl = Offset(c.x - r * 0.82f, c.y - r * 0.38f)
            drawRoundRect(Color(0xFF0D0202), vTl, Size(r * 1.64f, r * 0.55f), CornerRadius(r * 0.27f))
            drawRoundRect(UltronColors.Red.copy(alpha = 0.7f), vTl, Size(r * 1.64f, r * 0.55f), CornerRadius(r * 0.27f), style = Stroke(r * 0.03f))
            eyesNeon(c, r, e, spacing = 0.38f, w = 0.36f, h = 0.16f, y = -0.11f)
            mouthLine(c, r, e, y = 0.5f, w = 0.22f)
        }
        VectorStyle.SPIRIT -> {
            val body = Path().apply {
                moveTo(c.x - r, c.y)
                cubicTo(c.x - r, c.y - r * 1.35f, c.x + r, c.y - r * 1.35f, c.x + r, c.y)
                lineTo(c.x + r, c.y + r * 0.85f)
                for (k in 0 until 4) {
                    val x0 = c.x + r - k * r * 0.5f
                    quadraticTo(x0 - r * 0.125f, c.y + r * (if (k % 2 == 0) 1.15f else 0.95f), x0 - r * 0.25f, c.y + r * 0.95f)
                    quadraticTo(x0 - r * 0.375f, c.y + r * 0.75f, x0 - r * 0.5f, c.y + r * 0.9f)
                }
                close()
            }
            drawPath(body, Brush.verticalGradient(listOf(Color(0xFF5A0C0C), Color(0xFF1A0303)), c.y - r, c.y + r))
            drawPath(body, Glow, style = Stroke(r * 0.04f))
            eyesCute(c, r, e)
            mouthLine(c, r, e, y = 0.32f, w = 0.16f)
        }
    }
    if (e.blush) {
        drawCircle(Color(0xFFFF5C8A).copy(alpha = 0.35f), r * 0.11f, Offset(c.x - r * 0.55f, c.y + r * 0.2f))
        drawCircle(Color(0xFFFF5C8A).copy(alpha = 0.35f), r * 0.11f, Offset(c.x + r * 0.55f, c.y + r * 0.2f))
    }
}

/** Glowing neon eyes (Core, Visor). */
private fun DrawScope.eyesNeon(c: Offset, r: Float, e: Expression, spacing: Float, w: Float, h: Float, y: Float) {
    for (side in listOf(-1f, 1f)) {
        val ec = Offset(c.x + side * r * spacing + e.lookX * r * 0.05f, c.y + r * y + e.lookY * r * 0.05f)
        if (e.happyEyes) {
            drawArc(Glow, 200f, 140f, false, Offset(ec.x - r * w / 2, ec.y - r * h / 3), Size(r * w, r * h * 0.8f),
                style = Stroke(r * 0.06f, cap = StrokeCap.Round))
        } else {
            val eh = (r * h * e.eyeOpen).coerceAtLeast(r * 0.02f)
            drawRoundRect(Glow.copy(alpha = 0.35f), Offset(ec.x - r * w / 2 - r * 0.03f, ec.y - eh / 2 - r * 0.03f),
                Size(r * w + r * 0.06f, eh + r * 0.06f), CornerRadius(r * 0.1f))
            drawRoundRect(Glow, Offset(ec.x - r * w / 2, ec.y - eh / 2), Size(r * w, eh), CornerRadius(r * 0.08f))
        }
        brow(ec, side, r, w, h, e)
    }
}

/** Big round eyes with pupils (Spirit). */
private fun DrawScope.eyesCute(c: Offset, r: Float, e: Expression) {
    for (side in listOf(-1f, 1f)) {
        val ec = Offset(c.x + side * r * 0.36f, c.y - r * 0.12f)
        if (e.happyEyes) {
            drawArc(Color.White, 200f, 140f, false, Offset(ec.x - r * 0.14f, ec.y - r * 0.08f), Size(r * 0.28f, r * 0.2f),
                style = Stroke(r * 0.06f, cap = StrokeCap.Round))
        } else {
            val eh = (r * 0.34f * e.eyeOpen).coerceAtLeast(r * 0.02f)
            drawOval(Color.White, Offset(ec.x - r * 0.13f, ec.y - eh / 2), Size(r * 0.26f, eh))
            if (e.eyeOpen > 0.3f) {
                val p = Offset(ec.x + e.lookX * r * 0.05f, ec.y + e.lookY * r * 0.06f)
                drawCircle(Color(0xFF1A0303), r * 0.075f, p)
                drawCircle(Color.White, r * 0.025f, Offset(p.x - r * 0.025f, p.y - r * 0.03f))
            }
        }
        brow(ec, side, r, 0.26f, 0.34f, e)
    }
}

/** Eyebrow angle shows mood: inner end up = soft/worried, inner end down = determined. */
private fun DrawScope.brow(ec: Offset, side: Float, r: Float, w: Float, h: Float, e: Expression) {
    if (e.brow == 0f && !e.happyEyes) return
    val y = ec.y - r * h * 0.85f - r * 0.06f
    val inner = Offset(ec.x - side * r * w * 0.45f, y + e.brow * r * 0.07f)
    val outer = Offset(ec.x + side * r * w * 0.45f, y - e.brow * r * 0.03f)
    drawLine(Glow.copy(alpha = 0.85f), inner, outer, r * 0.04f, StrokeCap.Round)
}

/** Mouth shape fixed per mood: smile, neutral or frown. It does not move with speech. */
private fun DrawScope.mouthLine(c: Offset, r: Float, e: Expression, y: Float, w: Float) {
    val my = c.y + r * y
    val path = Path().apply {
        moveTo(c.x - r * w, my)
        quadraticTo(c.x, my + e.smile * r * 0.22f, c.x + r * w, my)
    }
    drawPath(path, Glow, style = Stroke(r * 0.05f, cap = StrokeCap.Round))
}

/** Small preview used in the Character Studio. */
@Composable
fun VectorPreview(style: VectorStyle, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRect(UltronColors.Black)
        val c = Offset(size.width / 2, size.height * 0.52f)
        drawVectorCharacter(style, c, size.minDimension * 0.33f, Expression(happyEyes = true, smile = 0.8f))
    }
}
