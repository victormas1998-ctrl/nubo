package com.nubo.pet.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import com.nubo.pet.Fx
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.random.Random

private class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    val emoji: String?, val color: Color, var life: Float, val size: Float, var rot: Float, val vr: Float, val gravity: Float,
)

/**
 * Capa de efectos: corazones, comida, estrellas, confeti, notas… Solo anima mientras hay partículas
 * (si no hay ninguna, no consume ni un fotograma).
 */
@Composable
fun FxLayer(fx: Flow<Fx>, modifier: Modifier = Modifier) {
    val parts = remember { ArrayList<Particle>() }
    val box = remember { floatArrayOf(1000f, 1000f) }
    var tick by remember { mutableIntStateOf(0) }
    val running = remember { booleanArrayOf(false) }
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER } }

    LaunchedEffect(Unit) {
        fx.collect { f ->
            spawn(parts, f, box[0], box[1]) // todo en el hilo principal: sin bloqueos
            if (!running[0]) { running[0] = true; launch {
                var last = 0L
                while (true) {
                    val alive = withFrameNanos { now ->
                        val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                        last = now
                        parts.forEach { p -> p.vy += p.gravity * dt; p.x += p.vx * dt; p.y += p.vy * dt; p.rot += p.vr * dt; p.life -= dt }
                        parts.removeAll { it.life <= 0f }
                        tick++
                        parts.isNotEmpty()
                    }
                    if (!alive) break
                }
                running[0] = false
            } }
        }
    }

    Canvas(modifier) {
        box[0] = size.width; box[1] = size.height
        @Suppress("UNUSED_VARIABLE") val t = tick
        for (p in parts) {
            val a = p.life.coerceIn(0f, 1f)
            if (p.emoji != null) {
                paint.textSize = p.size; paint.alpha = (a * 255).toInt()
                drawContext.canvas.nativeCanvas.save()
                drawContext.canvas.nativeCanvas.rotate(p.rot, p.x, p.y)
                drawContext.canvas.nativeCanvas.drawText(p.emoji, p.x, p.y, paint)
                drawContext.canvas.nativeCanvas.restore()
            } else rotate(p.rot, Offset(p.x, p.y)) {
                drawRect(p.color.copy(alpha = a), Offset(p.x - p.size / 2, p.y - p.size / 4), Size(p.size, p.size / 2))
            }
        }
    }
}

private fun spawn(list: MutableList<Particle>, f: Fx, w: Float, h: Float) {
    val r = Random
    val cx = w / 2; val cy = h / 2
    fun add(n: Int, emojis: List<String>?, make: (Int) -> FloatArray) {
        repeat(n) { i ->
            val v = make(i) // x, y, vx, vy, life, size, gravity
            list += Particle(v[0], v[1], v[2], v[3], emojis?.random(), CONFETTI.random(), v[4], v[5], r.nextFloat() * 40 - 20, r.nextFloat() * 180 - 90, v[6])
        }
    }
    when (f) {
        Fx.HEARTS -> add(10, listOf("💖", "💕", "❤️", "💗")) { floatArrayOf(cx + r.nextFloat() * 160 - 80, cy, r.nextFloat() * 120 - 60, -150f - r.nextFloat() * 200, 1.6f + r.nextFloat(), 40f + r.nextFloat() * 30, -20f) }
        Fx.FOOD -> add(6, listOf("🍎", "🍪", "🍓", "🍩", "🫐", "🍌")) { floatArrayOf(cx + r.nextFloat() * 240 - 120, -40f, 0f, 120f + r.nextFloat() * 80, (cy + 40) / 220f + 0.3f, 52f, 420f) }
        Fx.STARS -> add(14, listOf("⭐", "✨", "🌟")) { i -> val a = i / 14f * 6.283f; floatArrayOf(cx, cy, kotlin.math.cos(a) * 320, kotlin.math.sin(a) * 320, 1.2f, 36f, 150f) }
        Fx.CONFETTI -> add(70, null) { floatArrayOf(r.nextFloat() * w, -20f - r.nextFloat() * h * 0.3f, r.nextFloat() * 120 - 60, 80f + r.nextFloat() * 160, 3f, 18f + r.nextFloat() * 12, 120f) }
        Fx.QUESTION -> add(3, listOf("❓", "❔")) { floatArrayOf(cx + r.nextFloat() * 200 - 100, cy - 60, r.nextFloat() * 40 - 20, -90f, 1.6f, 48f, 0f) }
        Fx.NOTES -> add(8, listOf("🎵", "🎶")) { floatArrayOf(cx + r.nextFloat() * 120 - 60, cy, r.nextFloat() * 200 - 100, -120f - r.nextFloat() * 80, 2.2f, 44f, -10f) }
        Fx.BUBBLES -> add(16, listOf("🫧")) { floatArrayOf(cx + r.nextFloat() * 300 - 150, cy + 80 + r.nextFloat() * 60, r.nextFloat() * 40 - 20, -80f - r.nextFloat() * 120, 2.2f + r.nextFloat(), 26f + r.nextFloat() * 30, -15f) }
        Fx.RAINBOW -> add(1, listOf("🌈")) { floatArrayOf(cx, cy + 40, 0f, -40f, 3.2f, 170f, -4f) }
        Fx.ZZZ -> add(4, listOf("💤")) { i -> floatArrayOf(cx + 60 + i * 20, cy - 40, 30f, -60f, 2.5f + i * 0.4f, 40f + i * 8, 0f) }
    }
    if (list.size > 300) list.subList(0, list.size - 300).clear()
}

private val CONFETTI = listOf(Color(0xFFFF6B6B), Color(0xFFFFD23F), Color(0xFF3DDC97), Color(0xFF4F8BFF), Color(0xFFB18CFF), Color(0xFFFF8FAB))
