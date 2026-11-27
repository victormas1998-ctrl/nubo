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
    blink: Float, squash: Float, hop: Float, tx: Float, ty: Float, waveT: Float = 0f, gadget: Boolean = false,
    yawn: Float = 0f,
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
    parts += 0f to { body(look, mood, base, cx, cy, rx, ry, rz, R, yaw, pitch, b, blink, tx, ty, spin, ::s, yawn) }
    // accesorios 3D (cada pieza con su profundidad: lo que queda detrás de la cabeza se tapa)
    accessory3D(parts, seasonalAccessory(look.accessory), R, yaw, pitch, b, ::s)
    if (look.accessory2 != 0 && look.accessory2 != look.accessory) accessory3D(parts, look.accessory2, R, yaw, pitch, b, ::s)
    outfit3D(parts, look.outfit, cx, cy, R, yaw, ground, ::s)
    if (gadget) portalGun3D(parts, R, ::s)
    parts.sortBy { it.first }
    parts.forEach { it.second() }
}

private fun lin(x0: Float, y0: Float, x1: Float, y1: Float, vararg stops: Pair<Float, Color>) = Brush.linearGradient(*stops, start = Offset(x0, y0), end = Offset(x1, y1))
private val RED_A = Color(0xFFFF8A9B); private val RED_B = Color(0xFFE6455A); private val RED_C = Color(0xFF9E1E33)

private fun DrawScope.accessory3D(parts: ArrayList<Pair<Float, () -> Unit>>, acc: Int, R: Float, yaw: Float, pitch: Float, b: Float, s: (Float, Float) -> P3) {
    val top = s(0f, 1.15f)
    fun add(z: Float, f: () -> Unit) { parts += z to f }
    when (acc) {
        1 -> { // lazo
            val p = s(0.6f, 0.85f); if (p.nz < -0.2f) return
            add(p.z + 1f) {
                val k = max(0.35f, abs(p.nz))
                translate(p.x, p.y) { rotate(20f, Offset.Zero) { scale(k, 1f, Offset.Zero) {
                    for (sg in listOf(-1f, 1f)) {
                        drawPath(Path().apply {
                            moveTo(0f, 0f); cubicTo(sg * R * 0.18f, -R * 0.26f, sg * R * 0.42f, -R * 0.2f, sg * R * 0.4f, 0f)
                            cubicTo(sg * R * 0.42f, R * 0.2f, sg * R * 0.18f, R * 0.26f, 0f, 0f); close()
                        }, lin(0f, -R * 0.25f, 0f, R * 0.25f, 0f to RED_A, 0.45f to RED_B, 1f to RED_C))
                        rotate(sg * 23f, Offset(sg * R * 0.22f, -R * 0.08f)) {
                            drawOval(Color.White.copy(alpha = 0.45f), Offset(sg * R * 0.22f - R * 0.08f, -R * 0.115f), Size(R * 0.16f, R * 0.07f))
                        }
                    }
                    ball(0f, 0f, R * 0.1f, R * 0.09f, Color(0xFFD13248))
                } } }
            }
        }
        2 -> add(R * 2) { // sombrero de copa (cilindro)
            translate(top.x, top.y + R * 0.08f) { rotate(Math.toDegrees((-0.14f + yaw * 0.15f).toDouble()).toFloat(), Offset.Zero) {
                val bw = R * 0.62f; val bh = R * 0.12f + abs(pitch) * R * 0.1f; val cw = R * 0.4f; val ch = R * 0.62f
                drawOval(lin(-bw, 0f, bw, 0f, 0f to Color(0xFF4A4560), 0.35f to Color(0xFF2E2A3A), 1f to Color(0xFF141019)), Offset(-bw, -bh), Size(bw * 2, bh * 2))
                val crown = lin(-cw, 0f, cw, 0f, 0f to Color(0xFF55506B), 0.3f to Color(0xFF3B3650), 0.75f to Color(0xFF221E2C), 1f to Color(0xFF100D16))
                drawRect(crown, Offset(-cw, -ch), Size(cw * 2, ch))
                drawArc(crown, 0f, 180f, true, Offset(-cw, -bh * 0.6f), Size(cw * 2, bh * 1.2f))
                drawRect(lin(-cw, 0f, cw, 0f, 0f to Color(0xFFFF7A8A), 0.35f to RED_B, 1f to Color(0xFF8A1A2C)), Offset(-cw, -R * 0.2f), Size(cw * 2, R * 0.11f))
                drawOval(Color(0xFF4A4560), Offset(-cw, -ch - bh * 0.6f), Size(cw * 2, bh * 1.2f))
                drawOval(Color.White.copy(alpha = 0.12f), Offset(-cw * 0.62f, -ch * 0.9f), Size(cw * 0.24f, ch * 0.7f))
            } }
        }
        3 -> { // cascos: diadema por encima y auriculares a los lados (el lejano, detrás)
            add(R * 0.9f) {
                val a = s(-1.4f, 0.5f); val m = s(0f, 1.3f); val z = s(1.4f, 0.5f)
                val path = Path().apply { moveTo(a.x, a.y); quadraticTo(m.x, m.y - R * 0.5f, z.x, z.y) }
                drawPath(path, Color(0xFF2A2E40), style = Stroke(R * 0.14f, cap = StrokeCap.Round))
                drawPath(path, Color.White.copy(alpha = 0.3f), style = Stroke(R * 0.035f, cap = StrokeCap.Round))
            }
            for (i in listOf(-1, 1)) {
                val c = s(i * 1.5f, 0.3f)
                add(if (c.z > 0f) R * 1.0f else c.z - R) { ball(c.x, c.y, R * 0.24f, R * 0.33f, Color(0xFFFF9F1C)); ball(c.x, c.y, R * 0.12f, R * 0.18f, Color(0xFF3A3F55)) }
            }
        }
        4 -> add(R * 2) { // antena con luz
            val tip = Offset(top.x + R * 0.12f, top.y - R * 0.55f)
            drawPath(Path().apply { moveTo(top.x, top.y + R * 0.05f); quadraticTo(top.x + R * 0.12f, top.y - R * 0.2f, tip.x, tip.y) },
                lin(top.x - 5f, 0f, top.x + 5f, 0f, 0f to Color(0xFF6A7090), 1f to Color(0xFF2A2E40)), style = Stroke(R * 0.055f, cap = StrokeCap.Round))
            val gr = R * (0.3f + 0.08f * b)
            drawCircle(Brush.radialGradient(listOf(Color(0xB3FFE678), Color(0x00FFE678)), tip, gr), gr, tip)
            ball(tip.x, tip.y, R * 0.11f, R * 0.11f, Color(0xFFFFD23F))
        }
        5 -> add(R * 2) { // corona metálica con joyas
            translate(top.x, top.y + R * 0.12f) {
                val w = R * 0.48f; val h = R * 0.42f
                val path = Path().apply {
                    moveTo(-w, 0f); lineTo(-w * 1.08f, -h); lineTo(-w * 0.5f, -h * 0.45f); lineTo(0f, -h * 1.15f); lineTo(w * 0.5f, -h * 0.45f)
                    lineTo(w * 1.08f, -h); lineTo(w, 0f); quadraticTo(0f, h * 0.25f, -w, 0f); close()
                }
                drawPath(path, lin(-w, -h, w, 0f, 0f to Color(0xFFFFF1A8), 0.35f to Color(0xFFFFC83D), 0.7f to Color(0xFFD8941A), 1f to Color(0xFF8A5A0A)))
                drawPath(path, Color(0x80784600), style = Stroke(1.2f))
                for ((x, y) in listOf(-w * 1.08f to -h, 0f to -h * 1.15f, w * 1.08f to -h)) ball(x, y, R * 0.055f, R * 0.055f, Color(0xFFFFE38A))
                ball(0f, -h * 0.25f, R * 0.08f, R * 0.08f, RED_B); ball(-w * 0.55f, -h * 0.12f, R * 0.05f, R * 0.05f, Color(0xFF3FA9F5)); ball(w * 0.55f, -h * 0.12f, R * 0.05f, R * 0.05f, Color(0xFF3DDC97))
            }
        }
        6 -> { // flor
            val p = s(-0.62f, 0.8f); if (p.nz < -0.2f) return
            add(p.z + 1f) {
                translate(p.x, p.y) { scale(max(0.4f, abs(p.nz)), 1f, Offset.Zero) {
                    for (i in 0 until 6) { val a = i * 1.047f + b * 0.2f; ball(cos(a) * R * 0.17f, sin(a) * R * 0.17f, R * 0.13f, R * 0.13f, Color(0xFFFF8FAB)) }
                    ball(0f, 0f, R * 0.1f, R * 0.1f, Color(0xFFFFC83D))
                } }
            }
        }
        7 -> { // bufanda que rodea el cuello: la parte de atrás queda tapada
            val front = ArrayList<P3>(); val back = ArrayList<P3>()
            for (k in 0..30) { val u = (-PI + k / 30.0 * 2 * PI).toFloat(); val p = s(u, -0.55f); if (p.nz >= 0f) front += p else back += p }
            fun band(pts: List<P3>, dark: Boolean) {
                if (pts.size < 2) return
                val path = Path().apply { pts.sortedBy { it.x }.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
                drawPath(path, if (dark) Color(0xFF8A1A2C) else RED_B, style = Stroke(R * 0.26f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                if (!dark) drawPath(path, Color.White.copy(alpha = 0.22f), style = Stroke(R * 0.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            add(-R * 2) { band(back, true) }
            add(R * 0.5f) {
                band(front, false)
                val t = s(0.55f, -0.6f)
                translate(t.x, t.y) { rotate(7f, Offset.Zero) {
                    drawRoundRect(lin(-R * 0.1f, 0f, R * 0.12f, 0f, 0f to Color(0xFFFF7A8A), 0.5f to RED_B, 1f to RED_C), Offset(-R * 0.1f, 0f), Size(R * 0.22f, R * 0.5f),
                        androidx.compose.ui.geometry.CornerRadius(R * 0.06f))
                    for (k in 0 until 4) drawRect(Color.White.copy(alpha = 0.5f), Offset(-R * 0.08f + k * R * 0.055f, R * 0.46f), Size(R * 0.025f, R * 0.1f))
                } }
            }
        }
        8 -> { // gafas de sol sobre los ojos
            val es = listOf(s(-0.45f, 0.2f), s(0.45f, 0.2f))
            add(R * 0.6f) {
                for (e in es) {
                    if (e.nz < 0.05f) continue
                    translate(e.x, e.y) { scale(max(0.3f, e.nz), 1f, Offset.Zero) {
                        drawRoundRect(lin(0f, -R * 0.17f, 0f, R * 0.17f, 0f to Color(0xFF3A3550), 0.5f to Color(0xFF15121F), 1f to Color(0xFF2A2540)),
                            Offset(-R * 0.25f, -R * 0.17f), Size(R * 0.5f, R * 0.34f), androidx.compose.ui.geometry.CornerRadius(R * 0.13f))
                        drawLine(Color.White.copy(alpha = 0.6f), Offset(-R * 0.17f, -R * 0.08f), Offset(R * 0.02f, -R * 0.12f), R * 0.035f, StrokeCap.Round)
                    } }
                }
                if (es[0].nz > 0.05f && es[1].nz > 0.05f) drawPath(Path().apply {
                    moveTo(es[0].x + R * 0.22f * es[0].nz, es[0].y - R * 0.06f)
                    quadraticTo((es[0].x + es[1].x) / 2, es[0].y - R * 0.12f, es[1].x - R * 0.22f * es[1].nz, es[1].y - R * 0.06f)
                }, Color(0xFF15121F), style = Stroke(R * 0.05f))
            }
        }
        9 -> add(R * 2) { // gorro de fiesta (cono con rayas)
            translate(top.x + R * 0.12f, top.y + R * 0.1f) { rotate(Math.toDegrees((0.22f + yaw * 0.2f).toDouble()).toFloat(), Offset.Zero) {
                val w = R * 0.3f; val h = R * 0.8f
                val cone = Path().apply { moveTo(-w, 0f); lineTo(0f, -h); lineTo(w, 0f); quadraticTo(0f, w * 0.35f, -w, 0f); close() }
                drawPath(cone, lin(-w, 0f, w, 0f, 0f to Color(0xFF9D97FF), 0.4f to Color(0xFF6C63FF), 1f to Color(0xFF2F2890)))
                clipPath(cone) { for (k in 1..3) { val y = -h * k * 0.24f; drawArc(Color(0xFFFFD23F), 0f, 180f, false, Offset(-w, y - w * 0.25f), Size(w * 2, w * 0.5f), style = Stroke(R * 0.06f)) } }
                ball(0f, -h, R * 0.11f, R * 0.11f, Color(0xFFFF8FAB))
            } }
        }
        else -> accessoryExtra(parts, acc, R, yaw, b, s)
    }
}

private fun DrawScope.body(
    look: Look, mood: Mood, base: Color, cx: Float, cy: Float, rx: Float, ry: Float, rz: Float, R: Float,
    yaw: Float, pitch: Float, b: Float, blink: Float, tx: Float, ty: Float, spin: Float, s: (Float, Float) -> P3,
    yawn: Float = 0f,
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
            5 -> for (i in 0 until 16) { // pecas por los mofletes y la frente
                val p = s(-0.9f + (i % 8) * 0.26f + (if (i >= 8) 0.12f else 0f), if (i < 8) -0.05f + (i % 3) * 0.06f else 0.65f + (i % 2) * 0.07f)
                if (p.nz > 0.2f && kotlin.math.abs(p.x - cx) > R * 0.25f || i >= 8 && p.nz > 0.2f) drawCircle(Color(0xFFB5651D).copy(alpha = 0.45f), R * 0.03f, Offset(p.x, p.y))
            }
            6 -> drawRect(Brush.verticalGradient(listOf(Color(0x00FFFFFF), base.shade(0.25f).copy(alpha = 0.5f), Color(0x66A0E0FF)), cy - ry, cy + ry),
                Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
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
        if (mood == Mood.LOVE) // rubor extra cuando le dices algo bonito
            drawOval(Brush.radialGradient(listOf(Color(0xB3FF4F7B), Color.Transparent), Offset(p.x, p.y), R * 0.24f),
                Offset(p.x - R * 0.24f * p.nz, p.y - R * 0.16f), Size(R * 0.48f * p.nz, R * 0.32f))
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
                    else drawCircle(Color(0xD90A0514), er * (if (mood == Mood.CURIOUS) 0.58f else 0.42f), Offset(e.x + lx, e.y + ly)) // curioso: pupilas grandes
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
            Mood.EXCITED -> { // lágrimas de risa
                val tx0 = e.x + i * er * 1.25f; val ty0 = e.y + er * 0.3f + b * er * 0.4f
                drawPath(Path().apply { moveTo(tx0, ty0 - er * 0.35f); quadraticTo(tx0 + er * 0.28f, ty0 + er * 0.05f, tx0, ty0 + er * 0.22f); quadraticTo(tx0 - er * 0.28f, ty0 + er * 0.05f, tx0, ty0 - er * 0.35f) },
                    Color(0xCC8FD8FF))
            }
            else -> {}
        }
    }
    // gota de sudor (mareado o agobiado)
    if (mood == Mood.DIZZY) { val d = s(0.8f, 0.75f); if (d.nz > 0f) drawPath(Path().apply {
        moveTo(d.x, d.y - R * 0.12f); quadraticTo(d.x + R * 0.09f, d.y + R * 0.02f, d.x, d.y + R * 0.07f); quadraticTo(d.x - R * 0.09f, d.y + R * 0.02f, d.x, d.y - R * 0.12f) }, Color(0xCC8FD8FF)) }
    // boca: curva sobre la superficie
    if (yawn > 0.05f) { // bostezo
        val m = s(0f, -0.25f); val k = max(0.3f, m.nz)
        drawOval(INK3, Offset(m.x - R * 0.13f * k * yawn, m.y - R * 0.12f * yawn), Size(R * 0.26f * k * yawn, R * 0.28f * yawn))
        drawOval(Color(0xFFFF7A9C), Offset(m.x - R * 0.07f * k * yawn, m.y + R * 0.02f * yawn), Size(R * 0.14f * k * yawn, R * 0.1f * yawn))
    } else if (mood == Mood.EXCITED || mood == Mood.HUNGRY) {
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


/** Color iluminado según hacia dónde mira la superficie (luz arriba-izquierda-delante). */
private fun litColor(base: Color, p: P3): Color {
    val l = (0.55f + 0.45f * p.nz).coerceIn(0f, 1f)
    return if (l > 0.8f) base.lit((l - 0.8f) * 1.4f) else base.shade((0.8f - l) * 0.9f)
}

/** Banda que rodea el cuerpo (cinturón, chaleco, cuello…): cada tramo se sombrea según su curvatura → volumen real. */
private fun DrawScope.shadedBand(pts: List<P3>, width: Float, base: Color, highlight: Boolean = true) {
    if (pts.size < 2) return
    for (i in 0 until pts.size - 1) {
        val a = pts[i]; val b = pts[i + 1]
        drawLine(litColor(base, a), Offset(a.x, a.y), Offset(b.x, b.y), width, StrokeCap.Round)
    }
    if (highlight) for (i in 0 until pts.size - 1) {
        val a = pts[i]; val b = pts[i + 1]; if (a.nz < 0.55f) continue
        drawLine(Color.White.copy(alpha = 0.28f * a.nz), Offset(a.x, a.y - width * 0.3f), Offset(b.x, b.y - width * 0.3f), width * 0.18f, StrokeCap.Round)
    }
}

/** Disco con grosor y bisel (escudos, botones, focos): canto visible al girar + aro brillante. */
private fun DrawScope.bevelDisc(cx: Float, cy: Float, rx: Float, ry: Float, face: Color, rim: Color, yawSide: Float) {
    val th = rx * 0.18f * yawSide
    drawOval(rim.shade(0.45f), Offset(cx - rx + th, cy - ry + rx * 0.04f), Size(rx * 2, ry * 2)) // canto
    drawOval(Brush.radialGradient(0f to face.lit(0.35f), 0.6f to face, 1f to face.shade(0.35f), center = Offset(cx - rx * 0.3f, cy - ry * 0.35f), radius = max(rx, ry) * 1.3f),
        Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2))
    drawOval(Brush.linearGradient(listOf(rim.lit(0.6f), rim, rim.shade(0.5f)), Offset(cx - rx, cy - ry), Offset(cx + rx, cy + ry)),
        Offset(cx - rx, cy - ry), Size(rx * 2, ry * 2), style = Stroke(rx * 0.16f))
    drawArc(Color.White.copy(alpha = 0.55f), 200f, 70f, false, Offset(cx - rx * 0.92f, cy - ry * 0.92f), Size(rx * 1.84f, ry * 1.84f), style = Stroke(rx * 0.05f, cap = StrokeCap.Round))
}

/** Disfraces originales en 3D: caballero, agente de supervivencia, saltarín y astronauta. */
private fun DrawScope.outfit3D(parts: ArrayList<Pair<Float, () -> Unit>>, of: Int, cx: Float, cy: Float, R: Float, yaw: Float, ground: Float, s: (Float, Float) -> P3) {
    fun add(z: Float, f: () -> Unit) { parts += z to f }
    val la = s(-1.05f, -0.38f); val ra = s(1.05f, -0.38f)
    val cr = androidx.compose.ui.geometry.CornerRadius(R * 0.05f)
    fun surfLine(v: Float, u0: Float, u1: Float, minNz: Float = 0f) = (0..24).map { k -> s(u0 + k * (u1 - u0) / 24, v) }.filter { it.nz > minNz }
    fun pathOf(pts: List<P3>) = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    when (of) {
        1 -> { // caballero: capa con pliegues y forro, escudo con canto y bisel, espada de madera biselada
            add(-R * 3) {
                val sl = s(-0.9f, 0.35f); val sr = s(0.9f, 0.35f)
                val cape = Path().apply {
                    moveTo(sl.x, sl.y); quadraticTo(cx - R * 1.55f, cy + R * 0.6f, cx - R * 1.25f, cy + R * 1.05f)
                    quadraticTo(cx - R * 0.62f, cy + R * 1.13f, cx, cy + R * 1.05f); quadraticTo(cx + R * 0.62f, cy + R * 1.13f, cx + R * 1.25f, cy + R * 1.05f)
                    quadraticTo(cx + R * 1.55f, cy + R * 0.6f, sr.x, sr.y); close()
                }
                // pliegues: franjas claras y oscuras alternas
                drawPath(cape, lin(cx - R * 1.35f, 0f, cx + R * 1.35f, 0f,
                    0f to Color(0xFF5C0D1A), 0.12f to Color(0xFFB02238), 0.22f to Color(0xFF7A1424), 0.34f to Color(0xFFD23048),
                    0.46f to Color(0xFF8A1828), 0.58f to Color(0xFFC8283F), 0.7f to Color(0xFF7A1424), 0.84f to Color(0xFFB02238), 1f to Color(0xFF4A0A15)))
                clipPath(cape) { drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.25f)), sl.y, cy + R * 1.1f),
                    Offset(cx - R * 1.6f, sl.y), Size(R * 3.2f, R * 1.6f)) }
                for (p in listOf(sl, sr)) ball(p.x, p.y, R * 0.075f, R * 0.075f, Color(0xFFFFC83D)) // broches dorados
            }
            add(R * 0.4f) {
                val k = max(0.45f, abs(cos(yaw - 0.5f)))
                translate(la.x - R * 0.05f, la.y + R * 0.1f) { scale(k, 1f, Offset.Zero) {
                    bevelDisc(0f, 0f, R * 0.33f, R * 0.37f, Color(0xFFA8763E), Color(0xFFB9BED0), if (yaw > 0) 1f else -1f)
                    for (j in -2..2) drawLine(Color(0x33402008), Offset(-R * 0.26f, j * R * 0.11f), Offset(R * 0.26f, j * R * 0.11f + R * 0.02f), R * 0.012f) // vetas de madera
                    drawPath(starPath(R * 0.01f, R * 0.015f, R * 0.15f, R * 0.065f), Color(0x66000000)) // sombra de la estrella
                    drawPath(starPath(0f, 0f, R * 0.15f, R * 0.065f), lin(-R * 0.15f, -R * 0.15f, R * 0.15f, R * 0.15f, 0f to Color(0xFFFFF1A8), 0.5f to Color(0xFFFFC83D), 1f to Color(0xFFB07A10)))
                } }
            }
            add(R * 0.5f) {
                translate(ra.x + R * 0.05f, ra.y + R * 0.1f) { rotate(-29f, Offset.Zero) {
                    // hoja biselada: mitad iluminada, mitad en sombra y filo brillante
                    drawRoundRect(Color(0xFFE8C48A), Offset(-R * 0.065f, -R * 0.8f), Size(R * 0.065f, R * 0.72f), cr)
                    drawRoundRect(Color(0xFFB98A4E), Offset(0f, -R * 0.8f), Size(R * 0.065f, R * 0.72f), cr)
                    drawLine(Color.White.copy(alpha = 0.6f), Offset(-R * 0.03f, -R * 0.74f), Offset(-R * 0.03f, -R * 0.14f), R * 0.015f, StrokeCap.Round)
                    drawPath(Path().apply { moveTo(-R * 0.065f, -R * 0.79f); lineTo(0f, -R * 0.9f); lineTo(R * 0.065f, -R * 0.79f); close() }, Color(0xFFD9A868))
                    drawRoundRect(lin(0f, -R * 0.1f, 0f, -R * 0.03f, 0f to Color(0xFFF4F4F8), 0.5f to Color(0xFF9AA0B4), 1f to Color(0xFF55596B)),
                        Offset(-R * 0.18f, -R * 0.11f), Size(R * 0.36f, R * 0.08f), cr)
                    drawRoundRect(lin(-R * 0.04f, 0f, R * 0.04f, 0f, 0f to Color(0xFF8A5A33), 1f to Color(0xFF4A2E15)), Offset(-R * 0.04f, -R * 0.03f), Size(R * 0.08f, R * 0.14f), cr)
                    ball(0f, R * 0.14f, R * 0.055f, R * 0.055f, Color(0xFFFFC83D))
                } }
            }
        }
        2 -> { // agente: mochila que asoma, tirantes, chaleco con volumen, bolsillos con solapa y linterna cilíndrica
            add(-R * 2.5f) { // mochila detrás: asoma por el lado contrario al giro
                val bx = cx - yaw * R * 1.1f
                ball(bx, cy + R * 0.05f, R * 0.95f, R * 0.8f, Color(0xFF5E6B3F))
                ball(bx + (if (yaw > 0) -1 else 1) * R * 0.75f, cy + R * 0.3f, R * 0.25f, R * 0.3f, Color(0xFF4B5236))
            }
            add(R * 0.3f) {
                shadedBand(surfLine(0.78f, -1.4f, 1.4f, -0.05f), R * 0.11f, Color(0xFF3A3F33))
                val lp = s(0f, 0.8f)
                if (lp.nz > 0f) {
                    val deg = Math.toDegrees((-2.1f + yaw).toDouble()).toFloat()
                    drawArc(Brush.radialGradient(listOf(Color(0x80FFFAC8), Color(0x00FFFAC8)), Offset(lp.x, lp.y), R * 1.2f), deg, 60f, true,
                        Offset(lp.x - R * 1.2f, lp.y - R * 1.2f), Size(R * 2.4f, R * 2.4f))
                    // carcasa cilíndrica: lateral + tapa frontal
                    drawRoundRect(lin(lp.x - R * 0.14f, 0f, lp.x + R * 0.14f, 0f, 0f to Color(0xFF8A8F80), 0.4f to Color(0xFF5A5F52), 1f to Color(0xFF23261F)),
                        Offset(lp.x - R * 0.14f * lp.nz - yaw * R * 0.05f, lp.y - R * 0.1f), Size(R * 0.28f * lp.nz + abs(yaw) * R * 0.08f, R * 0.2f), cr)
                    drawOval(Color(0xFF6E7366), Offset(lp.x - R * 0.09f * lp.nz, lp.y - R * 0.09f), Size(R * 0.18f * lp.nz, R * 0.18f))
                    drawOval(Brush.radialGradient(listOf(Color.White, Color(0xFFFFF6B0), Color(0xFFE8C84A)), Offset(lp.x - R * 0.02f, lp.y - R * 0.02f), R * 0.08f),
                        Offset(lp.x - R * 0.065f * lp.nz, lp.y - R * 0.065f), Size(R * 0.13f * lp.nz, R * 0.13f))
                }
            }
            add(R * 0.25f) {
                for (i in listOf(-1, 1)) {
                    val strap = (0..10).map { k -> s(i * (0.85f - k * 0.023f), 0.05f - k * 0.05f) }.filter { it.nz > 0f }
                    shadedBand(strap, R * 0.1f, Color(0xFF4B5236), highlight = false)
                }
                shadedBand(surfLine(-0.5f, -1.3f, 1.3f), R * 0.42f, Color(0xFF6E7C4A))
                for (i in listOf(-1, 1)) {
                    val p = s(i * 0.38f, -0.5f); if (p.nz < 0.1f) continue
                    val w = R * 0.24f * p.nz; val c = litColor(Color(0xFF7E8C58), p)
                    drawRoundRect(Color(0x55000000), Offset(p.x - w / 2 + R * 0.015f, p.y - R * 0.09f), Size(w, R * 0.2f), cr) // sombra del bolsillo
                    drawRoundRect(Brush.verticalGradient(listOf(c.lit(0.15f), c.shade(0.2f)), p.y - R * 0.1f, p.y + R * 0.1f), Offset(p.x - w / 2, p.y - R * 0.1f), Size(w, R * 0.2f), cr)
                    drawRoundRect(c.shade(0.3f), Offset(p.x - w / 2, p.y - R * 0.1f), Size(w, R * 0.06f), cr) // solapa
                    drawCircle(Color(0xFF2C2F27), R * 0.014f, Offset(p.x, p.y - R * 0.055f))
                }
                val m = s(0f, -0.48f)
                if (m.nz > 0.2f) {
                    drawRoundRect(Color(0x44000000), Offset(m.x - R * 0.065f, m.y - R * 0.06f), Size(R * 0.15f, R * 0.15f), cr)
                    drawRoundRect(Brush.verticalGradient(listOf(Color.White, Color(0xFFDADDE6)), m.y - R * 0.07f, m.y + R * 0.07f), Offset(m.x - R * 0.075f, m.y - R * 0.075f), Size(R * 0.15f, R * 0.15f), cr)
                    drawRect(Color(0xFFE6455A), Offset(m.x - R * 0.025f, m.y - R * 0.06f), Size(R * 0.05f, R * 0.12f))
                    drawRect(Color(0xFFE6455A), Offset(m.x - R * 0.06f, m.y - R * 0.025f), Size(R * 0.12f, R * 0.05f))
                }
            }
        }
        3 -> for (i in listOf(-1, 1)) { // saltarín: botas con muelles
            val f = s(i * 0.5f, -1.05f)
            add(f.z + R * 0.05f) {
                val gy = min(f.y, ground - R * 0.02f)
                for (k in 0 until 4) drawOval(lin(f.x - R * 0.13f, 0f, f.x + R * 0.13f, 0f, 0f to Color(0xFFEEF0F6), 0.5f to Color(0xFF9AA0B4), 1f to Color(0xFF4B4F60)),
                    Offset(f.x - R * 0.13f, gy + R * 0.015f + k * R * 0.06f), Size(R * 0.26f, R * 0.07f), style = Stroke(R * 0.035f))
                drawOval(lin(0f, gy, 0f, gy + R * 0.08f, 0f to Color.White, 1f to Color(0xFFB9BED0)), Offset(f.x - R * 0.25f, gy - R * 0.01f), Size(R * 0.5f, R * 0.1f)) // suela
                ball(f.x, gy - R * 0.05f, R * 0.24f, R * 0.15f, Color(0xFFE6455A))
                for (k in 0..1) drawLine(Color.White.copy(alpha = 0.9f), Offset(f.x - R * 0.07f, gy - R * 0.12f + k * R * 0.05f), Offset(f.x + R * 0.07f, gy - R * 0.1f + k * R * 0.05f), R * 0.022f, StrokeCap.Round)
                drawOval(Color.White.copy(alpha = 0.45f), Offset(f.x - R * 0.17f, gy - R * 0.16f), Size(R * 0.12f, R * 0.06f))
            }
        }
        4 -> { // astronauta: cuello metálico y casco de burbuja
            add(R * 0.3f) {
                val ring = surfLine(-0.62f, -1.5f, 1.5f, -0.1f)
                shadedBand(ring, R * 0.2f, Color(0xFFD8DCE8))
                for (u in listOf(-0.9f, -0.3f, 0.3f, 0.9f)) { val p = s(u, -0.62f); if (p.nz > 0.15f) ball(p.x, p.y, R * 0.035f * p.nz + R * 0.01f, R * 0.035f, Color(0xFF8A8FA2)) }
            }
            add(R * 5) {
                val hc = Offset(cx, cy - R * 0.12f); val hr = R * 1.42f
                drawCircle(Brush.radialGradient(0f to Color(0x1AFFFFFF), 0.8f to Color(0x1AC8E6FF), 1f to Color(0x73A0D2FF), center = Offset(hc.x - hr * 0.3f, hc.y - hr * 0.35f), radius = hr * 1.3f), hr, hc)
                drawCircle(Brush.radialGradient(0.86f to Color.Transparent, 0.97f to Color(0x335080B0), 1f to Color(0x10FFFFFF), center = hc, radius = hr), hr, hc) // grosor del cristal
                drawCircle(Color.White.copy(alpha = 0.55f), hr, hc, style = Stroke(R * 0.035f))
                drawArc(Color(0x55FFFFFF), 20f, 50f, false, Offset(hc.x - hr * 0.9f, hc.y - hr * 0.9f), Size(hr * 1.8f, hr * 1.8f), style = Stroke(R * 0.03f, cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.8f), 206f, 46f, false, Offset(hc.x - hr * 0.86f, hc.y - hr * 0.86f), Size(hr * 1.72f, hr * 1.72f), style = Stroke(R * 0.07f, cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.8f), 263f, 9f, false, Offset(hc.x - hr * 0.86f, hc.y - hr * 0.86f), Size(hr * 1.72f, hr * 1.72f), style = Stroke(R * 0.07f, cap = StrokeCap.Round))
            }
        }
        else -> outfitExtra(parts, of, cx, cy, R, yaw, s)
    }
}

/** Lanzaportales de burbujas (diseño original de Nubo), en la mano derecha. */
private fun DrawScope.portalGun3D(parts: ArrayList<Pair<Float, () -> Unit>>, R: Float, s: (Float, Float) -> P3) {
    val h = s(1.05f, -0.38f)
    parts += (R * 1.5f) to {
        translate(h.x + R * 0.12f, h.y + R * 0.05f) { rotate(-14f, Offset.Zero) {
            val teal = lin(0f, 0f, 0f, R * 0.3f, 0f to Color(0xFF2FB5B0), 1f to Color(0xFF13706C))
            drawRoundRect(lin(0f, -R * 0.15f, 0f, R * 0.15f, 0f to Color.White, 0.5f to Color(0xFFD7F3F2), 1f to Color(0xFF79B8B6)),
                Offset(-R * 0.08f, -R * 0.13f), Size(R * 0.62f, R * 0.26f), androidx.compose.ui.geometry.CornerRadius(R * 0.13f))
            drawRoundRect(teal, Offset(0f, R * 0.05f), Size(R * 0.13f, R * 0.3f), androidx.compose.ui.geometry.CornerRadius(R * 0.05f))
            drawRoundRect(teal, Offset(R * 0.5f, -R * 0.09f), Size(R * 0.18f, R * 0.18f), androidx.compose.ui.geometry.CornerRadius(R * 0.06f))
            drawCircle(Brush.radialGradient(listOf(Color(0xE6FF8CC8), Color(0x00FF8CC8)), Offset(R * 0.24f, 0f), R * 0.22f), R * 0.22f, Offset(R * 0.24f, 0f))
            ball(R * 0.24f, 0f, R * 0.1f, R * 0.1f, Color(0xFFFF8FCB))
        } }
    }
}

/** Portal de agua en el suelo (para teletransportarse con el lanzaportales). open: 0..1 */
fun DrawScope.drawPortal(cx: Float, groundY: Float, R: Float, open: Float, spin: Float) {
    if (open <= 0f) return
    val w = R * 1.3f * open
    drawOval(Brush.radialGradient(0f to Color(0xFF0E3A6E), 0.6f to Color(0xFF2FB5B0), 1f to Color(0x002FB5B0), center = Offset(cx, groundY), radius = w),
        Offset(cx - w, groundY - w * 0.22f), Size(w * 2, w * 0.44f))
    rotate(0f, Offset(cx, groundY)) {
        drawArc(Color(0xCCFF8CC8), spin, 250f, false, Offset(cx - w * 0.8f, groundY - w * 0.17f), Size(w * 1.6f, w * 0.34f), style = Stroke(R * 0.04f, cap = StrokeCap.Round))
        drawArc(Color(0x99FFFFFF), spin + 180f, 140f, false, Offset(cx - w * 0.55f, groundY - w * 0.12f), Size(w * 1.1f, w * 0.24f), style = Stroke(R * 0.025f, cap = StrokeCap.Round))
    }
}


/** Pelota de playa 3D con gajos de colores, sombra en el suelo y giro al rodar. */
fun DrawScope.drawToyBall(x: Float, groundY: Float, R: Float, height: Float, roll: Float) {
    val br = R * 0.28f
    val cy = groundY - br - height * R
    val sh = (1f / (1f + height * 0.6f))
    drawOval(Color.Black.copy(alpha = 0.22f * sh), Offset(x - br * sh, groundY - br * 0.15f), Size(br * 2 * sh, br * 0.3f))
    rotate(roll * 400f, Offset(x, cy)) {
        val cols = listOf(Color(0xFFFF6B6B), Color.White, Color(0xFF4F8BFF), Color.White, Color(0xFFFFD23F), Color.White)
        for (i in 0 until 6) drawArc(cols[i], i * 60f, 60f, true, Offset(x - br, cy - br), Size(br * 2, br * 2))
    }
    drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = 0.6f), 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f),
        center = Offset(x - br * 0.35f, cy - br * 0.4f), radius = br * 1.5f), br, Offset(x, cy))
}

/** Mariposa con alas que aletean (degradados) para perseguirla. */
fun DrawScope.drawButterfly(x: Float, y: Float, R: Float, flap: Float) {
    val w = R * 0.26f; val k = 0.25f + 0.75f * flap
    for (sgn in listOf(-1f, 1f)) {
        val wing = Brush.radialGradient(listOf(Color(0xFFFFE38A), Color(0xFFB18CFF), Color(0xFF6C63FF)), Offset(x + sgn * w * 0.3f * k, y - w * 0.2f), w)
        drawOval(wing, Offset(x + (if (sgn < 0) -w * k else 0f), y - w * 0.85f), Size(w * k, w * 0.8f))
        drawOval(wing, Offset(x + (if (sgn < 0) -w * 0.75f * k else 0f), y - w * 0.1f), Size(w * 0.75f * k, w * 0.6f))
    }
    drawOval(Color(0xFF2B2440), Offset(x - R * 0.025f, y - w * 0.7f), Size(R * 0.05f, w * 1.1f))
    drawLine(Color(0xFF2B2440), Offset(x, y - w * 0.7f), Offset(x - w * 0.25f, y - w * 1.05f), R * 0.012f)
    drawLine(Color(0xFF2B2440), Offset(x, y - w * 0.7f), Offset(x + w * 0.25f, y - w * 1.05f), R * 0.012f)
}


// =====================================================================================
// Tanda 5: accesorios y disfraces nuevos (diseños originales)
// =====================================================================================
private fun deg(r: Float) = Math.toDegrees(r.toDouble()).toFloat()
private val CR = { r: Float -> androidx.compose.ui.geometry.CornerRadius(r) }

/** Gorro caído (Papá Noel o de dormir). */
private fun DrawScope.floppyHat(top: P3, R: Float, yaw: Float, c1: Color, c2: Color, c3: Color, fur: Color, pom: Color, stars: Boolean) {
    translate(top.x, top.y + R * 0.14f) { rotate(deg(-0.08f + yaw * 0.15f), Offset.Zero) {
        val w = R * 0.52f; val h = R * 0.8f
        val cone = Path().apply {
            moveTo(-w, 0f); cubicTo(-w * 0.6f, -h * 0.85f, w * 0.45f, -h * 1.2f, w * 1.3f, -h * 0.5f)
            cubicTo(w * 0.62f, -h * 0.55f, w * 0.72f, -h * 0.2f, w, 0f); close()
        }
        drawPath(cone, lin(-w, 0f, w, 0f, 0f to c1, 0.5f to c2, 1f to c3))
        if (stars) clipPath(cone) { for (k in 0 until 5) drawPath(starPath(-w * 0.5f + k * w * 0.38f, -h * (0.2f + (k % 2) * 0.3f), R * 0.06f, R * 0.025f), Color(0xFFFFE38A)) }
        drawRoundRect(lin(0f, -R * 0.12f, 0f, R * 0.12f, 0f to fur, 1f to fur.shade(0.15f)), Offset(-w * 1.12f, -R * 0.1f), Size(w * 2.24f, R * 0.22f), CR(R * 0.11f))
        ball(w * 1.3f, -h * 0.5f, R * 0.13f, R * 0.13f, pom)
    } }
}

private fun DrawScope.accessoryExtra(parts: ArrayList<Pair<Float, () -> Unit>>, acc: Int, R: Float, yaw: Float, b: Float, s: (Float, Float) -> P3) {
    val top = s(0f, 1.15f)
    fun add(z: Float, f: () -> Unit) { parts += z to f }
    when (acc) {
        10 -> add(R * 2) { floppyHat(top, R, yaw, Color(0xFFFF6B6B), Color(0xFFE02F3A), Color(0xFF8E1520), Color.White, Color(0xFFF4F6FA), false) } // Papá Noel
        15 -> add(R * 2) { floppyHat(top, R, yaw, Color(0xFF8FA8FF), Color(0xFF4E63D6), Color(0xFF26307A), Color(0xFFE8ECFF), Color(0xFFFFE38A), true) } // de dormir
        11 -> add(R * 2) { // gorro de lana con pompón
            translate(top.x, top.y + R * 0.42f) { rotate(deg(yaw * 0.12f), Offset.Zero) {
                val w = R * 0.95f; val h = R * 0.62f
                drawArc(lin(-w, 0f, w, 0f, 0f to Color(0xFF7FE3D1), 0.5f to Color(0xFF2BB39A), 1f to Color(0xFF156B5C)), 180f, 180f, true, Offset(-w, -h), Size(w * 2, h * 2))
                for (k in 1..2) { val f = 1 - k * 0.28f
                    drawArc(Color.White.copy(alpha = 0.3f), 200f, 140f, false, Offset(-w * f, -h * f), Size(w * 2 * f, h * 2 * f), style = Stroke(R * 0.04f)) }
                drawRoundRect(lin(0f, -R * 0.1f, 0f, R * 0.12f, 0f to Color(0xFF34C7AC), 1f to Color(0xFF117A68)), Offset(-w * 1.04f, -R * 0.08f), Size(w * 2.08f, R * 0.2f), CR(R * 0.08f))
                for (k in -5..5) drawLine(Color.Black.copy(alpha = 0.12f), Offset(k * w * 0.18f, -R * 0.06f), Offset(k * w * 0.18f, R * 0.1f), R * 0.02f)
                ball(0f, -h - R * 0.08f, R * 0.17f, R * 0.17f, Color(0xFFFFF2B3))
            } }
        }
        12 -> { // corona de flores
            val cols = listOf(Color(0xFFFF8FAB), Color(0xFFFFD23F), Color(0xFFB79CFF), Color(0xFF8FE3FF), Color.White)
            for (k in 0 until 9) {
                val u = -1.6f + k * 0.4f; val p = s(u, 0.8f); val leaf = s(u + 0.2f, 0.78f)
                add(p.z + R * 0.3f) {
                    val r = R * 0.11f * (0.6f + 0.4f * max(0f, p.nz))
                    drawOval(Color(0xFF4CAF50), Offset(leaf.x - r, leaf.y - r * 0.45f), Size(r * 2, r * 0.9f))
                    for (a in 0 until 5) { val ang = a * 72.0 * PI / 180
                        ball(p.x + cos(ang).toFloat() * r * 0.8f, p.y + sin(ang).toFloat() * r * 0.8f, r * 0.6f, r * 0.6f, cols[k % cols.size]) }
                    ball(p.x, p.y, r * 0.45f, r * 0.45f, Color(0xFFFFB020))
                }
            }
        }
        13, 16 -> { // 13 gafas de buceo · 16 gafas redondas de estudio
            val es = listOf(s(-0.45f, 0.2f), s(0.45f, 0.2f))
            add(R * 0.6f) {
                if (acc == 13) { // correa
                    val l = s(-1.25f, 0.25f); val r = s(1.25f, 0.25f)
                    drawPath(Path().apply { moveTo(l.x, l.y); quadraticTo((l.x + r.x) / 2, es[0].y - R * 0.05f, r.x, r.y) }, Color(0xFF263238), style = Stroke(R * 0.07f))
                }
                for (e in es) {
                    if (e.nz < 0.05f) continue
                    translate(e.x, e.y) { scale(max(0.3f, e.nz), 1f, Offset.Zero) {
                        if (acc == 13) {
                            drawRoundRect(Color(0xFFFFC107), Offset(-R * 0.27f, -R * 0.19f), Size(R * 0.54f, R * 0.38f), CR(R * 0.14f))
                            drawRoundRect(Brush.radialGradient(listOf(Color(0xCCB3E5FC), Color(0x9929B6F6)), Offset(-R * 0.06f, -R * 0.06f), R * 0.3f),
                                Offset(-R * 0.21f, -R * 0.13f), Size(R * 0.42f, R * 0.26f), CR(R * 0.1f))
                        } else {
                            drawCircle(Color(0x33B3E5FC), R * 0.2f, Offset.Zero)
                            drawCircle(Color(0xFF6D4C41), R * 0.2f, Offset.Zero, style = Stroke(R * 0.045f))
                        }
                        drawLine(Color.White.copy(alpha = 0.7f), Offset(-R * 0.12f, -R * 0.08f), Offset(-R * 0.02f, -R * 0.12f), R * 0.03f, StrokeCap.Round)
                    } }
                }
                if (es[0].nz > 0.05f && es[1].nz > 0.05f) drawLine(if (acc == 13) Color(0xFFFFC107) else Color(0xFF6D4C41),
                    Offset(es[0].x + R * 0.2f * es[0].nz, es[0].y - R * 0.03f), Offset(es[1].x - R * 0.2f * es[1].nz, es[1].y - R * 0.03f), R * 0.045f)
            }
        }
        17 -> { // mochila: detrás del cuerpo, con tirantes por delante
            val c = s(0f, -0.1f)
            add(-R * 2.5f) {
                val bx = c.x - yaw * R * 0.6f
                drawRoundRect(lin(bx - R * 0.6f, 0f, bx + R * 0.6f, 0f, 0f to Color(0xFFFFB74D), 0.5f to Color(0xFFF57C00), 1f to Color(0xFF8D4A00)),
                    Offset(bx - R * 0.62f, c.y - R * 0.75f), Size(R * 1.24f, R * 1.15f), CR(R * 0.3f))
                drawRoundRect(Color(0xFFFFCC80), Offset(bx - R * 0.35f, c.y - R * 0.95f), Size(R * 0.7f, R * 0.3f), CR(R * 0.15f))
            }
            for (sg in listOf(-1f, 1f)) { val top = s(sg * 0.55f, 0.45f); val bot = s(sg * 0.6f, -0.55f)
                if (top.nz > 0.1f) add(R * 0.5f) { drawLine(Color(0xFFE65100), Offset(top.x, top.y), Offset(bot.x, bot.y), R * 0.09f, StrokeCap.Round) } }
        }
        14 -> add(R * 2) { // calabaza
            translate(top.x, top.y + R * 0.1f) {
                val w = R * 0.5f; val h = R * 0.4f
                for (k in listOf(-0.55f, 0.55f, -0.27f, 0.27f, 0f)) ball(k * w, -h * 0.55f, w * 0.42f, h * 0.58f, Color(0xFFFF8A1F))
                drawRect(Color(0xFF3E7D2C), Offset(-R * 0.04f, -h * 1.35f), Size(R * 0.08f, R * 0.18f))
                drawPath(Path().apply { moveTo(R * 0.04f, -h * 1.2f); quadraticTo(R * 0.25f, -h * 1.6f, R * 0.32f, -h * 1.05f) }, Color(0xFF3E7D2C), style = Stroke(R * 0.03f, cap = StrokeCap.Round))
                val face = Color(0xFF4A2300).copy(alpha = 0.75f)
                for (sg in listOf(-1f, 1f)) drawPath(Path().apply { moveTo(sg * w * 0.32f, -h * 0.75f); lineTo(sg * w * 0.18f, -h * 0.5f); lineTo(sg * w * 0.46f, -h * 0.5f); close() }, face)
                drawArc(face, 10f, 160f, true, Offset(-w * 0.35f, -h * 0.65f), Size(w * 0.7f, h * 0.45f))
            }
        }
    }
}

private fun DrawScope.outfitExtra(parts: ArrayList<Pair<Float, () -> Unit>>, of: Int, cx: Float, cy: Float, R: Float, yaw: Float, s: (Float, Float) -> P3) {
    fun add(z: Float, f: () -> Unit) { parts += z to f }
    val top = s(0f, 1.15f)
    fun surfLine(v: Float, u0: Float, u1: Float, minNz: Float = 0f) = (0..24).map { k -> s(u0 + k * (u1 - u0) / 24, v) }.filter { it.nz > minNz }
    fun cape(c1: Color, c2: Color, c3: Color, stars: Boolean) = add(-R * 3) {
        val sl = s(-0.9f, 0.3f); val sr = s(0.9f, 0.3f)
        val path = Path().apply {
            moveTo(sl.x, sl.y); quadraticTo(cx - R * 1.5f, cy + R * 0.6f, cx - R * 1.2f, cy + R * 1.05f)
            quadraticTo(cx, cy + R * 1.18f, cx + R * 1.2f, cy + R * 1.05f); quadraticTo(cx + R * 1.5f, cy + R * 0.6f, sr.x, sr.y); close()
        }
        drawPath(path, lin(cx - R * 1.3f, 0f, cx + R * 1.3f, 0f, 0f to c3, 0.25f to c1, 0.5f to c2, 0.75f to c1, 1f to c3))
        if (stars) clipPath(path) { for (k in 0 until 8) drawPath(starPath(cx - R * 1.1f + k * R * 0.32f, cy + R * (0.3f + (k % 3) * 0.25f), R * 0.06f, R * 0.025f), Color(0xFFFFE38A)) }
        for (p in listOf(sl, sr)) ball(p.x, p.y, R * 0.07f, R * 0.07f, Color(0xFFFFC83D))
    }
    when (of) {
        5 -> { // pirata: pañuelo con lunares y parche
            add(R * 2) {
                translate(top.x, top.y + R * 0.45f) { rotate(deg(yaw * 0.12f), Offset.Zero) {
                    val w = R * 0.98f; val h = R * 0.55f
                    val dome = Path().apply { addArc(Rect(-w, -h, w, h), 180f, 180f); close() }
                    drawPath(dome, lin(-w, 0f, w, 0f, 0f to Color(0xFFFF5A5A), 0.5f to Color(0xFFD62828), 1f to Color(0xFF7A0F14)))
                    clipPath(dome) { for (k in 0 until 7) drawCircle(Color.White.copy(alpha = 0.85f), R * 0.05f, Offset(-w * 0.75f + k * w * 0.25f, -h * (0.3f + (k % 2) * 0.35f))) }
                    // nudo y puntas
                    ball(w * 0.95f, -h * 0.05f, R * 0.1f, R * 0.1f, Color(0xFFD62828))
                    for (sg in listOf(0.25f, 0.6f)) drawPath(Path().apply { moveTo(w * 0.95f, 0f); lineTo(w * 1.15f, h * sg + R * 0.15f); lineTo(w * 0.85f, h * sg + R * 0.1f); close() }, Color(0xFFB71C1C))
                } }
            }
            val e = s(0.45f, 0.2f)
            if (e.nz > 0.05f) add(R * 0.7f) {
                val l = s(-0.2f, 0.75f); val r = s(1.2f, 0.05f)
                drawLine(Color(0xFF1A1A1A), Offset(l.x, l.y), Offset(r.x, r.y), R * 0.035f)
                translate(e.x, e.y) { scale(max(0.3f, e.nz), 1f, Offset.Zero) { drawOval(Color(0xFF1A1A1A), Offset(-R * 0.19f, -R * 0.16f), Size(R * 0.38f, R * 0.32f)) } }
            }
        }
        6 -> { // chef: gorro alto y pañuelo al cuello
            add(R * 2) {
                translate(top.x, top.y + R * 0.15f) { rotate(deg(yaw * 0.1f), Offset.Zero) {
                    val w = R * 0.45f; val h = R * 0.55f
                    drawRect(lin(-w, 0f, w, 0f, 0f to Color.White, 0.6f to Color(0xFFF1F3F8), 1f to Color(0xFFC9CED9)), Offset(-w, -h), Size(w * 2, h))
                    for (k in listOf(-0.55f, 0.55f, 0f)) ball(k * w, -h - R * 0.12f, R * 0.32f, R * 0.26f, Color(0xFFF7F8FC))
                    drawRoundRect(Color(0xFFE6E9F0), Offset(-w * 1.05f, -R * 0.08f), Size(w * 2.1f, R * 0.14f), CR(R * 0.05f))
                } }
            }
            add(R * 0.4f) { surfLine(-0.6f, -1.3f, 1.3f, -0.1f).let { pts -> shadedBand(pts, R * 0.16f, Color(0xFFE53935)) }
                val k = s(0.3f, -0.68f); if (k.nz > 0f) ball(k.x, k.y + R * 0.06f, R * 0.11f, R * 0.09f, Color(0xFFE53935)) }
        }
        7 -> { // mago: capa estrellada y sombrero puntiagudo
            cape(Color(0xFF5E35B1), Color(0xFF7E57C2), Color(0xFF311B92), true)
            add(R * 2) {
                translate(top.x, top.y + R * 0.12f) { rotate(deg(-0.1f + yaw * 0.15f), Offset.Zero) {
                    val bw = R * 0.85f; val bh = R * 0.16f; val w = R * 0.42f; val h = R * 1.05f
                    drawOval(lin(-bw, 0f, bw, 0f, 0f to Color(0xFF7E57C2), 1f to Color(0xFF311B92)), Offset(-bw, -bh), Size(bw * 2, bh * 2))
                    val cone = Path().apply { moveTo(-w, 0f); quadraticTo(-w * 0.2f, -h * 0.6f, w * 0.35f, -h); quadraticTo(w * 0.2f, -h * 0.5f, w, 0f); close() }
                    drawPath(cone, lin(-w, 0f, w, 0f, 0f to Color(0xFF9575CD), 0.5f to Color(0xFF5E35B1), 1f to Color(0xFF311B92)))
                    clipPath(cone) { for (k in 0 until 4) drawPath(starPath(-w * 0.4f + k * w * 0.3f, -h * (0.2f + k * 0.18f), R * 0.07f, R * 0.03f), Color(0xFFFFE38A)) }
                    drawRect(Color(0xFFFFC83D), Offset(-w * 0.95f, -R * 0.12f), Size(w * 1.9f, R * 0.08f))
                } }
            }
        }
        8 -> { // bombero: casco rojo con placa
            add(R * 2) {
                translate(top.x, top.y + R * 0.4f) { rotate(deg(yaw * 0.12f), Offset.Zero) {
                    val w = R * 0.95f; val h = R * 0.62f
                    drawOval(lin(-w * 1.25f, 0f, w * 1.25f, 0f, 0f to Color(0xFFFF6E40), 0.5f to Color(0xFFD32F2F), 1f to Color(0xFF7F0000)), Offset(-w * 1.25f, -R * 0.08f), Size(w * 2.5f, R * 0.22f))
                    drawArc(lin(-w, 0f, w, 0f, 0f to Color(0xFFFF7961), 0.5f to Color(0xFFE53935), 1f to Color(0xFF8E0000)), 180f, 180f, true, Offset(-w, -h), Size(w * 2, h * 2))
                    drawLine(Color(0xFFB71C1C), Offset(0f, -h), Offset(0f, 0f), R * 0.08f)
                    ball(0f, -h * 0.45f, R * 0.17f, R * 0.15f, Color(0xFFFFD54F))
                    drawPath(starPath(0f, -h * 0.45f, R * 0.09f, R * 0.04f), Color(0xFFE65100))
                } }
            }
        }
        9 -> { // dinosaurio: cresta de pinchos por encima y por detrás
            for (k in 0 until 7) {
                val v = 0.95f + k * 0.24f
                val p = s(0f, v)
                val dx = p.x - cx; val dy = p.y - cy; val l = max(1f, hypot(dx, dy))
                add(p.z - R * 0.15f) {
                    val tip = Offset(p.x + dx / l * R * 0.32f, p.y + dy / l * R * 0.32f)
                    val nx = -dy / l * R * 0.14f; val ny = dx / l * R * 0.14f
                    drawPath(Path().apply { moveTo(p.x - nx, p.y - ny); lineTo(tip.x, tip.y); lineTo(p.x + nx, p.y + ny); close() },
                        lin(p.x, p.y, tip.x, tip.y, 0f to Color(0xFF388E3C), 1f to Color(0xFFA5D6A7)))
                }
            }
        }
        10 -> { // superhéroe: capa y emblema
            cape(Color(0xFFE53935), Color(0xFFFF5252), Color(0xFF8E0000), false)
            val c = s(0f, -0.38f)
            if (c.nz > 0.1f) add(R * 0.5f) {
                translate(c.x, c.y) { scale(max(0.4f, c.nz), 1f, Offset.Zero) {
                    drawCircle(Color(0xFFFFD54F), R * 0.17f, Offset.Zero)
                    drawCircle(Color(0xFFE65100), R * 0.17f, Offset.Zero, style = Stroke(R * 0.03f))
                    drawPath(starPath(0f, 0f, R * 0.11f, R * 0.045f), Color(0xFFE53935))
                } }
            }
        }
    }
}

/** Accesorio de temporada automático si no lleva ninguno: gorro de Papá Noel en Navidad y calabaza en Halloween. */
fun seasonalAccessory(acc: Int, d: java.time.LocalDate = java.time.LocalDate.now()): Int {
    if (acc != 0) return acc
    val md = d.monthValue * 100 + d.dayOfMonth
    return when {
        md >= 1220 || md <= 106 -> 10
        md in 1025..1031 -> 14
        else -> 0
    }
}
