package com.nubo.pet.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Fondo animado independiente, para que Nubo pueda pasear por encima. El suelo coincide con el de [Creature]. */
@Composable
fun SceneBackground(scene: Int, level: Int, modifier: Modifier = Modifier, tilt: () -> Float = { 0f }) {
    val clock = rememberInfiniteTransition(label = "scene").animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t")
    // paralaje: al inclinar el móvil, el fondo se desplaza un poco al contrario que Nubo
    Canvas(modifier.graphicsLayer { scaleX = 1.08f; scaleY = 1.08f; translationX = -tilt() * size.width * 0.035f }) {
        val stage = when { level >= 6 -> 1f; level >= 3 -> 0.9f; else -> 0.78f }
        val r = size.minDimension * 0.30f * stage
        drawScene(scene, java.time.LocalTime.now().hour, clock.value, center.y + r)
    }
}

/**
 * Escenarios animados detrás de Nubo (dibujados con código, sin imágenes):
 * 0 Cielo real (cambia con la hora: día, atardecer, noche con luna y estrellas), 1 Prado, 2 Playa, 3 Espacio, 4 Bosque, 5 Nieve.
 * [time] en segundos, para nubes, olas, estrellas que titilan, luciérnagas y copos.
 */
fun DrawScope.drawScene(scene: Int, hour: Int, time: Float, groundY: Float) {
    val W = size.width; val H = size.height
    fun sky(vararg c: Long) = drawRect(Brush.verticalGradient(c.map { Color(it) }, 0f, groundY), size = size)
    fun hash(i: Int, k: Double) = abs((sin(i * k) * 43758.5453) % 1.0).toFloat()
    fun stars(n: Int, seed: Double) {
        for (i in 0 until n) {
            val tw = 0.4f + 0.6f * abs(sin(time * 2 + i))
            drawCircle(Color.White.copy(alpha = tw), 1.5f + (i % 3) * 0.8f, Offset(hash(i, 12.9898 + seed) * W, hash(i, 78.233 + seed) * groundY * 0.85f))
        }
    }
    fun cloud(x: Float, y: Float, s: Float) = listOf(Triple(0f, 0f, 1f), Triple(0.8f, -0.3f, 0.8f), Triple(1.5f, 0.05f, 0.7f), Triple(-0.7f, 0.1f, 0.65f))
        .forEach { (dx, dy, k) -> drawCircle(Color.White.copy(alpha = 0.9f), s * 0.6f * k + s * 0.25f, Offset(x + dx * s, y + dy * s)) }
    fun hills(c1: Long, c2: Long) {
        drawPath(Path().apply {
            moveTo(0f, groundY - H * 0.05f)
            quadraticTo(W * 0.3f, groundY - H * 0.16f, W * 0.62f, groundY - H * 0.06f)
            quadraticTo(W * 0.85f, groundY - H * 0.12f, W, groundY - H * 0.07f)
            lineTo(W, H); lineTo(0f, H); close()
        }, Color(c1))
        drawRect(Color(c2), Offset(0f, groundY - H * 0.015f), Size(W, H))
    }
    fun tri(c: Color, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
        drawPath(Path().apply { moveTo(x1, y1); lineTo(x2, y2); lineTo(x3, y3); close() }, c)

    var s = scene
    if (scene == 0) {
        val night = hour >= 21 || hour < 6
        val dusk = hour in 18..20 || hour in 6..7
        if (night) {
            sky(0xFF0B1030, 0xFF1E2A6B, 0xFF3B3F95); stars(40, 0.17)
            drawCircle(Color(0xFFFFF3C4), H * 0.06f, Offset(W * 0.8f, H * 0.18f))
            drawCircle(Color(0xFF1A2459), H * 0.055f, Offset(W * 0.8f + H * 0.025f, H * 0.17f))
            hills(0xFF1F3A3A, 0xFF24503F); return
        }
        if (dusk) {
            sky(0xFFFF9A8B, 0xFFFECFEF, 0xFFFFD9A0)
            drawCircle(Color(0xE6FFC85A), H * 0.08f, Offset(W * 0.78f, groundY - H * 0.12f))
            hills(0xFF6FAF6A, 0xFF5E9C5A); return
        }
        s = 1
    }
    when (s) {
        1 -> {
            sky(0xFF8EC9FF, 0xFFCDE9FF, 0xFFEAF6FF)
            drawCircle(Color(0x40FFE07A), H * 0.1f, Offset(W * 0.84f, H * 0.15f))
            drawCircle(Color(0xFFFFE07A), H * 0.07f, Offset(W * 0.84f, H * 0.15f))
            cloud(((time * 12) % (W + 200)) - 100, H * 0.2f, H * 0.05f)
            cloud(((time * 7 + W * 0.6f) % (W + 200)) - 100, H * 0.32f, H * 0.035f)
            hills(0xFF8FD16F, 0xFF76BF5B)
            val petals = listOf(Color(0xFFFF8FAB), Color.White, Color(0xFFFFD23F))
            for (i in 0 until 9) {
                val fx = ((i * 0.113f + 0.05f) % 1f) * W; val fy = groundY + H * 0.02f + (i % 3) * H * 0.03f
                for (a in 0 until 5) {
                    val ang = Math.toRadians(a * 72.0)
                    drawCircle(petals[i % 3], 3.5f, Offset(fx + cos(ang).toFloat() * 4.5f, fy + sin(ang).toFloat() * 4.5f))
                }
                drawCircle(Color(0xFFFFB020), 2.6f, Offset(fx, fy))
            }
        }
        2 -> {
            sky(0xFF5EC8F2, 0xFFBDEBFF, 0xFFFFF1D0)
            drawCircle(Color(0xFFFFE07A), H * 0.07f, Offset(W * 0.18f, H * 0.16f))
            drawRect(Color(0xFF2E9CCA), Offset(0f, groundY - H * 0.13f), Size(W, H * 0.1f))
            for (i in 0 until 7) drawArc(Color.White.copy(alpha = 0.7f), 200f, 140f, false,
                Offset(i * W / 6 + ((time * 15) % (W / 6)) - W / 12, groundY - H * 0.12f), Size(W / 8, H * 0.03f), style = Stroke(3f))
            drawRect(Color(0xFFF6D79A), Offset(0f, groundY - H * 0.035f), Size(W, H))
            drawCircle(Color(0xFFFF9F5A), 7f, Offset(W * 0.12f, groundY + H * 0.06f))
            drawPath(starPath(W * 0.9f, groundY + H * 0.08f, 10f, 4f), Color(0xFFFF7A59))
        }
        3 -> {
            sky(0xFF0A0620, 0xFF24104F, 0xFF3A1C71); stars(55, 0.43)
            val pc = Offset(W * 0.2f, H * 0.22f)
            drawCircle(Color(0xFFFF9F5A), H * 0.07f, pc)
            rotate(-20f, pc) { drawOval(Color(0xCCFFD68C), Offset(pc.x - H * 0.12f, pc.y - H * 0.025f), Size(H * 0.24f, H * 0.05f), style = Stroke(4f)) }
            drawOval(Color(0xFF8D8AA6), Offset(W / 2 - W * 0.9f, groundY + H * 0.35f - H * 0.38f), Size(W * 1.8f, H * 0.76f))
            listOf(Triple(0.25f, 0.06f, 14f), Triple(0.7f, 0.1f, 20f), Triple(0.85f, 0.04f, 10f)).forEach { (x, y, rr) ->
                drawOval(Color(0x733C375A), Offset(W * x - rr, groundY + H * y - rr * 0.4f), Size(rr * 2, rr * 0.8f))
            }
        }
        4 -> {
            sky(0xFF4F8A72, 0xFFA8D5BA, 0xFFE3F2E1)
            for (i in 0 until 8) {
                val x = i * W / 7 - 10; val th = H * (0.22f + (i % 3) * 0.06f)
                tri(Color(if (i % 2 == 1) 0xFF2F6B4F else 0xFF3E7F5C), x, groundY - th, x - th * 0.32f, groundY - H * 0.02f, x + th * 0.32f, groundY - H * 0.02f)
            }
            drawRect(Color(0xFF3F7A4C), Offset(0f, groundY - H * 0.015f), Size(W, H))
            for (i in 0 until 6) drawCircle(Color(0xFFFFF08C).copy(alpha = (0.5f + 0.5f * sin(time * 3 + i)).coerceIn(0f, 1f)), 3f,
                Offset(((i * 0.17f + (time * 0.02f) % 1f) % 1f) * W, H * 0.3f + sin(time * 2 + i) * H * 0.08f))
        }
        5 -> {
            sky(0xFFA9C6E8, 0xFFDCE9F7, 0xFFF4F8FD)
            hills(0xFFFFFFFF, 0xFFEEF4FB)
            for (i in 0 until 4) {
                val x = W * (0.1f + i * 0.27f)
                tri(Color(0xFF3D6E68), x, groundY - H * 0.25f, x - H * 0.07f, groundY - H * 0.05f, x + H * 0.07f, groundY - H * 0.05f)
                tri(Color.White, x, groundY - H * 0.25f, x - H * 0.04f, groundY - H * 0.15f, x + H * 0.04f, groundY - H * 0.15f)
            }
            for (i in 0 until 45) {
                val x = ((i * 0.137f) % 1f) * W + sin(time + i) * 10f
                val y = ((i * 0.071f + time * 0.05f * (1 + i % 3) / 2f) % 1f) * H
                drawCircle(Color.White.copy(alpha = 0.95f), 2f + (i % 3), Offset(x, y))
            }
        }
    }
}
