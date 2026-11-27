package com.nubo.pet.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nubo.pet.Look
import com.nubo.pet.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Nubo dibujado 100% con código (sin imágenes): pesa 0 KB y escala a cualquier pantalla.
 * Optimización: las animaciones se leen SOLO en la fase de dibujo, así que no provocan recomposiciones.
 * Gestos: toque (cosquillas), doble toque (salto), mantener (abrazo), deslizar (caricia).
 */
@Composable
fun Creature(
    look: Look,
    mood: Mood,
    level: Int,
    modifier: Modifier = Modifier,
    walking: Boolean = false,
    showScene: Boolean = false,
    tiltX: () -> Float = { 0f },
    tiltY: () -> Float = { 0f },
    onTap: (() -> Unit)? = null,
    onDoubleTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
    onStroke: (() -> Unit)? = null,
    gadget: Boolean = false,
) {
    val inf = rememberInfiniteTransition(label = "nubo")
    val breath: State<Float> = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    val step: State<Float> = inf.animateFloat(0f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing)), label = "s")
    val spin: State<Float> = inf.animateFloat(0f, 360f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "r")
    val clock: State<Float> = inf.animateFloat(0f, 600f, infiniteRepeatable(tween(600_000, easing = LinearEasing)), label = "t")
    val blink = remember { Animatable(0f) }
    val squash = remember { Animatable(0f) }
    val hop = remember { Animatable(0f) }
    val twirl = remember { Animatable(0f) }
    val lookX = remember { Animatable(0f) }
    val lookY = remember { Animatable(0f) }
    val wave = remember { Animatable(0f) }
    val yawn = remember { Animatable(0f) }
    val zoom = remember { Animatable(1f) }
    val yawExtra = remember { Animatable(0f) }
    val shiver = remember { Animatable(0f) }
    var sneezeText by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val moodNow by rememberUpdatedState(mood)

    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(2200, 5200))
            blink.animateTo(1f, tween(70)); blink.animateTo(0f, tween(110))
        }
    }
    // vida propia: mira a su alrededor y de vez en cuando saluda con la manita
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(1800, 4200))
            when (Random.nextInt(if (moodNow == Mood.SLEEPY) 4 else 40)) {
                // estornudo muy de vez en cuando (o bostezo si tiene sueño)
                3 -> if (moodNow == Mood.SLEEPY) { yawn.animateTo(1f, tween(700)); delay(600); yawn.animateTo(0f, tween(500)) }
                     else { squash.animateTo(-0.5f, tween(450)); sneezeText = 1f; squash.animateTo(0.9f, tween(90)); squash.animateTo(0f, spring(0.3f, 300f)); delay(700); sneezeText = 0f }
                0, 4, 5, 6, 7, 8, 9 -> { wave.snapTo(0f); wave.animateTo(1f, tween(1400, easing = LinearEasing)); wave.snapTo(0f) }
                1, 2 -> { lookX.animateTo(0f, tween(400)); lookY.animateTo(0f, tween(400)) }
                else -> {
                    launch { lookX.animateTo(Random.nextFloat() * 1.6f - 0.8f, spring(0.6f, 120f)) }
                    lookY.animateTo(Random.nextFloat() * 1.0f - 0.5f, spring(0.6f, 120f))
                }
            }
        }
    }
    val prevMood = remember { arrayOf(mood) }
    LaunchedEffect(mood) {
        val was = prevMood[0]; prevMood[0] = mood
        if (was == Mood.SLEEPY && mood != Mood.SLEEPY) { // estiramiento al despertar
            squash.animateTo(-1f, tween(600)); delay(300); squash.animateTo(0f, spring(0.4f, 200f))
        }
        if (mood == Mood.EXCITED || mood == Mood.LOVE) { hop.animateTo(1f, tween(140)); hop.animateTo(0f, spring(0.35f, 400f)) }
    }
    // saltos de alegría al subir de nivel
    val prevLevel = remember { intArrayOf(level) }
    LaunchedEffect(level) {
        if (level > prevLevel[0]) repeat(3) { hop.animateTo(1.4f, tween(160)); hop.animateTo(0f, tween(220)) }
        prevLevel[0] = level
    }
    // tiritera de frío en la nieve y en invierno
    LaunchedEffect(look.scene) {
        val cold = look.scene == 5 || java.time.LocalDate.now().monthValue in listOf(12, 1, 2) && look.scene in listOf(0, 1)
        while (cold) { delay(Random.nextLong(6000, 14000)); repeat(10) { shiver.snapTo(if (it % 2 == 0) 1f else -1f); delay(45) }; shiver.snapTo(0f) }
    }
    val paint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; isFakeBoldText = true }
    }

    var gestures: Modifier = Modifier
    if (onTap != null || onDoubleTap != null || onLongPress != null) gestures = gestures.pointerInput(Unit) {
        detectTapGestures(
            onTap = { pos ->
                // mira hacia donde le tocas
                scope.launch { lookX.animateTo(((pos.x - size.width / 2f) / (size.width / 2f)).coerceIn(-1f, 1f), spring(0.6f, 200f)) }
                scope.launch { lookY.animateTo(((pos.y - size.height / 2f) / (size.height / 2f)).coerceIn(-1f, 1f) * 0.6f, spring(0.6f, 200f)) }
                onTap?.invoke(); scope.launch { squash.snapTo(1f); squash.animateTo(0f, spring(0.3f, 300f)) }
                // con las botas de muelles, cada toque es un salto enorme
                if (look.outfit == 3) scope.launch { hop.animateTo(2.2f, tween(260)); hop.animateTo(0f, spring(0.25f, 160f)) }
            },
            onDoubleTap = { onDoubleTap?.invoke(); scope.launch { hop.animateTo(1.6f, tween(180)); hop.animateTo(0f, spring(0.3f, 200f)) }; scope.launch { twirl.snapTo(0f); twirl.animateTo(360f, tween(600)) } },
            onLongPress = { onLongPress?.invoke(); scope.launch { squash.animateTo(-0.8f, tween(250)); squash.animateTo(0f, spring(0.25f, 200f)) } },
        )
    }
    // pellizcar para hacer zoom en la cara y girarlo con dos dedos (vuelve solo al soltar)
    if (onTap != null) gestures = gestures.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var multi = false
            do {
                val ev = awaitPointerEvent()
                if (ev.changes.count { it.pressed } >= 2) {
                    multi = true
                    val z = ev.calculateZoom(); val r = ev.calculateRotation()
                    scope.launch { zoom.snapTo((zoom.value * z).coerceIn(1f, 1.8f)); yawExtra.snapTo((yawExtra.value + r / 60f).coerceIn(-1f, 1f)) }
                    ev.changes.forEach { it.consume() }
                }
            } while (ev.changes.any { it.pressed })
            if (multi) { scope.launch { zoom.animateTo(1f, spring(0.5f, 120f)) }; scope.launch { yawExtra.animateTo(0f, spring(0.5f, 120f)) } }
        }
    }
    if (onStroke != null) gestures = gestures.pointerInput(Unit) {
        var acc = 0f
        detectHorizontalDragGestures(onDragEnd = { acc = 0f }) { _, dx ->
            acc += abs(dx)
            if (acc > 120f) { acc = 0f; onStroke(); scope.launch { squash.snapTo(0.4f); squash.animateTo(0f, spring(0.4f, 300f)) } }
        }
    }

    Canvas(modifier.then(gestures).semantics { contentDescription = "${look.name}, tu ajolote" + when (mood) { Mood.SLEEPY -> ", tiene sueño"; Mood.SAD -> ", está triste"; Mood.HUNGRY -> ", tiene hambre"; Mood.EXCITED -> ", está muy contento"; Mood.LOVE -> ", te quiere"; else -> "" } }) {
        val stage = when { level >= 6 -> 1f; level >= 3 -> 0.9f; else -> 0.78f }
        val r = size.minDimension * 0.30f * stage
        if (showScene) drawScene(look.scene, LocalTime.now().hour, clock.value, center.y + r)
        // burbujitas cuando camina
        if (walking) for (k in 0 until 3) {
            val t = (clock.value * 1.5f + k * 0.33f) % 1f
            drawCircle(Color.White.copy(alpha = 0.5f * (1 - t)), r * 0.05f * (1 + t), Offset(center.x + (k - 1) * r * 0.4f, center.y + r * 0.95f - t * r * 0.6f), style = Stroke(r * 0.015f))
        }
        withTransform({ translate(shiver.value * r * 0.03f, 0f); rotate(twirl.value, center); scale(zoom.value, zoom.value, center) }) {
            drawNubo3D(look, mood, level, breath.value, step.value, spin.value, walking, blink.value, squash.value, hop.value,
                (tiltX() + lookX.value + yawExtra.value).coerceIn(-1f, 1f), (tiltY() + lookY.value).coerceIn(-1f, 1f), wave.value, gadget, yawn.value)
        }
        if (sneezeText > 0f) {
            paint.color = if (showScene) android.graphics.Color.WHITE else android.graphics.Color.DKGRAY
            paint.textSize = r * 0.32f; paint.alpha = 255
            drawContext.canvas.nativeCanvas.drawText("¡Achís!", center.x + r * 0.55f, center.y - r * 0.95f, paint)
            for (k in 0 until 4) drawCircle(Color(0x998FD8FF), r * 0.035f, Offset(center.x + r * (0.5f + k * 0.18f), center.y - r * (0.05f - k * 0.04f)))
        }
        if (mood == Mood.SLEEPY) {
            val b = breath.value
            paint.color = if (showScene) android.graphics.Color.WHITE else android.graphics.Color.GRAY
            paint.textSize = r * 0.3f; paint.alpha = (120 + 135 * b).toInt()
            drawContext.canvas.nativeCanvas.drawText("z", center.x + r * 0.9f, center.y - r * 0.9f - b * r * 0.2f, paint)
            paint.textSize = r * 0.42f
            drawContext.canvas.nativeCanvas.drawText("Z", center.x + r * 1.15f, center.y - r * 1.25f - b * r * 0.3f, paint)
        }
    }
}

internal fun Color.darken(f: Float) = Color(red * (1 - f), green * (1 - f), blue * (1 - f), alpha)
private val INK = Color(0xFF2B2440)
private val PINK = Color(0xFFFF7A9C)
private val RED = Color(0xFFE6455A)

internal fun heartPath(cx: Float, cy: Float, s: Float) = Path().apply {
    moveTo(cx, cy + s * 0.35f)
    cubicTo(cx - s * 1.1f, cy - s * 0.35f, cx - s * 0.45f, cy - s * 1.05f, cx, cy - s * 0.45f)
    cubicTo(cx + s * 0.45f, cy - s * 1.05f, cx + s * 1.1f, cy - s * 0.35f, cx, cy + s * 0.35f)
    close()
}

internal fun starPath(cx: Float, cy: Float, ro: Float, ri: Float) = Path().apply {
    for (i in 0 until 10) {
        val a = Math.toRadians(-90.0 + i * 36)
        val rr = if (i % 2 == 0) ro else ri
        val x = cx + cos(a).toFloat() * rr; val y = cy + sin(a).toFloat() * rr
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.oval(c: Color, x: Float, y: Float, w: Float, h: Float) = drawOval(c, Offset(x, y), Size(w, h))
private fun DrawScope.tri(c: Color, vararg p: Float) = drawPath(Path().apply { moveTo(p[0], p[1]); var i = 2; while (i < p.size) { lineTo(p[i], p[i + 1]); i += 2 }; close() }, c)

fun DrawScope.drawNubo(
    look: Look, mood: Mood, level: Int, b: Float, st: Float, spin: Float, walking: Boolean,
    blink: Float, squash: Float, hop: Float, tx: Float, ty: Float, waveT: Float = 0f,
) {
    val stage = when { level >= 6 -> 1f; level >= 3 -> 0.9f; else -> 0.78f }
    val r = size.minDimension * 0.30f * stage
    val twoPi = (2 * PI).toFloat()
    val bob = if (walking) abs(sin(st * twoPi)) * r * 0.12f else b * r * 0.03f
    val cx = center.x
    val groundY = center.y + r
    val cy = center.y - bob - hop * r * 0.35f
    val body = Color(look.color)
    val dark = body.darken(0.45f)
    val w = r * (1f + 0.03f * b + 0.14f * squash)
    val h = r * (0.95f - 0.03f * b - 0.14f * squash)

    oval(Color.Black.copy(alpha = 0.13f * (1 - min(hop, 1f) * 0.5f)), cx - w * 0.8f, groundY - r * 0.07f, w * 1.6f, r * 0.14f)
    if (level >= 6) for (i in 0 until 6) {
        val a = Math.toRadians((spin + i * 60f).toDouble())
        drawPath(starPath(cx + cos(a).toFloat() * r * 1.45f, cy + sin(a).toFloat() * r * 1.45f * 0.8f, r * 0.07f, r * 0.03f), Color(0xFFFFE38A).copy(alpha = 0.6f + 0.4f * b))
    }
    val phase = if (walking) sin(st * twoPi) else 0f
    for (i in listOf(-1, 1)) {
        val lift = if (walking) max(0f, phase * i) * r * 0.14f else 0f
        oval(dark, cx + i * w * 0.42f - r * 0.2f, groundY - r * 0.2f - lift - min(hop, 1f) * r * 0.3f, r * 0.4f, r * 0.22f)
    }

    rotate(degrees = tx * 7f + phase * 4f, pivot = Offset(cx, groundY)) {
        val top = cy - h
        if (look.ears == 5) drawTail(cx, cy, w, h, r, body, b)
        drawEars(look.ears, cx, top, w, h, r, body, b)
        val wave = if (mood == Mood.EXCITED) sin(st * twoPi) * 25f else 0f
        val hello = if (waveT > 0f) -110f + sin(waveT * twoPi * 3) * 25f else 0f
        for (i in listOf(-1, 1)) {
            val p = Offset(cx + i * w * 0.92f, cy + h * 0.15f)
            rotate(degrees = i * (20f + wave) + (if (i == -1) -hello else 0f), pivot = p) { oval(body.darken(0.15f), p.x - r * 0.12f, cy + h * 0.05f, r * 0.24f, r * 0.36f) }
        }
        oval(body, cx - w, cy - h, w * 2, h * 2)
        clipPath(Path().apply { addOval(Rect(cx - w, cy - h, cx + w, cy + h)) }) { drawPattern(look.pattern, cx, cy, w, h, r, body, spin) }
        oval(Color.White.copy(alpha = 0.22f), cx - w * 0.55f, cy - h * 0.02f, w * 1.1f, h * 0.92f)
        oval(Color.White.copy(alpha = 0.35f), cx - w * 0.62f, cy - h * 0.8f, w * 0.42f, h * 0.28f)
        drawFace(look, mood, cx, cy, w, h, r, blink, tx, ty, b)
        drawAccessory(look.accessory, cx, cy, top, w, h, r, b)
    }
}

/** Acceso para el modelo 3D (Nubo3D.kt). */
internal fun DrawScope.drawEarsFor(ears: Int, cx: Float, top: Float, w: Float, h: Float, r: Float, body: Color, b: Float) = drawEars(ears, cx, top, w, h, r, body, b)
internal fun DrawScope.drawAccessoryFor(acc: Int, cx: Float, cy: Float, top: Float, w: Float, h: Float, r: Float, b: Float) = drawAccessory(acc, cx, cy, top, w, h, r, b)

/** Colita de ajolote que se balancea con la respiración. */
private fun DrawScope.drawTail(cx: Float, cy: Float, w: Float, h: Float, r: Float, body: Color, b: Float) {
    val sway = (b - 0.5f) * r * 0.12f
    drawPath(Path().apply {
        moveTo(cx + w * 0.55f, cy + h * 0.25f)
        quadraticTo(cx + w * 1.25f, cy + h * 0.1f + sway, cx + w * 1.55f, cy - h * 0.2f + sway)
        quadraticTo(cx + w * 1.3f, cy + h * 0.65f, cx + w * 0.5f, cy + h * 0.78f); close()
    }, body.darken(0.08f))
    drawPath(Path().apply {
        moveTo(cx + w * 0.8f, cy + h * 0.3f)
        quadraticTo(cx + w * 1.3f, cy + h * 0.15f + sway, cx + w * 1.5f, cy - h * 0.12f + sway)
    }, Color.White.copy(alpha = 0.35f), style = Stroke(r * 0.035f, cap = StrokeCap.Round))
}

/** Branquias de ajolote: 3 ramitas con flecos a cada lado, que se mueven un poquito. */
private fun DrawScope.drawGills(cx: Float, cy: Float, w: Float, h: Float, r: Float, b: Float) {
    val gill = Color(0xFFE8558A); val frill = Color(0xF2FF78AA)
    for (i in listOf(-1, 1)) for (k in 0 until 3) {
        val root = Offset(cx + i * w * 0.8f, cy - h * 0.42f + k * h * 0.2f)
        val baseDeg = if (i == 1) listOf(-38f, -8f, 22f)[k] else listOf(218f, 188f, 158f)[k]
        val ang = Math.toRadians(baseDeg.toDouble()) + sin(b * PI + k) * 0.06 * i
        val len = r * (if (k == 1) 0.5f else 0.42f)
        val end = Offset(root.x + cos(ang).toFloat() * len, root.y + sin(ang).toFloat() * len)
        drawLine(gill, root, end, r * 0.085f, StrokeCap.Round)
        val n = Offset(-sin(ang).toFloat(), cos(ang).toFloat())
        for (t in listOf(0.4f, 0.65f, 0.9f)) {
            val p = root + (end - root) * t
            for (s in listOf(-1f, 1f)) drawCircle(frill, r * 0.045f, p + n * (s * r * 0.055f))
        }
        drawCircle(frill, r * 0.06f, end)
    }
}

private fun DrawScope.drawEars(ears: Int, cx: Float, top: Float, w: Float, h: Float, r: Float, body: Color, b: Float) {
    if (ears == 5) { drawGills(cx, top + h, w, h, r, b); return }
    val pink = Color(0xCCFF8FAB)
    for (i in listOf(-1, 1)) when (ears) {
        1 -> {
            tri(body, cx + i * w * 0.25f, top + h * 0.12f, cx + i * w * 0.85f, top + h * 0.35f, cx + i * w * 0.72f, top - h * 0.38f)
            tri(pink, cx + i * w * 0.38f, top + h * 0.16f, cx + i * w * 0.74f, top + h * 0.3f, cx + i * w * 0.67f, top - h * 0.15f)
        }
        2 -> {
            val e = Offset(cx + i * w * 0.32f, top - r * 0.32f)
            rotate(i * 12f, e) {
                oval(body, e.x - r * 0.15f, e.y - r * 0.48f, r * 0.3f, r * 0.96f)
                oval(pink, e.x - r * 0.07f, e.y - r * 0.36f, r * 0.14f, r * 0.7f)
            }
        }
        3 -> {
            drawCircle(body.darken(0.15f), r * 0.25f, Offset(cx + i * w * 0.62f, top + h * 0.14f))
            drawCircle(pink, r * 0.13f, Offset(cx + i * w * 0.62f, top + h * 0.14f))
        }
        4 -> {
            val bx = cx + i * w * 0.38f; val by = top + h * 0.1f
            drawPath(Path().apply {
                moveTo(bx - r * 0.1f, by)
                quadraticTo(bx + i * r * 0.05f, by - r * 0.35f, bx + i * r * 0.22f, by - r * 0.42f)
                quadraticTo(bx + i * r * 0.05f, by - r * 0.15f, bx + r * 0.1f, by); close()
            }, Color(0xFFFFD9A0))
        }
    }
}

private fun DrawScope.drawPattern(p: Int, cx: Float, cy: Float, w: Float, h: Float, r: Float, body: Color, spin: Float) {
    val d = body.darken(0.3f).copy(alpha = 0.3f)
    when (p) {
        1 -> listOf(Triple(-0.55f, -0.45f, 0.16f), Triple(0.5f, -0.55f, 0.12f), Triple(0.7f, 0.15f, 0.17f), Triple(-0.75f, 0.25f, 0.11f), Triple(0.15f, -0.8f, 0.09f))
            .forEach { (x, y, s) -> drawCircle(d, s * r, Offset(cx + x * w, cy + y * h)) }
        2 -> drawPath(heartPath(cx, cy + h * 0.5f, r * 0.32f), PINK.copy(alpha = 0.75f))
        3 -> for (k in -1..1) drawArc(d, 27f, 126f, false, Offset(cx - w * 1.2f, cy - h * 0.95f + k * h * 0.28f - h * 0.5f), Size(w * 2.4f, h), style = Stroke(r * 0.09f))
        4 -> {
            drawRect(Brush.radialGradient(listOf(Color(0x8CFF78DC), Color(0x736E46FF), Color(0x99140A3C)), Offset(cx - w * 0.3f, cy - h * 0.3f), w * 1.3f), Offset(cx - w, cy - h), Size(w * 2, h * 2))
            for (i in 0 until 14) {
                val a = i * 2.4f + spin * 0.01f; val dd = (i % 5 + 1) / 6f
                drawCircle(Color.White.copy(alpha = 0.9f), r * 0.018f * (1 + i % 2), Offset(cx + cos(a) * w * dd * 0.9f, cy + sin(a) * h * dd * 0.9f))
            }
        }
    }
}

private fun DrawScope.drawFace(look: Look, mood: Mood, cx: Float, cy: Float, w: Float, h: Float, r: Float, blink: Float, tx: Float, ty: Float, b: Float) {
    val ex = w * 0.36f
    val ey = cy - h * 0.18f
    val er = r * (if (look.eyes == 1) 0.2f else 0.16f)
    val lk = Offset(tx.coerceIn(-1f, 1f), ty.coerceIn(-1f, 1f))
    val stroke = Stroke(r * 0.06f, cap = StrokeCap.Round)

    for (i in listOf(-1, 1)) {
        val c = Offset(cx + i * ex, ey)
        when (mood) {
            Mood.SLEEPY -> drawArc(INK, 10f, 160f, false, Offset(c.x - er, c.y - er * 0.6f), Size(er * 2, er * 1.2f), style = stroke)
            Mood.EXCITED -> drawArc(INK, 200f, 140f, false, Offset(c.x - er, c.y - er * 0.4f), Size(er * 2, er * 1.6f), style = stroke)
            Mood.LOVE -> drawPath(heartPath(c.x, c.y + er * 0.25f, er * 1.15f), Color(0xFFFF4F7B))
            Mood.DIZZY -> {
                drawCircle(INK, er * 0.95f, c, style = Stroke(r * 0.035f))
                drawCircle(INK, er * 0.5f, c, style = Stroke(r * 0.035f))
                drawCircle(INK, er * 0.12f, c)
            }
            else -> scale(1f, 1f - blink * 0.92f, pivot = c) {
                val pupil = c + lk * (er * 0.4f)
                when (look.eyes) {
                    1 -> {
                        drawOval(INK, Offset(c.x - er * 0.85f, c.y - er), Size(er * 1.7f, er * 2f))
                        drawCircle(Color.White, er * 0.35f, pupil + Offset(-er * 0.2f, -er * 0.35f))
                        drawCircle(Color.White, er * 0.15f, pupil + Offset(er * 0.3f, er * 0.3f))
                    }
                    2 -> drawOval(INK, Offset(pupil.x - er * 0.4f, pupil.y - er * 0.5f), Size(er * 0.8f, er))
                    4 -> {
                        drawCircle(Color.White, er, c)
                        drawPath(starPath(pupil.x, pupil.y, er * 0.7f, er * 0.3f), Color(0xFFFFB020))
                        drawCircle(INK, er * 0.15f, pupil)
                    }
                    else -> {
                        drawCircle(Color.White, er, c)
                        drawCircle(INK, er * 0.55f, pupil)
                        drawCircle(Color.White, er * 0.18f, pupil + Offset(-er * 0.18f, -er * 0.2f))
                    }
                }
            }
        }
        if (look.eyes == 3) drawCircle(INK, er * 1.4f, c, style = Stroke(r * 0.04f))
        when (mood) {
            Mood.SAD -> drawLine(INK, Offset(c.x - i * er, c.y - er * 1.5f), Offset(c.x + i * er * 0.6f, c.y - er * 1.95f), r * 0.045f, StrokeCap.Round)
            Mood.CURIOUS -> if (i == 1) drawLine(INK, Offset(c.x - er, c.y - er * 1.9f), Offset(c.x + er, c.y - er * 2.2f), r * 0.045f, StrokeCap.Round)
            Mood.HUNGRY -> drawLine(INK, Offset(c.x - er, c.y - er * 1.7f), Offset(c.x + er, c.y - er * 1.7f), r * 0.04f, StrokeCap.Round)
            else -> {}
        }
    }
    if (look.eyes == 3) drawLine(INK, Offset(cx - ex + er * 1.4f, ey), Offset(cx + ex - er * 1.4f, ey), r * 0.04f)
    if (mood == Mood.HAPPY || mood == Mood.EXCITED || mood == Mood.LOVE) {
        for (i in listOf(-1, 1)) oval(PINK.copy(alpha = 0.45f), cx + i * w * 0.6f - r * 0.12f, ey + r * 0.2f, r * 0.24f, r * 0.13f)
    }
    val my = cy + h * 0.25f
    val mw = r * 0.2f
    when (mood) {
        Mood.HAPPY, Mood.LOVE -> drawArc(INK, 20f, 140f, false, Offset(cx - mw, my - mw * 0.9f), Size(mw * 2, mw * 1.4f), style = stroke)
        Mood.EXCITED -> {
            drawArc(INK, 0f, 180f, true, Offset(cx - mw, my - mw * 0.6f), Size(mw * 2, mw * 1.8f))
            oval(PINK, cx - mw * 0.5f, my + mw * 0.35f, mw, mw * 0.5f)
        }
        Mood.SAD -> drawArc(INK, 200f, 140f, false, Offset(cx - mw * 0.8f, my), Size(mw * 1.6f, mw * 1.2f), style = stroke)
        Mood.SLEEPY -> oval(INK, cx - mw * 0.25f, my - mw * 0.1f, mw * 0.5f, mw * (0.4f + 0.3f * b))
        Mood.CURIOUS -> oval(INK, cx + mw * 0.2f, my - mw * 0.1f, mw * 0.45f, mw * 0.5f)
        Mood.HUNGRY -> {
            oval(INK, cx - mw * 0.6f, my - mw * 0.3f, mw * 1.2f, mw * 1.1f)
            oval(PINK, cx - mw * 0.35f, my + mw * 0.3f, mw * 0.7f, mw * 0.45f)
        }
        Mood.DIZZY -> {
            val p = Path().apply {
                moveTo(cx - mw, my)
                for (k in 1..4) quadraticTo(cx - mw + (k - 0.5f) * mw / 2, my + (if (k % 2 == 0) -1 else 1) * mw * 0.3f, cx - mw + k * mw / 2, my)
            }
            drawPath(p, INK, style = Stroke(r * 0.045f, cap = StrokeCap.Round))
        }
        Mood.NEUTRAL -> drawLine(INK, Offset(cx - mw * 0.5f, my), Offset(cx + mw * 0.5f, my), r * 0.05f, StrokeCap.Round)
    }
}

private fun DrawScope.drawAccessory(acc: Int, cx: Float, cy: Float, top: Float, w: Float, h: Float, r: Float, b: Float) {
    when (acc) {
        1 -> {
            val c = Offset(cx + w * 0.45f, top + r * 0.22f)
            tri(RED, c.x, c.y, c.x - r * 0.3f, c.y - r * 0.18f, c.x - r * 0.3f, c.y + r * 0.18f)
            tri(RED, c.x, c.y, c.x + r * 0.3f, c.y - r * 0.18f, c.x + r * 0.3f, c.y + r * 0.18f)
            drawCircle(RED.darken(0.2f), r * 0.08f, c)
        }
        2 -> rotate(-8f, Offset(cx, top)) {
            val hat = Color(0xFF2E2A3A)
            drawRoundRect(hat, Offset(cx - r * 0.55f, top - r * 0.02f), Size(r * 1.1f, r * 0.14f), CornerRadius(r * 0.07f))
            drawRect(hat, Offset(cx - r * 0.35f, top - r * 0.6f), Size(r * 0.7f, r * 0.6f))
            drawRect(RED, Offset(cx - r * 0.35f, top - r * 0.18f), Size(r * 0.7f, r * 0.1f))
        }
        3 -> {
            drawArc(Color(0xFF3A3F55), 180f, 180f, false, Offset(cx - w * 0.95f, top - r * 0.15f), Size(w * 1.9f, r * 1.4f), style = Stroke(r * 0.09f))
            for (i in listOf(-1, 1)) drawRoundRect(Color(0xFFFF9F1C), Offset(cx + i * w * 0.95f - r * 0.13f, top + r * 0.45f), Size(r * 0.26f, r * 0.4f), CornerRadius(r * 0.1f))
        }
        4 -> {
            drawLine(Color(0xFF3A3F55), Offset(cx, top + r * 0.05f), Offset(cx + r * 0.1f, top - r * 0.45f), r * 0.05f, StrokeCap.Round)
            drawCircle(Color(0xFFFFE38A).copy(alpha = 0.35f), r * (0.16f + 0.06f * b), Offset(cx + r * 0.1f, top - r * 0.5f))
            drawCircle(Color(0xFFFFD23F), r * 0.1f, Offset(cx + r * 0.1f, top - r * 0.5f))
        }
        5 -> {
            val y = top + r * 0.05f
            tri(Color(0xFFFFC83D), cx - r * 0.4f, y, cx - r * 0.45f, y - r * 0.4f, cx - r * 0.2f, y - r * 0.18f, cx, y - r * 0.48f,
                cx + r * 0.2f, y - r * 0.18f, cx + r * 0.45f, y - r * 0.4f, cx + r * 0.4f, y)
            drawCircle(RED, r * 0.06f, Offset(cx, y - r * 0.15f))
        }
        6 -> {
            val fx = cx - w * 0.5f; val fy = top + r * 0.2f
            for (k in 0 until 5) {
                val a = Math.toRadians(k * 72.0)
                drawCircle(Color(0xFFFF8FAB), r * 0.09f, Offset(fx + cos(a).toFloat() * r * 0.11f, fy + sin(a).toFloat() * r * 0.11f))
            }
            drawCircle(Color(0xFFFFD23F), r * 0.07f, Offset(fx, fy))
        }
        7 -> {
            val y = cy + h * 0.5f
            oval(RED, cx - w * 0.85f, y - r * 0.12f, w * 1.7f, r * 0.24f)
            drawRoundRect(Color(0xFFC73348), Offset(cx + w * 0.3f, y), Size(r * 0.2f, r * 0.45f), CornerRadius(r * 0.05f))
            for (k in 0 until 3) drawLine(Color.White.copy(alpha = 0.5f), Offset(cx - w * 0.6f + k * w * 0.4f, y - r * 0.08f), Offset(cx - w * 0.6f + k * w * 0.4f, y + r * 0.08f), r * 0.04f)
        }
        8 -> {
            val ey = cy - h * 0.18f; val ex = w * 0.36f; val lens = Color(0xEB191923)
            for (i in listOf(-1, 1)) {
                drawRoundRect(lens, Offset(cx + i * ex - r * 0.25f, ey - r * 0.16f), Size(r * 0.5f, r * 0.32f), CornerRadius(r * 0.12f))
                drawLine(Color.White.copy(alpha = 0.5f), Offset(cx + i * ex - r * 0.15f, ey - r * 0.08f), Offset(cx + i * ex - r * 0.02f, ey - r * 0.08f), r * 0.03f, StrokeCap.Round)
            }
            drawLine(lens, Offset(cx - ex + r * 0.25f, ey - r * 0.05f), Offset(cx + ex - r * 0.25f, ey - r * 0.05f), r * 0.05f)
        }
        9 -> {
            val p = Offset(cx + r * 0.15f, top + r * 0.05f)
            rotate(12f, p) {
                tri(Color(0xFF6C63FF), p.x - r * 0.28f, p.y, p.x + r * 0.28f, p.y, p.x, p.y - r * 0.75f)
                for (k in 1..2) drawLine(Color(0xFFFFD23F), Offset(p.x - r * 0.28f * (1 - k * 0.3f), p.y - r * 0.75f * k * 0.3f), Offset(p.x + r * 0.28f * (1 - k * 0.3f), p.y - r * 0.75f * k * 0.3f), r * 0.06f, StrokeCap.Round)
                drawCircle(Color(0xFFFF8FAB), r * 0.1f, Offset(p.x, p.y - r * 0.78f))
            }
        }
    }
}
