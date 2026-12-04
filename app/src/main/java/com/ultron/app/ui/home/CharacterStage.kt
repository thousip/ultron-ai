package com.ultron.app.ui.home

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import com.ultron.app.anim.AnimClip
import com.ultron.app.anim.AnimContext
import com.ultron.app.anim.AnimationController
import com.ultron.app.anim.AnimationLibrary
import com.ultron.app.anim.HandSign
import com.ultron.app.anim.MeshWarp
import com.ultron.app.anim.Pose
import com.ultron.app.anim.Rig
import com.ultron.app.core.AnimCue
import com.ultron.app.core.CharacterLayers
import com.ultron.app.core.CharacterState
import com.ultron.app.core.CharacterState.CONFIDENT
import com.ultron.app.core.CharacterState.ERROR
import com.ultron.app.core.CharacterState.EXPLAINING
import com.ultron.app.core.CharacterState.IDLE
import com.ultron.app.core.CharacterState.LISTENING
import com.ultron.app.core.CharacterState.SUCCESS
import com.ultron.app.core.CharacterState.SUPPORTIVE
import com.ultron.app.core.CharacterState.THINKING
import com.ultron.app.core.CharacterState.WORKING
import com.ultron.app.core.VectorStyle
import com.ultron.app.ui.theme.UltronColors
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Where the figure stands in a full picture (fraction of width). */
private const val FIGURE_X = 0.48f
private const val BODY_COLS = 24
private const val HEAD_GRID = 36

private data class Streak(val x: Float, val y: Float, val len: Float, val width: Float, val alpha: Float)

/** A Studio preview request. [seq] changes for every tap. clip = play that clip; random = any library clip; neither = idle. */
data class AnimPreview(val seq: Int, val clip: AnimClip? = null, val random: Boolean = false)

/**
 * Draws the selected character, animated by the shared engine ([AnimationController]).
 * - Built-in characters: drawn in code, real expressions + body motion.
 * - Your image: the ORIGINAL picture, bent by a mesh (blink, brows, mouth corners, head, shoulders, body).
 * - Every character: symbols and gesture hand signs on top. No lip-sync, no talking mouth.
 */
@Composable
fun CharacterStage(
    layers: CharacterLayers,
    state: CharacterState,
    level: Float,
    modifier: Modifier = Modifier,
    cue: AnimCue = AnimCue(),
    speaking: Boolean = false,
    intensity: Float = 1f,
    speed: Float = 1f,
    preview: AnimPreview? = null,
    onClip: ((AnimClip) -> Unit)? = null,
) {
    val controller = remember { AnimationController(seed = System.nanoTime()) }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        var last = start
        while (true) withFrameNanos {
            // ~30 frames per second: smooth enough, kinder to the battery.
            if (it - last >= 30_000_000L) {
                last = it
                time = (it - start) / 1_000_000_000f
            }
        }
    }
    controller.intensity = intensity
    controller.speed = speed
    controller.speaking = speaking && preview == null
    controller.autoIdle = preview == null || (preview.clip == null && !preview.random)

    LaunchedEffect(state, cue.seq, preview == null) {
        if (preview == null) {
            val cat = if (state == IDLE || state == LISTENING) null else cue.category
            onClip?.invoke(controller.react(AnimContext(state, cat, cue.question), time))
        }
    }
    LaunchedEffect(preview?.seq) {
        val p = preview ?: return@LaunchedEffect
        when {
            p.clip != null -> controller.play(p.clip, time)
            p.random -> controller.play(AnimationLibrary.all.random(), time)
            else -> controller.react(AnimContext(IDLE), time)
        }
        onClip?.invoke(controller.clip)
    }

    val streaks = remember {
        val r = Random(7)
        List(16) { Streak(r.nextFloat(), r.nextFloat(), 0.2f + r.nextFloat() * 0.5f, 2f + r.nextFloat() * 14f, 0.05f + r.nextFloat() * 0.12f) }
    }

    // Image character resources (made once per image / face points).
    val base = layers.base
    val bmp = remember(base) { base?.asAndroidBitmap() }
    val rig = layers.rig ?: Rig.guess(cutout = layers.baseIsCutout)
    val warp = remember(bmp, rig, layers.baseIsCutout) {
        bmp?.let { MeshWarp(it.width.toFloat(), it.height.toFloat(), rig, layers.baseIsCutout) }
    }
    val bodyRows = remember(bmp) { bmp?.let { (BODY_COLS * it.height / it.width.toFloat()).roundToInt().coerceIn(8, 60) } ?: 8 }
    val patchBmp = remember(bmp, warp) {
        if (bmp == null || warp == null) null else {
            val p = warp.patch
            Bitmap.createBitmap(bmp, p[0], p[1], p[2] - p[0], p[3] - p[1])
        }
    }
    val bodyVerts = remember(bodyRows) { FloatArray((BODY_COLS + 1) * (bodyRows + 1) * 2) }
    val headVerts = remember { FloatArray((HEAD_GRID + 1) * (HEAD_GRID + 1) * 2) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }

    Canvas(modifier) {
        val t = time
        controller.tick(t)
        val loopClip = preview?.clip
        if (loopClip != null && controller.clipEnded(t - 1.2f)) controller.play(loopClip, t) // loop previews
        val pose = controller.pose(t)
        val unit = min(size.width, size.height)
        drawBackdrop(streaks)

        if (bmp == null || warp == null || patchBmp == null) {
            // ---------- built-in vector character ----------
            val c = Offset(size.width / 2, size.height * 0.40f)
            val r = size.width * 0.27f
            drawRing(state, c, r * 1.15f, t, level, onTop = false)
            drawCrown(Offset(c.x, c.y - r * 1.55f), r * 0.55f, if (state == CONFIDENT) 1f else 0.55f + 0.25f * sin(t))
            val dx = pose.headTurn * 0.08f * r
            val dy = (pose.headNod * 0.12f - pose.bounce * 0.1f) * r
            val sc = 1f + 0.012f * pose.breathe
            translate(dx, dy) {
                rotate(pose.headTilt + pose.lean, Offset(c.x, c.y + r)) {
                    scale(sc, sc, c) { drawVectorCharacter(layers.vector ?: VectorStyle.CORE, c, r, faceFromPose(pose)) }
                }
            }
            val head = Offset(c.x + dx, c.y + dy)
            drawOverlays(pose, t, head, r, Offset(head.x, head.y + 1.1f * r), Offset(head.x, head.y + 0.4f * r), 1.45f, emptyList())
            if (state == LISTENING) drawVoiceBars(Offset(size.width / 2, size.height * 0.78f), size.width * 0.5f, t, level)
            return@Canvas
        }

        // ---------- your image, animated by mesh deformation ----------
        val iw = bmp.width.toFloat()
        val ih = bmp.height.toFloat()
        val s: Float
        val ox: Float
        val oy: Float
        if (layers.baseIsCutout) {
            s = min(size.width * 0.92f / iw, size.height * 0.80f / ih)
            ox = (size.width - iw * s) / 2
            oy = size.height - ih * s
        } else {
            s = max(size.width / iw, size.height / ih) * 1.04f // overscan: edges never show while moving
            ox = (size.width / 2 - FIGURE_X * iw * s).coerceIn(min(0f, size.width - iw * s), 0f)
            oy = (size.height - ih * s) / 2
        }
        fun scr(p: Pair<Float, Float>) = Offset(ox + p.first * s, oy + p.second * s)
        val head = scr(warp.headCenter(pose))
        val headR = warp.r * s
        val ringR = headR * 1.7f
        if (layers.baseIsCutout) {
            drawRing(state, head, ringR, t, level, onTop = false)
            drawCrown(Offset(head.x, head.y - ringR * 1.25f), ringR * 0.5f, if (state == CONFIDENT) 1f else 0.6f)
        }
        warp.bodyMesh(pose, BODY_COLS, bodyRows, bodyVerts)
        warp.headMesh(pose, HEAD_GRID, HEAD_GRID, headVerts)
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            nc.save()
            nc.translate(ox, oy)
            nc.scale(s, s)
            nc.drawBitmapMesh(bmp, BODY_COLS, bodyRows, bodyVerts, 0, null, 0, paint)
            nc.drawBitmapMesh(patchBmp, HEAD_GRID, HEAD_GRID, headVerts, 0, null, 0, paint)
            nc.restore()
        }
        if (!layers.baseIsCutout) drawRing(state, head, ringR, t, level, onTop = true)
        val eyes = listOf(
            Triple(scr(warp.eye(0, pose)), rig.eyeLSize, warp.eyeRadius * s),
            Triple(scr(warp.eye(1, pose)), rig.eyeRSize, warp.eyeRadius * s),
        )
        val mouth = scr(warp.point(rig.mouthX * iw, rig.mouthY * ih, pose))
        drawOverlays(pose, t, head, headR, scr(warp.neck(pose)), mouth, 2.0f, eyes)
        if (state == ERROR) drawRect(UltronColors.Red.copy(alpha = 0.18f * max(0f, 1f - (t % 3f))))
        if (state == LISTENING) drawVoiceBars(Offset(size.width / 2, size.height * 0.78f), size.width * 0.5f, t, level)
    }
}

/** Blush, symbol and hand sign, placed around the (moving) head and neck. */
private fun DrawScope.drawOverlays(
    pose: Pose, t: Float, head: Offset, r: Float, neck: Offset, mouth: Offset, spread: Float,
    eyes: List<Triple<Offset, Float, Float>>,
) {
    // Blush on the cheeks (image: under each eye; built-ins draw their own).
    eyes.forEach { (e, sz, er) -> drawBlush(Offset(e.x, e.y + er * 1.2f), er * 0.9f * sz, pose.blush) }
    // Symbol near the top of the head, on the side with more room.
    val dir = if (head.x < size.width * 0.6f) 1f else -1f
    val ep = Offset((head.x + dir * r * 0.95f).coerceIn(size.width * 0.1f, size.width * 0.9f), head.y - r * 0.95f)
    val emoteSpot = if (pose.emote == com.ultron.app.anim.Emote.TEAR && eyes.isNotEmpty()) {
        val e = eyes.maxBy { it.second }
        Offset(e.first.x, e.first.y + e.third * 1.5f)
    } else ep
    drawEmote(pose.emote, emoteSpot, r * 0.7f, pose.emoteAlpha, t)
    // Gesture hand sign.
    if (pose.hand != HandSign.NONE && pose.handAlpha > 0.02f) {
        val anchor = when {
            pose.hand == HandSign.CHEST -> Offset(neck.x, neck.y + r * 1.2f)
            pose.hand == HandSign.CHIN -> Offset(mouth.x + pose.handSide * r * 0.15f, mouth.y + r * 0.5f)
            else -> Offset(neck.x + pose.handSide * r * spread, neck.y + r * 0.9f - pose.handLift * r * 1.3f)
        }
        val a = Offset(anchor.x.coerceIn(size.width * 0.12f, size.width * 0.88f), anchor.y.coerceIn(size.height * 0.1f, size.height * 0.85f))
        drawHand(pose.hand, a, r * 0.75f * pose.handScale, pose.handAngle, pose.handSide < 0, pose.handAlpha, t)
    }
}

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
