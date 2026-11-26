package com.nubo.pet.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.nubo.pet.Look
import com.nubo.pet.Mood
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Nubo en 3D (modelado procedural): el cuerpo es un elipsoide iluminado (luz, sombra, oclusión, brillo especular
 * y dispersión cálida en los bordes). Ojos, boca, mofletes, branquias, patas y cola están colocados SOBRE la superficie
 * en coordenadas 3D, se giran con la cabeza (yaw/pitch) y se proyectan; lo que queda detrás se dibuja primero.
 */
private val INK3 = Color(0xFF2B2440)

private fun Color.mixWith(o: Color, t: Float) = Color(red + (o.red - red) * t, green + (o.green - green) * t, blue + (o.blue - blue) * t, alpha)
private fun Color.lit(t: Float) = mixWith(Color.White, t)
private fun Color.shade(t: Float) = mixWith(Color.Black, t)

private class P3(val x: Float, val y: Float, val z: Float, val nz: Float)

private fun rot(x0: Float, y0: Float, z0: Float, yaw: Float, pitch: Float): FloatArray {
    val cy = cos(yaw); val sy = sin(yaw)
    val x = x0 * cy + z0 * sy; var z = -x0 * sy + z0 * cy
    val cp = cos(pitch); val sp = sin(pitch)
    val y = y0 * cp - z * sp; z = y0 * sp + z * cp
    return floatArrayOf(x, y, z)
}

/** Punto de la superficie (u: azimut, 0 = de frente; v: elevación, + arriba). */
private fun surf(cx: Float, cy: Float, rx: Float, ry: Float, rz: Float, u: Float, v: Float, yaw: Float, pitch: Float): P3 {
    val dx = sin(u) * cos(v); val dy = -sin(v); val dz = cos(u) * cos(v)
    val p = rot(dx * rx, dy * ry, dz * rz, yaw, pitch)
    val n = rot(dx, dy, dz, yaw, pitch)
    return P3(cx + p[0], cy + p[1], p[2], n[2])
}

private fun DrawScope.ball(cx: Float, cy: Float, rx: Float, ry: Float, base: Color) {
    val brush = Brush.radialGradient(
        0f to base.lit(0.55f), 0.3f to base.lit(0.18f), 0.72f to base, 1f to base.shade(0.38f),
        center = Offset(cx - rx * 0.32f, cy - ry * 0.38f), radius = max(rx, ry) * 1.25f,
    )
    drawOval(brush, Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
}

private fun heart(cx: Float, cy: Float, s: Float) = Path().apply {
    moveTo(cx, cy + s * 0.35f)
    cubicTo(cx - s * 1.1f, cy - s * 0.35f, cx - s * 0.45f, cy - s * 1.05f, cx, cy - s * 0.45f)
    cubicTo(cx + s * 0.45f, cy - s * 1.05f, cx + s * 1.1f, cy - s * 0.35f, cx, cy + s * 0.35f); close()
}

fun DrawScope.drawNubo3D(
    look: Look, mood: Mood, level: Int, b: Float, st: Float, spin: Float, walking: Boolean,
    blink: Float, squash: Float, hop: Float, tx: Float, ty: Float, waveT: Float = 0f,
) {
    val yaw = tx * 0.55f
    val pitch = ty * 0.28f
    val stage = when { level >= 6 -> 1f; level >= 3 -> 0.9f; else -> 0.8f }
    val R = size.minDimension * 0.30f * stage
    val twoPi = (2 * PI).toFloat()
    val bob = if (walking) abs(sin(st * twoPi)) * R * 0.1f else b * R * 0.025f
    val ground = center.y + R * 1.02f
    val cx = center.x
    val cy = center.y - bob - min(hop, 1.6f) * R * 0.35f
    val rx = R * (1.08f + 0.02f * b + 0.12f * squash)
    val ry = R * (0.93f - 0.02f * b - 0.12f * squash)
    val rz = R * 0.95f
    val base = Color(look.color)
    val gill = if (look.ears == 5) base.mixWith(Color(0xFFE8558A), 0.65f) else base.shade(0.2f)
    fun s(u: Float, v: Float) = surf(cx, cy, rx, ry, rz, u, v, yaw, pitch)

    // sombra de contacto suave
    scale(1f, 0.16f, pivot = Offset(cx, ground)) {
        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.3f * (1 - min(hop, 1f) * 0.5f)), Color.Transparent), Offset(cx, ground), R * 1.1f),
            R * 1.1f, Offset(cx, ground))
    }
    // aura de evolución
    if (level >= 6) for (i in 0 until 6) {
        val a = Math.toRadians((spin + i * 60f).toDouble())
        drawPath(starPath(cx + cos(a).toFloat() * R * 1.5f, cy + sin(a).toFloat() * R * 1.2f, R * 0.07f, R * 0.03f), Color(0xFFFFE38A).copy(alpha = 0.6f + 0.4f * b))
    }

    // ---- piezas con profundidad (de atrás a delante)
    val parts = ArrayList<Pair<Float, () -> Unit>>()

    // cola (ajolote): sale de la espalda hacia atrás-derecha
    if (look.ears == 5) {
        val tb = s(2.4f, -0.35f)
        val tp = rot(R * 1.25f, -R * 0.35f + (b - 0.5f) * R * 0.15f, -R * 1.0f, yaw, pitch)
        val tipX = cx + tp[0]; val tipY = cy + tp[1]
        parts += (min(tb.z, tp[2]) - R * 0.5f) to {
            val nx = tipX - tb.x; val ny = tipY - tb.y; val l = max(1f, hypot(nx, ny)); val px = -ny / l; val py = nx / l
            val path = Path().apply {
                moveTo(tb.x - px * R * 0.32f, tb.y - py * R * 0.32f)
                quadraticTo(tb.x + nx * 0.6f - px * R * 0.45f, tb.y + ny * 0.6f - py * R * 0.45f, tipX, tipY)
                quadraticTo(tb.x + nx * 0.55f + px * R * 0.3f, tb.y + ny * 0.55f + py * R * 0.3f, tb.x + px * R * 0.3f, tb.y + py * R * 0.3f); close()
            }
            drawPath(path, Brush.linearGradient(listOf(base.shade(0.08f), base.lit(0.12f), base.lit(0.35f).copy(alpha = 0.85f)), Offset(tb.x, tb.y - R * 0.4f), Offset(tipX, tipY + R * 0.3f)))
            drawPath(Path().apply { moveTo(tb.x, tb.y); quadraticTo(tb.x + nx * 0.6f, tb.y + ny * 0.6f - R * 0.05f, tipX, tipY) },
                Color.White.copy(alpha = 0.35f), style = Stroke(R * 0.03f, cap = StrokeCap.Round))
        }
    }
    // patas
    val phase = if (walking) sin(st * twoPi) else 0f
    for (i in listOf(-1, 1)) {
        val f = s(i * 0.5f, -1.05f)
        val lift = if (walking) max(0f, phase * i) * R * 0.12f else 0f
        parts += f.z to { ball(f.x, min(f.y, ground - R * 0.1f) - lift - min(hop, 1f) * R * 0.25f, R * 0.22f, R * 0.13f, base.shade(0.12f)) }
    }
    // bracitos (el izquierdo saluda a veces)
    val excitedWave = if (mood == Mood.EXCITED) sin(st * twoPi) * 0.4f else 0f
    val hello = if (waveT > 0f) -1.9f + sin(waveT * twoPi * 3) * 0.4f else 0f
    for (i in listOf(-1, 1)) {
        val a = s(i * 1.05f, -0.38f)
        val ang = i * (0.45f + excitedWave) + (if (i == -1) -hello else 0f)
        parts += (a.z + R * 0.2f) to {
            translate(a.x, a.y) { rotate(Math.toDegrees(ang.toDouble()).toFloat(), Offset.Zero) { ball(0f, R * 0.1f, R * 0.12f, R * 0.2f, base.shade(0.04f)) } }
        }
    }
    // branquias de ajolote (3 por lado)
    if (look.ears == 5) for (i in listOf(-1, 1)) for (k in 0 until 3) {
        val root = s(i * 1.28f, 0.42f - k * 0.24f)
        val d = rot(i * (0.95f - k * 0.05f), -(0.55f - k * 0.45f), -0.25f, yaw, pitch)
        val len = R * (if (k == 1) 0.62f else 0.52f)
        val proj = max(0.35f, hypot(d[0], d[1])); val dl = max(0.001f, hypot(d[0], d[1]))
        val tip = Offset(root.x + d[0] / dl * len * proj, root.y + d[1] / dl * len * proj)
        val wig = sin(b * PI.toFloat() + k) * R * 0.03f
        parts += (root.z + d[2] * len * 0.5f) to {
            drawPath(Path().apply { moveTo(root.x, root.y); quadraticTo((root.x + tip.x) / 2, (root.y + tip.y) / 2 - R * 0.06f + wig, tip.x, tip.y + wig) },
                Brush.linearGradient(listOf(gill.shade(0.15f), gill.lit(0.25f)), Offset(root.x, root.y), tip), style = Stroke(R * 0.1f, cap = StrokeCap.Round))
            val nx = -(tip.y - root.y); val ny = tip.x - root.x; val nl = max(1f, hypot(nx, ny))
            for (t in listOf(0.35f, 0.55f, 0.75f, 0.95f)) for (sg in listOf(-1f, 1f)) {
                ball(root.x + (tip.x - root.x) * t + nx / nl * sg * R * 0.075f, root.y + (tip.y - root.y) * t + ny / nl * sg * R * 0.075f + wig * t,
                    R * 0.055f, R * 0.055f, gill.lit(0.15f + t * 0.15f))
            }
            ball(tip.x, tip.y + wig, R * 0.07f, R * 0.07f, gill.lit(0.3f))
        }
    }
    // otras orejas (gato, conejo, osito, cuernos): detrás del cuerpo
    if (look.ears in 1..4) parts += (-R * 0.3f) to { drawEarsFor(look.ears, s(0f, 0f).x, cy - ry, rx, ry, R, base, b) }

    // cuerpo
    parts += 0f to { body(look, mood, base, cx, cy, rx, ry, rz, R, yaw, pitch, b, blink, tx, ty, spin, ::s) }
    parts.sortBy { it.first }
    parts.forEach { it.second() }

    // accesorios sobre la cabeza, siguiendo el giro
    val top = s(0f, 1.2f); val front = s(0f, 0f)
    drawAccessoryFor(look.accessory, front.x, cy, top.y, rx, ry, R, b)
}

private fun DrawScope.body(
    look: Look, mood: Mood, base: Color, cx: Float, cy: Float, rx: Float, ry: Float, rz: Float, R: Float,
    yaw: Float, pitch: Float, b: Float, blink: Float, tx: Float, ty: Float, spin: Float, s: (Float, Float) -> P3,
) {
    // volumen
    ball(cx, cy, rx, ry, base)
    clipPath(Path().apply { addOval(Rect(cx - rx, cy - ry, cx + rx, cy + ry)) }) {
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x38280A28)), cy + ry * 0.2f, cy + ry), Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
        drawRect(Brush.radialGradient(listOf(base.mixWith(Color(0xFFFF9A7A), 0.5f).copy(alpha = 0.35f), Color.Transparent), Offset(cx + rx * 0.75f, cy + ry * 0.6f), rx * 0.7f),
            Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
        // tripita
        val bel = s(0f, -0.45f)
        drawOval(Brush.radialGradient(listOf(base.lit(0.5f).copy(alpha = 0.75f), base.lit(0.3f).copy(alpha = 0f)), Offset(bel.x - R * 0.1f, bel.y - R * 0.15f), R * 0.62f),
            Offset(bel.x - R * 0.62f * max(0.5f, bel.nz), bel.y - R * 0.5f), Size(R * 1.24f * max(0.5f, bel.nz), R))
        // estampados como calcomanías sobre la superficie
        when (look.pattern) {
            1 -> listOf(Triple(-0.9f, 0.5f, 0.13f), Triple(0.8f, 0.65f, 0.1f), Triple(1.0f, -0.2f, 0.14f), Triple(-1.05f, -0.3f, 0.09f), Triple(0.25f, 0.95f, 0.08f), Triple(-0.35f, 0.85f, 0.07f))
                .forEach { (u, v, sz) -> val p = s(u, v); if (p.nz > 0.05f) drawOval(base.shade(0.35f).copy(alpha = 0.35f), Offset(p.x - R * sz * max(0.25f, p.nz), p.y - R * sz * 0.9f), Size(R * sz * 2 * max(0.25f, p.nz), R * sz * 1.8f)) }
            2 -> { val p = s(0f, -0.55f); if (p.nz > 0.1f) drawPath(heart(p.x, p.y, R * 0.28f), Color(0xBFFF7A9C)) }
            3 -> for (k in 0..2) {
                val pts = (0..16).map { j -> s(-1.4f + j * 2.8f / 16, 0.75f - k * 0.3f) }.filter { it.nz > 0f }
                if (pts.size > 2) drawPath(Path().apply { pts.forEachIndexed { j, p -> if (j == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }, base.shade(0.3f).copy(alpha = 0.3f), style = Stroke(R * 0.09f, cap = StrokeCap.Round))
            }
            4 -> {
                drawRect(Brush.radialGradient(listOf(Color(0x8CFF78DC), Color(0x736E46FF), Color(0x99140A3C)), Offset(cx - rx * 0.3f, cy - ry * 0.3f), rx * 1.3f), Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
                for (i in 0 until 14) { val a = i * 2.4f + spin * 0.01f; val dd = (i % 5 + 1) / 6f
                    drawCircle(Color.White.copy(alpha = 0.9f), R * 0.018f * (1 + i % 2), Offset(cx + cos(a) * rx * dd * 0.9f, cy + sin(a) * ry * dd * 0.9f)) }
            }
        }
    }
    // brillo especular
    drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.75f), Color.Transparent), Offset(cx - rx * 0.42f, cy - ry * 0.55f), R * 0.32f),
        Offset(cx - rx * 0.42f - R * 0.32f, cy - ry * 0.55f - R * 0.2f), Size(R * 0.64f, R * 0.4f))

    // ---- cara
    for (i in listOf(-1, 1)) { // mofletes
        val p = s(i * 0.68f, -0.08f); if (p.nz < 0.1f) continue
        drawOval(Brush.radialGradient(listOf(Color(0x8CFF6E96), Color.Transparent), Offset(p.x, p.y), R * 0.17f),
            Offset(p.x - R * 0.17f * p.nz, p.y - R * 0.12f), Size(R * 0.34f * p.nz, R * 0.24f))
    }
    val er = R * (if (look.eyes == 1) 0.18f else if (look.eyes == 2) 0.1f else 0.15f)
    for (i in listOf(-1, 1)) {
        val e = s(i * 0.45f, 0.2f); if (e.nz < 0.05f) continue
        val sx = max(0.3f, e.nz)
        scale(sx, 1f, pivot = Offset(e.x, e.y)) {
            when (mood) {
                Mood.SLEEPY -> drawArc(INK3, 27f, 126f, false, Offset(e.x - er, e.y - er * 1.1f), Size(er * 2, er * 2), style = Stroke(R * 0.055f, cap = StrokeCap.Round))
                Mood.EXCITED -> drawArc(INK3, 207f, 126f, false, Offset(e.x - er, e.y - er * 0.55f), Size(er * 2, er * 2), style = Stroke(R * 0.055f, cap = StrokeCap.Round))
                Mood.LOVE -> {
                    drawPath(heart(e.x, e.y + er * 0.2f, er * 1.25f), Brush.radialGradient(listOf(Color(0xFFFF9CB8), Color(0xFFE0285A)), Offset(e.x - er * 0.4f, e.y - er * 0.4f), er * 1.4f))
                    drawOval(Color.White.copy(alpha = 0.8f), Offset(e.x - er * 0.67f, e.y - er * 0.49f), Size(er * 0.44f, er * 0.28f))
                }
                Mood.DIZZY -> {
                    drawCircle(INK3, er * 0.95f, Offset(e.x, e.y), style = Stroke(R * 0.035f)); drawCircle(INK3, er * 0.5f, Offset(e.x, e.y), style = Stroke(R * 0.035f))
                    drawCircle(INK3, er * 0.12f, Offset(e.x, e.y))
                }
                else -> {
                    drawCircle(Brush.radialGradient(0.55f to base.shade(0.3f).copy(alpha = 0.35f), 1f to Color.Transparent, center = Offset(e.x, e.y + er * 0.15f), radius = er * 1.45f), er * 1.45f, Offset(e.x, e.y + er * 0.15f))
                    val lx = tx.coerceIn(-1f, 1f) * er * 0.18f; val ly = ty.coerceIn(-1f, 1f) * er * 0.15f
                    val iris = when (look.eyes) { 1 -> Color(0xFF2A6CF0); 4 -> Color(0xFF6A3FD0); else -> Color(0xFF3B2140) }
                    drawCircle(Brush.radialGradient(0f to iris.lit(0.35f), 0.45f to iris, 1f to iris.shade(0.7f), center = Offset(e.x + lx - er * 0.3f, e.y + ly - er * 0.35f), radius = er * 1.1f), er, Offset(e.x, e.y))
                    if (look.eyes == 4) drawPath(starPath(e.x + lx, e.y + ly, er * 0.55f, er * 0.24f), Color(0xFFFFD23F))
                    else drawCircle(Color(0xD90A0514), er * 0.42f, Offset(e.x + lx, e.y + ly))
                    drawOval(Color.White.copy(alpha = 0.95f), Offset(e.x - er * 0.67f + lx * 0.5f, e.y - er * 0.62f), Size(er * 0.64f, er * 0.48f))
                    drawCircle(Color.White.copy(alpha = 0.8f), er * 0.12f, Offset(e.x + er * 0.38f, e.y + er * 0.35f))
                    if (blink > 0f) drawRect(base.lit(0.1f), Offset(e.x - er * 1.2f, e.y - er * 1.2f), Size(er * 2.4f, er * 2.4f * blink))
                    if (look.eyes == 3) drawCircle(INK3, er * 1.45f, Offset(e.x, e.y), style = Stroke(R * 0.04f))
                }
            }
        }
        when (mood) {
            Mood.SAD -> drawLine(INK3, Offset(e.x - i * er, e.y - er * 1.5f), Offset(e.x + i * er * 0.6f, e.y - er * 1.95f), R * 0.045f, StrokeCap.Round)
            Mood.CURIOUS -> if (i == 1) drawLine(INK3, Offset(e.x - er, e.y - er * 1.9f), Offset(e.x + er, e.y - er * 2.2f), R * 0.045f, StrokeCap.Round)
            Mood.HUNGRY -> drawLine(INK3, Offset(e.x - er, e.y - er * 1.7f), Offset(e.x + er, e.y - er * 1.7f), R * 0.04f, StrokeCap.Round)
            else -> {}
        }
    }
    // boca: curva sobre la superficie
    if (mood == Mood.EXCITED || mood == Mood.HUNGRY) {
        val m = s(0f, -0.28f)
        drawArc(INK3, 0f, 180f, true, Offset(m.x - R * 0.18f * max(0.3f, m.nz), m.y - R * 0.13f), Size(R * 0.36f * max(0.3f, m.nz), R * 0.26f))
        drawOval(Color(0xFFFF7A9C), Offset(m.x - R * 0.09f * max(0.3f, m.nz), m.y + R * 0.02f), Size(R * 0.18f * max(0.3f, m.nz), R * 0.1f))
    } else {
        val smile = when (mood) { Mood.SAD -> -0.1f; Mood.NEUTRAL, Mood.CURIOUS -> 0.02f; Mood.DIZZY -> 0f; else -> 0.1f }
        val width = if (mood == Mood.CURIOUS || mood == Mood.SLEEPY) 0.2f else 0.42f
        val pts = (0..12).map { k -> val t = k / 12f * 2 - 1; s(t * width, -0.2f - smile * (1 - t * t) + (if (mood == Mood.DIZZY) sin(t * 9) * 0.025f else 0f)) }.filter { it.nz > 0.05f }
        if (pts.size > 2) drawPath(Path().apply { pts.forEachIndexed { k, p -> if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }, INK3,
            style = Stroke(R * 0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
