package com.nubo.pet.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nubo.pet.Look
import kotlin.math.hypot
import kotlin.random.Random

/** Minijuegos a pantalla completa. [onDone] recibe (nombre, puntos) o puntos = -1 si se sale sin terminar. */
@Composable
fun MiniGameDialog(kind: Int, look: Look, onDone: (String, Int) -> Unit) {
    val name = when (kind) { 1 -> "burbujas"; 2 -> "parejas"; else -> "puzle" }
    Dialog(onDismissRequest = { onDone(name, -1) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(12.dp), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when (kind) { 1 -> "🫧 Atrapa burbujas"; 2 -> "🃏 Parejas"; else -> "🧩 Puzle deslizante" }, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onDone(name, -1) }) { Text("Salir") }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (kind) {
                        1 -> BubbleGame(look) { onDone(name, it) }
                        2 -> PairsGame { onDone(name, it) }
                        else -> SlidePuzzle { onDone(name, it) }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------ atrapa burbujas (30 s)
private class Bub(var x: Float, var y: Float, val r: Float, val speed: Float, val gold: Boolean)

@Composable
private fun BubbleGame(look: Look, onEnd: (Int) -> Unit) {
    val bubbles = remember { mutableStateListOf<Bub>() }
    var score by remember { mutableIntStateOf(0) }
    var left by remember { mutableIntStateOf(30) }
    var frame by remember { mutableIntStateOf(0) }
    var w by remember { mutableStateOf(1f) }; var h by remember { mutableStateOf(1f) }
    LaunchedEffect(Unit) {
        var last = 0L; var spawn = 0f; var elapsed = 0f
        while (elapsed < 30f) {
            val dt = withFrameNanos { t -> val d = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t; d }
            elapsed += dt; spawn += dt; left = (30 - elapsed).toInt().coerceAtLeast(0)
            if (spawn > 0.45f) { spawn = 0f; val r = Random.nextFloat() * 30f + 28f
                bubbles += Bub(Random.nextFloat() * (w - 2 * r) + r, h + r, r, Random.nextFloat() * 120f + 110f + elapsed * 6f, Random.nextInt(12) == 0) }
            bubbles.forEach { it.y -= it.speed * dt }
            bubbles.removeAll { it.y < -it.r }
            frame++
        }
        onEnd(score)
    }
    Column(Modifier.fillMaxSize()) {
        Text("⏱️ $left s   ·   🫧 $score   (las doradas valen 5)", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF6FD3F5), Color(0xFF1F7FBF))))
            .pointerInput(Unit) {
                detectTapGestures { p ->
                    val hit = bubbles.lastOrNull { hypot(it.x - p.x, it.y - p.y) < it.r * 1.15f }
                    if (hit != null) { bubbles.remove(hit); score += if (hit.gold) 5 else 1 }
                }
            }) {
            w = size.width; h = size.height
            @Suppress("UNUSED_EXPRESSION") frame
            bubbles.forEach { b ->
                val c = if (b.gold) Color(0xFFFFD54F) else Color.White
                drawCircle(c.copy(alpha = 0.18f), b.r, Offset(b.x, b.y))
                drawCircle(c.copy(alpha = 0.85f), b.r, Offset(b.x, b.y), style = Stroke(3f))
                drawCircle(Color.White.copy(alpha = 0.8f), b.r * 0.18f, Offset(b.x - b.r * 0.35f, b.y - b.r * 0.35f))
            }
            // Nubo mirando desde abajo
            drawCircle(Color(look.color), size.width * 0.09f, Offset(size.width / 2, size.height + size.width * 0.03f))
        }
    }
}

// ------------------------------------------------------------ parejas
@Composable
private fun PairsGame(onEnd: (Int) -> Unit) {
    val emojis = remember { listOf("🦎", "🫧", "🐟", "🪱", "🐸", "🦀").let { (it + it).shuffled() } }
    val open = remember { mutableStateListOf<Int>() }
    val done = remember { mutableStateListOf<Int>() }
    var moves by remember { mutableIntStateOf(0) }
    LaunchedEffect(open.size) {
        if (open.size == 2) {
            moves++
            if (emojis[open[0]] == emojis[open[1]]) done.addAll(open)
            else kotlinx.coroutines.delay(700)
            open.clear()
            if (done.size == emojis.size) { kotlinx.coroutines.delay(400); onEnd((30 - (moves - 6) * 2).coerceIn(3, 30)) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Movimientos: $moves · encuentra las 6 parejas", style = MaterialTheme.typography.titleMedium)
        for (r in 0 until 4) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in 0 until 3) {
                val i = r * 3 + c; val shown = i in open || i in done
                Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (i in done) Color(0xFFB9F6CA) else if (shown) Color(0xFFFFF3C4) else MaterialTheme.colorScheme.primaryContainer)
                    .clickable(enabled = !shown && open.size < 2) { open += i },
                    contentAlignment = Alignment.Center) { Text(if (shown) emojis[i] else "❔", fontSize = 34.sp) }
            }
        }
    }
}

// ------------------------------------------------------------ puzle deslizante 3×3
@Composable
private fun SlidePuzzle(onEnd: (Int) -> Unit) {
    val tiles = remember {
        val t = mutableStateListOf(1, 2, 3, 4, 5, 6, 7, 8, 0)
        var e = 8
        repeat(120) {   // se baraja con movimientos válidos, así siempre tiene solución
            val opts = listOf(e - 3, e + 3, if (e % 3 > 0) e - 1 else -1, if (e % 3 < 2) e + 1 else -1).filter { it in 0..8 }
            val n = opts.random(); t[e] = t[n]; t[n] = 0; e = n
        }
        t
    }
    var moves by remember { mutableIntStateOf(0) }
    var solved by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Movimientos: $moves · ordena del 1 al 8", style = MaterialTheme.typography.titleMedium)
        for (r in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in 0 until 3) {
                val i = r * 3 + c; val v = tiles[i]
                Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                    .background(if (v == 0) Color.Transparent else MaterialTheme.colorScheme.primary)
                    .clickable(enabled = v != 0 && !solved) {
                        val e = tiles.indexOf(0)
                        val adj = (e / 3 == i / 3 && kotlin.math.abs(e - i) == 1) || kotlin.math.abs(e - i) == 3
                        if (adj) {
                            tiles[e] = v; tiles[i] = 0; moves++
                            if (tiles.toList() == listOf(1, 2, 3, 4, 5, 6, 7, 8, 0)) solved = true
                        }
                    }, contentAlignment = Alignment.Center) {
                    if (v != 0) Text("$v", fontSize = 34.sp, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (solved) {
            Text("🎉 ¡Resuelto en $moves movimientos!", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { onEnd((60 - moves / 2).coerceIn(5, 30)) }) { Text("Recoger premio 🫧") }
        }
    }
}
