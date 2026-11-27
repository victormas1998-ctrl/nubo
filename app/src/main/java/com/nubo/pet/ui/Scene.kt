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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Fondo animado independiente, para que Nubo pueda pasear por encima. El suelo coincide con el de [Creature]. */
@Composable
fun SceneBackground(scene: Int, level: Int, modifier: Modifier = Modifier, raining: Boolean = false, photoStamp: Int = 0, garden: Int = 0, tilt: () -> Float = { 0f }) {
    // 📷 «Mi foto»: tu foto de fondo, un poco oscurecida para que Nubo destaque
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val photo = androidx.compose.runtime.remember(scene, photoStamp) {
        if (scene != 11) null else runCatching { android.graphics.BitmapFactory.decodeFile(java.io.File(ctx.filesDir, "fondo.jpg").path)?.asImageBitmap() }.getOrNull()
    }
    val clock = rememberInfiniteTransition(label = "scene").animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t")
    // paralaje: al inclinar el móvil, el fondo se desplaza un poco al contrario que Nubo
    Canvas(modifier.graphicsLayer { scaleX = 1.08f; scaleY = 1.08f; translationX = -tilt() * size.width * 0.035f }) {
        val stage = when { level >= 6 -> 1f; level >= 3 -> 0.9f; else -> 0.78f }
        val r = size.minDimension * 0.30f * stage
        if (photo != null) {
            val sc = maxOf(size.width / photo.width, size.height / photo.height)
            val w = (photo.width * sc).toInt(); val h = (photo.height * sc).toInt()
            drawImage(photo, dstOffset = androidx.compose.ui.unit.IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = androidx.compose.ui.unit.IntSize(w, h))
            drawRect(Color.Black.copy(alpha = 0.18f), size = size)
        } else drawScene(scene, java.time.LocalTime.now().hour, clock.value, center.y + r, raining, garden)
    }
}

/**
 * Escenarios animados detrás de Nubo (dibujados con código, sin imágenes):
 * 0 Cielo real (cambia con la hora: día, atardecer, noche con luna y estrellas), 1 Prado, 2 Playa, 3 Espacio, 4 Bosque, 5 Nieve.
 * [time] en segundos, para nubes, olas, estrellas que titilan, luciérnagas y copos.
 */
fun DrawScope.drawScene(scene: Int, hour: Int, time: Float, groundY: Float, raining: Boolean = false, garden: Int = 0) {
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

    val today = java.time.LocalDate.now()
    var s = if (scene == 10) 1 + today.dayOfYear % 9 else if (scene == 11) 1 else scene     // sorpresa diaria · «Mi foto» sin foto = prado
    // ---- efectos de temporada encima de cualquier escenario (se dibujan al final)
    val md = today.monthValue * 100 + today.dayOfMonth
    val night = hour >= 21 || hour < 6
    fun seasonal() {
        if (raining && s in setOf(0, 1, 2, 4, 7)) for (i in 0 until 50) {   // llueve de verdad (según el último parte del tiempo)
            val x = ((i * 0.137f + time * 0.07f) % 1f) * W; val y = ((i * 0.071f + time * 0.9f) % 1f) * groundY
            drawLine(Color(0xAACFE8FF), Offset(x, y), Offset(x - 4f, y + 16f), 2f)
        }
        if (s in setOf(0, 1, 4, 7) && (today.monthValue == 12 || today.monthValue <= 2)) for (i in 0 until 30) {   // nieve en invierno
            val x = ((i * 0.193f) % 1f) * W + sin(time * 0.8f + i) * 8f
            val y = ((i * 0.083f + time * 0.03f * (1 + i % 3) / 2f) % 1f) * groundY
            drawCircle(Color.White.copy(alpha = 0.85f), 1.6f + (i % 3), Offset(x, y))
        }
        if (today.monthValue == 12) {   // luces de Navidad
            val n = 12
            drawPath(Path().apply { moveTo(0f, H * 0.04f); for (k in 1..n) quadraticTo(W * (k - 0.5f) / n, H * 0.075f, W * k / n, H * 0.04f) }, Color(0xFF2E7D32), style = Stroke(2f))
            val cols = listOf(Color(0xFFFF5252), Color(0xFFFFD740), Color(0xFF69F0AE), Color(0xFF40C4FF))
            for (k in 0 until n) { val on = ((time * 2).toInt() + k) % 2 == 0
                drawCircle(cols[k % cols.size].copy(alpha = if (on) 1f else 0.35f), 4.5f, Offset(W * (k + 0.5f) / n, H * 0.062f)) }
        }
        if (md in 1025..1031) for (i in 0 until 3) {   // murciélagos de Halloween
            val x = ((time * 0.05f + i * 0.33f) % 1f) * W; val y = H * (0.12f + i * 0.07f) + sin(time * 3 + i) * H * 0.02f
            val f = sin(time * 14 + i) * 6f
            drawPath(Path().apply { moveTo(x - 14f, y - f); quadraticTo(x - 6f, y + 2f, x, y); quadraticTo(x + 6f, y + 2f, x + 14f, y - f); quadraticTo(x, y + 8f, x - 14f, y - f) }, Color(0xFF2B2440))
        }
        if (night && s in setOf(0, 3)) {   // estrella fugaz de vez en cuando
            val t = time % 9f
            if (t < 1.2f) { val k = t / 1.2f; val x0 = W * (0.15f + 0.5f * ((time / 9f).toInt() % 3) / 3f)
                drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), Offset(x0 + k * W * 0.3f - 60f, H * 0.1f + k * H * 0.12f - 25f), Offset(x0 + k * W * 0.3f, H * 0.1f + k * H * 0.12f)),
                    Offset(x0 + k * W * 0.3f - 60f, H * 0.1f + k * H * 0.12f - 25f), Offset(x0 + k * W * 0.3f, H * 0.1f + k * H * 0.12f), 2.5f) }
        }
    }
    /** Luna en su fase real (calculada con la fecha, sin internet). */
    fun moon(c: Offset, r: Float, skyColor: Color) {
        val days = (System.currentTimeMillis() / 86_400_000.0) - 10962.76   // luna nueva del 6-1-2000
        val ph = ((days % 29.530588853) / 29.530588853).toFloat().let { if (it < 0) it + 1 else it }
        val lit = if (ph < 0.5f) ph * 2 else (1 - ph) * 2
        drawCircle(Color(0xFFFFF3C4), r, c)
        val off = lit * 2 * r * (if (ph < 0.5f) -1 else 1)
        if (lit < 0.98f) drawCircle(skyColor, r * 1.02f, Offset(c.x + off, c.y))
    }
    if (scene == 0) {
        val night = hour >= 21 || hour < 6
        val dusk = hour in 18..20 || hour in 6..7
        if (night) {
            sky(0xFF0B1030, 0xFF1E2A6B, 0xFF3B3F95); stars(40, 0.17)
            moon(Offset(W * 0.8f, H * 0.18f), H * 0.06f, Color(0xFF151D52))
            hills(0xFF1F3A3A, 0xFF24503F)
            for (i in 0 until 8) { // luciérnagas de noche
                val a = (0.4f + 0.6f * sin(time * 2.5f + i * 1.7f)).coerceIn(0f, 1f)
                val fx = ((i * 0.131f + sin(time * 0.3f + i) * 0.05f) % 1f + 1f) % 1f * W; val fy = groundY - H * (0.04f + (i % 4) * 0.05f) + sin(time * 1.3f + i) * H * 0.02f
                drawCircle(Color(0x55FFF59D).copy(alpha = 0.3f * a), 9f, Offset(fx, fy)); drawCircle(Color(0xFFFFF59D).copy(alpha = a), 2.5f, Offset(fx, fy))
            }
            seasonal(); return
        }
        if (dusk) {
            sky(0xFFFF9A8B, 0xFFFECFEF, 0xFFFFD9A0)
            drawCircle(Color(0xE6FFC85A), H * 0.08f, Offset(W * 0.78f, groundY - H * 0.12f))
            hills(0xFF6FAF6A, 0xFF5E9C5A); seasonal(); return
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
            for (i in 0 until 9 + garden.coerceAtMost(40)) {   // las flores del jardín que regáis juntos
                val fx = ((i * 0.113f + 0.05f) % 1f) * W; val fy = groundY + H * 0.02f + (i % 4) * H * 0.025f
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
        6 -> { // acuario: agua, plantas que se mecen, burbujas y grava
            drawRect(Brush.verticalGradient(listOf(Color(0xFF6FD3F5), Color(0xFF2B9ED6), Color(0xFF15628F)), 0f, H), size = size)
            for (i in 0 until 5) drawRect(Color.White.copy(alpha = 0.06f), Offset(W * (0.1f + i * 0.2f) + sin(time + i) * 10f, 0f), Size(W * 0.05f, groundY))
            for (i in 0 until 7) {
                val x = W * (0.05f + i * 0.15f); val hgt = H * (0.18f + (i % 3) * 0.07f); val sway = sin(time * 1.3f + i) * 14f
                drawPath(Path().apply { moveTo(x, groundY); quadraticTo(x + sway, groundY - hgt * 0.5f, x + sway * 1.4f, groundY - hgt) }, Color(if (i % 2 == 0) 0xFF2E9E5B else 0xFF4CC17A), style = Stroke(9f, cap = StrokeCap.Round))
            }
            for (i in 0 until 14) { val y = groundY - ((time * 30f + i * 53f) % groundY); val x = W * ((i * 0.137f) % 1f) + sin(time * 2 + i) * 6f
                drawCircle(Color.White.copy(alpha = 0.55f), 3f + i % 3, Offset(x, y), style = Stroke(1.5f)) }
            drawRect(Color(0xFFD7C49E), Offset(0f, groundY - H * 0.01f), Size(W, H))
            for (i in 0 until 40) drawCircle(listOf(Color(0xFFB59A6A), Color(0xFFEEDFC0), Color(0xFF9C8256))[i % 3], 3f, Offset(W * ((i * 0.071f) % 1f), groundY + H * 0.01f + (i % 4) * H * 0.02f))
        }
        7 -> { // lago al atardecer
            sky(0xFF2B1B54, 0xFFB24A7A, 0xFFFFA45C)
            drawCircle(Color(0xFFFFD27F), H * 0.09f, Offset(W * 0.5f, groundY - H * 0.12f))
            drawPath(Path().apply { moveTo(0f, groundY - H * 0.12f); quadraticTo(W * 0.25f, groundY - H * 0.24f, W * 0.45f, groundY - H * 0.12f); lineTo(0f, groundY - H * 0.12f) }, Color(0xFF3A2350))
            drawPath(Path().apply { moveTo(W * 0.55f, groundY - H * 0.12f); quadraticTo(W * 0.8f, groundY - H * 0.28f, W, groundY - H * 0.12f); lineTo(W * 0.55f, groundY - H * 0.12f) }, Color(0xFF2E1C44))
            drawRect(Brush.verticalGradient(listOf(Color(0xFFE07A5F), Color(0xFF3D2C5E)), groundY - H * 0.12f, groundY), Offset(0f, groundY - H * 0.12f), Size(W, H * 0.12f))
            for (i in 0 until 6) drawLine(Color(0xFFFFD27F).copy(alpha = 0.6f), Offset(W * 0.5f - W * (0.12f - i * 0.015f), groundY - H * (0.1f - i * 0.016f)),
                Offset(W * 0.5f + W * (0.12f - i * 0.015f) + sin(time * 2 + i) * 6f, groundY - H * (0.1f - i * 0.016f)), 3f)
            drawRect(Color(0xFF4E3B2A), Offset(0f, groundY - H * 0.005f), Size(W, H))
        }
        8 -> { // cueva de cristales que brillan
            drawRect(Brush.verticalGradient(listOf(Color(0xFF120D24), Color(0xFF2A1F4A), Color(0xFF1B1433)), 0f, H), size = size)
            val cols = listOf(Color(0xFF7CF4FF), Color(0xFFD38CFF), Color(0xFF8CFFB4), Color(0xFFFF9CE0))
            for (i in 0 until 9) {
                val x = W * ((i * 0.117f + 0.03f) % 1f); val top = i % 2 == 0; val hgt = H * (0.08f + (i % 3) * 0.04f)
                val glow = 0.55f + 0.45f * abs(sin(time * 1.5f + i))
                val c = cols[i % cols.size].copy(alpha = glow)
                if (top) tri(c, x - 12f, 0f, x + 12f, 0f, x, hgt) else tri(c, x - 14f, groundY, x + 14f, groundY, x, groundY - hgt)
                drawCircle(cols[i % cols.size].copy(alpha = 0.15f * glow), hgt * 0.8f, Offset(x, if (top) hgt * 0.5f else groundY - hgt * 0.5f))
            }
            drawRect(Color(0xFF2A2140), Offset(0f, groundY - H * 0.005f), Size(W, H))
        }
        9 -> { // fondo marino con peces que pasan
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0E6BA8), Color(0xFF0A3D6B), Color(0xFF061E3A)), 0f, H), size = size)
            for (i in 0 until 4) {
                val dir = if (i % 2 == 0) 1 else -1
                val x = ((time * (18f + i * 6f) * dir + i * W * 0.3f) % (W + 80f) + W + 80f) % (W + 80f) - 40f
                val y = H * (0.15f + i * 0.12f); val c = listOf(Color(0xFFFFB74D), Color(0xFFFF8A80), Color(0xFF80DEEA), Color(0xFFFFF176))[i]
                drawOval(c, Offset(x - 16f, y - 8f), Size(32f, 16f))
                tri(c, x - dir * 14f, y, x - dir * 26f, y - 9f, x - dir * 26f, y + 9f)
                drawCircle(Color(0xFF263238), 2f, Offset(x + dir * 9f, y - 2f))
            }
            for (i in 0 until 10) { val y = groundY - ((time * 25f + i * 61f) % groundY); drawCircle(Color.White.copy(alpha = 0.4f), 2.5f + i % 3, Offset(W * ((i * 0.19f) % 1f), y), style = Stroke(1.2f)) }
            drawRect(Color(0xFFC9B27C), Offset(0f, groundY - H * 0.01f), Size(W, H))
            drawPath(starPath(W * 0.15f, groundY + H * 0.05f, 11f, 4.5f), Color(0xFFFF7043))
            for (i in 0 until 3) { val x = W * (0.6f + i * 0.12f)
                drawPath(Path().apply { moveTo(x, groundY); quadraticTo(x + sin(time + i) * 10f, groundY - H * 0.08f, x + sin(time + i) * 14f, groundY - H * 0.15f) }, Color(0xFFE57373), style = Stroke(7f, cap = StrokeCap.Round)) }
        }
    }
    seasonal()
}
