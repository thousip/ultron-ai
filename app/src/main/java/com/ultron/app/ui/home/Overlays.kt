package com.ultron.app.ui.home

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import com.ultron.app.anim.Emote
import com.ultron.app.anim.HandSign
import com.ultron.app.ui.theme.UltronColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val Skin = Color(0xFFFFF1EA)
private val Outline = Color(0xFFFF1E1E)
private val Sweat = Color(0xFF7EC8FF)
private val Gold = Color(0xFFFFD54F)
private val Pink = Color(0xFFFF5C8A)

/** Anime-style symbol near the head. [p] = anchor, [s] = size in pixels, [t] = seconds (for small motion). */
fun DrawScope.drawEmote(e: Emote, p: Offset, s: Float, alpha: Float, t: Float) {
    if (e == Emote.NONE || alpha <= 0.01f) return
    val a = alpha.coerceIn(0f, 1f)
    val bob = sin(t * 3f) * s * 0.06f
    val c = Offset(p.x, p.y + bob)
    when (e) {
        Emote.SWEAT -> drop(Offset(c.x, c.y + abs(sin(t * 1.5f)) * s * 0.15f), s * 0.5f, Sweat.copy(alpha = a))
        Emote.TEAR -> drop(Offset(c.x, c.y + (t * 0.6f % 1f) * s * 0.6f), s * 0.35f, Sweat.copy(alpha = a))
        Emote.ANGER -> for (k in 0 until 4) {
            val ang = k * 90f + 45f
            rotate(ang, c) {
                drawArc(Outline.copy(alpha = a), 200f, 140f, false, Offset(c.x - s * 0.18f, c.y - s * 0.5f), Size(s * 0.36f, s * 0.36f),
                    style = Stroke(s * 0.09f, cap = StrokeCap.Round))
            }
        }
        Emote.QUESTION -> {
            val path = Path().apply {
                moveTo(c.x - s * 0.22f, c.y - s * 0.25f)
                cubicTo(c.x - s * 0.22f, c.y - s * 0.6f, c.x + s * 0.28f, c.y - s * 0.6f, c.x + s * 0.25f, c.y - s * 0.25f)
                cubicTo(c.x + s * 0.22f, c.y - s * 0.02f, c.x, c.y - s * 0.02f, c.x, c.y + s * 0.18f)
            }
            drawPath(path, Color.White.copy(alpha = a), style = Stroke(s * 0.11f, cap = StrokeCap.Round))
            drawCircle(Color.White.copy(alpha = a), s * 0.07f, Offset(c.x, c.y + s * 0.38f))
        }
        Emote.EXCLAIM -> {
            drawLine(Gold.copy(alpha = a), Offset(c.x, c.y - s * 0.5f), Offset(c.x, c.y + s * 0.12f), s * 0.14f, StrokeCap.Round)
            drawCircle(Gold.copy(alpha = a), s * 0.08f, Offset(c.x, c.y + s * 0.38f))
        }
        Emote.ZZZ -> for (k in 0..2) {
            val ph = (t * 0.35f + k / 3f) % 1f
            val z = s * (0.25f + 0.15f * k)
            val o = Offset(c.x + ph * s * 0.6f, c.y - ph * s * 0.9f)
            val path = Path().apply { moveTo(o.x, o.y); lineTo(o.x + z, o.y); lineTo(o.x, o.y + z); lineTo(o.x + z, o.y + z) }
            drawPath(path, Color.White.copy(alpha = a * (1f - ph)), style = Stroke(s * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Emote.SPARKLE -> for (k in 0..2) {
            val tw = (sin(t * 5f + k * 2.1f) + 1f) / 2f
            star4(Offset(c.x + (k - 1) * s * 0.45f, c.y + (if (k == 1) -s * 0.3f else 0f)), s * (0.15f + 0.12f * tw), Color.White.copy(alpha = a * (0.5f + 0.5f * tw)))
        }
        Emote.HEART -> heart(Offset(c.x, c.y - (t * 0.4f % 1f) * s * 0.3f), s * 0.35f * (1f + 0.08f * sin(t * 6f)), Pink.copy(alpha = a))
        Emote.NOTE -> {
            val o = Offset(c.x + sin(t * 2f) * s * 0.1f, c.y)
            drawOval(Color.White.copy(alpha = a), Offset(o.x - s * 0.2f, o.y + s * 0.1f), Size(s * 0.24f, s * 0.18f))
            drawLine(Color.White.copy(alpha = a), Offset(o.x + s * 0.03f, o.y + s * 0.18f), Offset(o.x + s * 0.03f, o.y - s * 0.4f), s * 0.06f)
            drawLine(Color.White.copy(alpha = a), Offset(o.x + s * 0.03f, o.y - s * 0.4f), Offset(o.x + s * 0.25f, o.y - s * 0.25f), s * 0.07f, StrokeCap.Round)
        }
        Emote.BULB -> {
            for (k in 0 until 5) {
                val ang = (-150 + k * 30) * PI / 180
                val d1 = s * 0.38f
                val d2 = s * (0.5f + 0.05f * sin(t * 6f))
                drawLine(Gold.copy(alpha = a), Offset(c.x + cos(ang).toFloat() * d1, c.y + sin(ang).toFloat() * d1),
                    Offset(c.x + cos(ang).toFloat() * d2, c.y + sin(ang).toFloat() * d2), s * 0.05f, StrokeCap.Round)
            }
            drawCircle(Gold.copy(alpha = a), s * 0.25f, c)
            drawRoundRect(Color.White.copy(alpha = a), Offset(c.x - s * 0.1f, c.y + s * 0.22f), Size(s * 0.2f, s * 0.14f), CornerRadius(s * 0.03f))
        }
        Emote.STAR -> {
            val k = 1f + 0.15f * sin(t * 7f)
            star5(c, s * 0.32f * k, Gold.copy(alpha = a))
        }
        Emote.DOTS -> for (k in 0..2) {
            val on = (sin(t * 4f - k * 0.9f) + 1f) / 2f
            drawCircle(Color.White.copy(alpha = a * (0.3f + 0.7f * on)), s * 0.08f, Offset(c.x + (k - 1) * s * 0.25f, c.y))
        }
        Emote.CHECK -> {
            drawCircle(Color(0xFF2E7D32).copy(alpha = a * 0.95f), s * 0.32f, c)
            val path = Path().apply { moveTo(c.x - s * 0.15f, c.y); lineTo(c.x - s * 0.03f, c.y + s * 0.12f); lineTo(c.x + s * 0.17f, c.y - s * 0.12f) }
            drawPath(path, Color.White.copy(alpha = a), style = Stroke(s * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Emote.CROSS -> {
            drawCircle(Outline.copy(alpha = a), s * 0.32f, c)
            val d = s * 0.13f
            drawLine(Color.White.copy(alpha = a), Offset(c.x - d, c.y - d), Offset(c.x + d, c.y + d), s * 0.07f, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = a), Offset(c.x + d, c.y - d), Offset(c.x - d, c.y + d), s * 0.07f, StrokeCap.Round)
        }
        Emote.BLUSH -> for (k in 0..2) {
            val x = c.x + (k - 1) * s * 0.14f
            drawLine(Pink.copy(alpha = a), Offset(x + s * 0.05f, c.y - s * 0.08f), Offset(x - s * 0.05f, c.y + s * 0.08f), s * 0.04f, StrokeCap.Round)
        }
        Emote.NONE -> Unit
    }
}

/** Soft cheek blush (for any character). */
fun DrawScope.drawBlush(p: Offset, s: Float, alpha: Float) {
    if (alpha <= 0.02f) return
    drawOval(Pink.copy(alpha = 0.35f * alpha.coerceIn(0f, 1f)), Offset(p.x - s, p.y - s * 0.45f), Size(s * 2, s * 0.9f))
}

/**
 * A gesture hand sign. A flat picture has no separate arms, so gestures appear as these animated
 * signs beside the character while the body moves. [mirror] flips it for the left side.
 */
fun DrawScope.drawHand(sign: HandSign, c: Offset, s: Float, angle: Float, mirror: Boolean, alpha: Float, t: Float) {
    if (sign == HandSign.NONE || alpha <= 0.02f) return
    val a = alpha.coerceIn(0f, 1f)
    if (sign == HandSign.HEART) {
        heart(c, s * 0.42f, Pink.copy(alpha = a))
        heart(c, s * 0.42f, Color.White.copy(alpha = a), stroke = s * 0.05f)
        return
    }
    // Which fingers are up: index, middle, ring, little. Thumb: 0 tucked, 1 out, 2 up.
    val (fingers, thumb) = when (sign) {
        HandSign.WAVE, HandSign.OPEN_PALM, HandSign.CHEST -> booleanArrayOf(true, true, true, true) to 1
        HandSign.THUMBS_UP -> booleanArrayOf(false, false, false, false) to 2
        HandSign.POINT, HandSign.CHIN -> booleanArrayOf(true, false, false, false) to 0
        HandSign.PEACE -> booleanArrayOf(true, true, false, false) to 0
        HandSign.FIST -> booleanArrayOf(false, false, false, false) to 0
        else -> booleanArrayOf(true, true, true, true) to 1
    }
    val fill = Skin.copy(alpha = a * (if (sign == HandSign.CHEST) 0.75f else 0.95f))
    val line = Outline.copy(alpha = a)
    val sw = s * 0.045f
    scale(if (mirror) -1f else 1f, 1f, c) {
        rotate(if (mirror) -angle else angle, Offset(c.x, c.y + s * 0.3f)) {
            val pw = s * 0.5f
            val ph = s * 0.42f
            val pTop = c.y - ph * 0.3f
            // fingers
            val fw = pw / 4.4f
            for (k in 0 until 4) {
                val fx = c.x - pw / 2 + fw * 0.2f + k * (fw * 1.08f)
                val up = fingers[k]
                val fh = if (up) s * (0.36f - abs(k - 1.2f) * 0.04f) else s * 0.12f
                val r = Offset(fx, pTop - fh + fw * 0.4f)
                drawRoundRect(fill, r, Size(fw, fh + fw * 0.6f), CornerRadius(fw / 2))
                drawRoundRect(line, r, Size(fw, fh + fw * 0.6f), CornerRadius(fw / 2), style = Stroke(sw))
            }
            // palm
            val pr = Offset(c.x - pw / 2, pTop)
            drawRoundRect(fill, pr, Size(pw, ph), CornerRadius(pw * 0.28f))
            drawRoundRect(line, pr, Size(pw, ph), CornerRadius(pw * 0.28f), style = Stroke(sw))
            // thumb
            when (thumb) {
                1 -> rotate(-40f, Offset(c.x - pw / 2, c.y + ph * 0.2f)) {
                    val tr = Offset(c.x - pw / 2 - fw * 1.6f, c.y)
                    drawRoundRect(fill, tr, Size(fw * 2.2f, fw * 1.1f), CornerRadius(fw / 2))
                    drawRoundRect(line, tr, Size(fw * 2.2f, fw * 1.1f), CornerRadius(fw / 2), style = Stroke(sw))
                }
                2 -> {
                    val tr = Offset(c.x - pw / 2 + fw * 0.2f, pTop - s * 0.42f)
                    drawRoundRect(fill, tr, Size(fw * 1.25f, s * 0.5f), CornerRadius(fw * 0.6f))
                    drawRoundRect(line, tr, Size(fw * 1.25f, s * 0.5f), CornerRadius(fw * 0.6f), style = Stroke(sw))
                }
                else -> Unit
            }
        }
        // motion lines for waving
        if (sign == HandSign.WAVE) for (k in 0..1) {
            val rr = s * (0.65f + k * 0.15f)
            drawArc(Color.White.copy(alpha = a * (0.6f - k * 0.2f) * (0.5f + 0.5f * abs(sin(t * 7f)))), -60f, 50f, false,
                Offset(c.x - rr, c.y - rr * 0.7f), Size(rr * 2, rr * 2), style = Stroke(s * 0.035f, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.drop(c: Offset, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(c.x, c.y - s)
        cubicTo(c.x + s * 0.2f, c.y - s * 0.4f, c.x + s * 0.55f, c.y, c.x + s * 0.4f, c.y + s * 0.35f)
        cubicTo(c.x + s * 0.2f, c.y + s * 0.65f, c.x - s * 0.2f, c.y + s * 0.65f, c.x - s * 0.4f, c.y + s * 0.35f)
        cubicTo(c.x - s * 0.55f, c.y, c.x - s * 0.2f, c.y - s * 0.4f, c.x, c.y - s)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.heart(p: Offset, s: Float, color: Color, stroke: Float = 0f) {
    val path = Path().apply {
        moveTo(p.x, p.y + s * 0.9f)
        cubicTo(p.x - s * 1.4f, p.y - s * 0.1f, p.x - s * 0.6f, p.y - s * 1.1f, p.x, p.y - s * 0.35f)
        cubicTo(p.x + s * 0.6f, p.y - s * 1.1f, p.x + s * 1.4f, p.y - s * 0.1f, p.x, p.y + s * 0.9f)
        close()
    }
    if (stroke > 0f) drawPath(path, color, style = Stroke(stroke)) else drawPath(path, color)
}

private fun DrawScope.star4(p: Offset, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(p.x, p.y - s); lineTo(p.x + s * 0.25f, p.y - s * 0.25f); lineTo(p.x + s, p.y); lineTo(p.x + s * 0.25f, p.y + s * 0.25f)
        lineTo(p.x, p.y + s); lineTo(p.x - s * 0.25f, p.y + s * 0.25f); lineTo(p.x - s, p.y); lineTo(p.x - s * 0.25f, p.y - s * 0.25f); close()
    }
    drawPath(path, color)
}

private fun DrawScope.star5(c: Offset, r: Float, color: Color) {
    val path = Path()
    for (k in 0 until 10) {
        val rr = if (k % 2 == 0) r else r * 0.45f
        val ang = -PI / 2 + k * PI / 5
        val x = c.x + cos(ang).toFloat() * rr
        val y = c.y + sin(ang).toFloat() * rr
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}
