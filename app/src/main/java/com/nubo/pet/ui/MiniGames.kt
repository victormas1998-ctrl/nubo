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
fun MiniGameDialog(kind: Int, look: Look, tiltX: () -> Float = { 0f }, tiltY: () -> Float = { 0f }, onDone: (String, Int) -> Unit) {
    val name = when (kind) { 1 -> "burbujas"; 2 -> "parejas"; 3 -> "puzle"; 4 -> "corredor"; 5 -> "pesca"; 6 -> "ritmo"; 7 -> "laberinto"; 8 -> "nivel"; else -> "ruido" }
    Dialog(onDismissRequest = { onDone(name, -1) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize().padding(12.dp), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxSize().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(when (kind) { 1 -> "🫧 Atrapa burbujas"; 2 -> "🃏 Parejas"; 3 -> "🧩 Puzle deslizante"; 4 -> "🏃 Corredor de algas"; 5 -> "🎣 Pesca de colores"
                        6 -> "🥁 Ritmo"; 7 -> "🌀 Laberinto"; 8 -> "📏 Nivel de burbuja"; else -> "🔊 Medidor de ruido" }, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onDone(name, -1) }) { Text("Salir") }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (kind) {
                        1 -> BubbleGame(look) { onDone(name, it) }
                        2 -> PairsGame { onDone(name, it) }
                        3 -> SlidePuzzle { onDone(name, it) }
                        4 -> RunnerGame(look) { onDone(name, it) }
                        5 -> FishingGame { onDone(name, it) }
                        6 -> RhythmGame { onDone(name, it) }
                        7 -> MazeGame(look, tiltX, tiltY) { onDone(name, it) }
                        8 -> BubbleLevel(tiltX, tiltY)
                        else -> NoiseMeter()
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


// ------------------------------------------------------------ corredor: toca para saltar las algas
@Composable
private fun RunnerGame(look: Look, onEnd: (Int) -> Unit) {
    var y by remember { mutableStateOf(0f) }; var vy by remember { mutableStateOf(0f) }
    val obstacles = remember { mutableStateListOf<Float>() }
    var score by remember { mutableIntStateOf(0) }; var over by remember { mutableStateOf(false) }
    var frame by remember { mutableIntStateOf(0) }; var w by remember { mutableStateOf(1f) }
    LaunchedEffect(Unit) {
        var last = 0L; var spawn = 1.2f; var speed = 260f
        while (!over) {
            val dt = withFrameNanos { t -> val d = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t; d }
            vy -= 1800f * dt; y = (y + vy * dt).coerceAtLeast(0f); if (y == 0f) vy = 0f
            spawn -= dt; if (spawn <= 0f) { obstacles += w + 40f; spawn = 0.9f + Random.nextFloat() * 1.1f }
            speed += dt * 8f
            for (i in obstacles.indices) obstacles[i] = obstacles[i] - speed * dt
            if (obstacles.removeAll { it < -40f }) score++
            if (obstacles.any { kotlin.math.abs(it - w * 0.2f) < 30f } && y < 50f) over = true
            frame++
        }
        kotlinx.coroutines.delay(600); onEnd(score)
    }
    Column(Modifier.fillMaxSize()) {
        Text(if (over) "💥 ¡Chocaste! $score algas" else "🌿 $score · toca para saltar", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(Color(0xFF8EC9FF), Color(0xFFCDE9FF))))
            .pointerInput(Unit) { detectTapGestures { if (y == 0f && !over) vy = 720f } }) {
            w = size.width; @Suppress("UNUSED_EXPRESSION") frame
            val ground = size.height * 0.8f
            drawRect(Color(0xFF76BF5B), Offset(0f, ground), androidx.compose.ui.geometry.Size(size.width, size.height - ground))
            obstacles.forEach { x -> drawRect(Color(0xFF2E7D32), Offset(x - 12f, ground - 48f), androidx.compose.ui.geometry.Size(24f, 48f)) }
            drawCircle(Color(look.color), 30f, Offset(size.width * 0.2f, ground - 30f - y))
            drawCircle(Color.Black, 4f, Offset(size.width * 0.2f + 10f, ground - 38f - y))
        }
    }
}

// ------------------------------------------------------------ pesca: toca los peces dorados (los grises restan)
private class Fish(var x: Float, val y: Float, val v: Float, val gold: Boolean)
@Composable
private fun FishingGame(onEnd: (Int) -> Unit) {
    val fish = remember { mutableStateListOf<Fish>() }
    var score by remember { mutableIntStateOf(0) }; var left by remember { mutableIntStateOf(30) }
    var frame by remember { mutableIntStateOf(0) }; var w by remember { mutableStateOf(1f) }; var h by remember { mutableStateOf(1f) }
    LaunchedEffect(Unit) {
        var last = 0L; var el = 0f; var sp = 0f
        while (el < 30f) {
            val dt = withFrameNanos { t -> val d = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t; d }
            el += dt; sp += dt; left = (30 - el).toInt().coerceAtLeast(0)
            if (sp > 0.6f) { sp = 0f; val dir = if (Random.nextBoolean()) 1f else -1f
                fish += Fish(if (dir > 0) -40f else w + 40f, Random.nextFloat() * h * 0.8f + h * 0.1f, dir * (120f + Random.nextFloat() * 160f), Random.nextInt(3) != 0) }
            fish.forEach { it.x += it.v * dt }; fish.removeAll { it.x < -60f || it.x > w + 60f }; frame++
        }
        onEnd(score.coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize()) {
        Text("⏱️ $left s · 🎣 $score (dorados +2, grises −1)", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Brush.verticalGradient(listOf(Color(0xFF2B9ED6), Color(0xFF0A3D6B))))
            .pointerInput(Unit) { detectTapGestures { p -> fish.lastOrNull { hypot(it.x - p.x, it.y - p.y) < 40f }?.let { fish.remove(it); score += if (it.gold) 2 else -1 } } }) {
            w = size.width; h = size.height; @Suppress("UNUSED_EXPRESSION") frame
            fish.forEach { f ->
                val c = if (f.gold) Color(0xFFFFC107) else Color(0xFF90A4AE); val d = if (f.v > 0) 1f else -1f
                drawOval(c, Offset(f.x - 26f, f.y - 13f), androidx.compose.ui.geometry.Size(52f, 26f))
                drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(f.x - d * 22f, f.y); lineTo(f.x - d * 40f, f.y - 14f); lineTo(f.x - d * 40f, f.y + 14f); close() }, c)
                drawCircle(Color.Black, 3f, Offset(f.x + d * 14f, f.y - 3f))
            }
        }
    }
}

// ------------------------------------------------------------ ritmo: toca cuando el aro llega al círculo
@Composable
private fun RhythmGame(onEnd: (Int) -> Unit) {
    var phase by remember { mutableStateOf(0f) }; var beat by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }; var msg by remember { mutableStateOf("") }; var tapped by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (beat < 16) {
            val dt = withFrameNanos { t -> val d = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t; d }
            phase += dt / 0.75f
            if (phase >= 1f) { phase -= 1f; beat++; if (!tapped && beat > 1) msg = "¡Tarde!"; tapped = false; com.nubo.pet.SoundFx.bubble() }
        }
        onEnd(score)
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🥁 ${16 - beat} golpes · $score puntos  $msg", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures {
                if (tapped) return@detectTapGestures
                tapped = true
                val err = kotlin.math.min(phase, 1f - phase)
                if (err < 0.08f) { score += 3; msg = "¡Perfecto! ✨" } else if (err < 0.18f) { score += 1; msg = "¡Bien!" } else msg = "Fallo 😅"
            }
        }) {
            val c = center; val r = size.minDimension * 0.18f
            drawCircle(Color(0xFFFF8FAB), r, c)
            drawCircle(Color.White, r * (1f + (1f - phase) * 2.2f), c, style = Stroke(6f))
        }
    }
}

// ------------------------------------------------------------ laberinto con el acelerómetro
@Composable
private fun MazeGame(look: Look, tiltX: () -> Float, tiltY: () -> Float, onEnd: (Int) -> Unit) {
    val maze = remember { listOf("#########", "#S..#...#", "#.#.#.#.#", "#.#...#.#", "#.#####.#", "#...#...#", "###.#.###", "#.....#G#", "#########") }
    var px by remember { mutableStateOf(1.5f) }; var py by remember { mutableStateOf(1.5f) }
    var secs by remember { mutableStateOf(0f) }; var won by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (!won) {
            val dt = withFrameNanos { t -> val d = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t; d }
            secs += dt
            val nx = px + tiltX() * 3.2f * dt; val ny = py - tiltY() * 3.2f * dt
            fun free(x: Float, y: Float) = listOf(-0.3f, 0.3f).all { ox -> listOf(-0.3f, 0.3f).all { oy -> maze.getOrNull((y + oy).toInt())?.getOrNull((x + ox).toInt())?.let { it != '#' } == true } }
            if (free(nx, py)) px = nx; if (free(px, ny)) py = ny
            if (maze[py.toInt()][px.toInt()] == 'G') won = true
        }
        kotlinx.coroutines.delay(500); onEnd((60 - secs.toInt()).coerceIn(5, 30))
    }
    Column(Modifier.fillMaxSize()) {
        Text(if (won) "🎉 ¡Salida encontrada en ${secs.toInt()} s!" else "Inclina el móvil para llevar a Nubo a la ⭐ · ${secs.toInt()} s", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val cell = size.width / 9f
            maze.forEachIndexed { r, row -> row.forEachIndexed { c, ch ->
                if (ch == '#') drawRect(Color(0xFF3E7F5C), Offset(c * cell, r * cell), androidx.compose.ui.geometry.Size(cell, cell))
                if (ch == 'G') drawCircle(Color(0xFFFFD54F), cell * 0.35f, Offset((c + 0.5f) * cell, (r + 0.5f) * cell))
            } }
            drawCircle(Color(look.color), cell * 0.3f, Offset(px * cell, py * cell))
        }
    }
}

// ------------------------------------------------------------ herramientas: nivel de burbuja y medidor de ruido
@Composable
private fun BubbleLevel(tiltX: () -> Float, tiltY: () -> Float) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { withFrameNanos { }; tick++ } }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        @Suppress("UNUSED_EXPRESSION") tick
        val ax = tiltX(); val ay = tiltY()
        val ok = kotlin.math.abs(ax) < 0.05f && kotlin.math.abs(ay - 1f).let { kotlin.math.abs(ay) < 0.05f || it < 0.05f }
        Text(if (kotlin.math.abs(ax) < 0.04f) "✅ ¡Perfectamente nivelado!" else "Inclinación: ${(ax * 45).toInt()}°", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().aspectRatio(2.5f)) {
            drawRoundRect(Color(0xFFCCFF90), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            drawLine(Color.Black.copy(alpha = 0.4f), Offset(size.width / 2 - size.height * 0.45f, 0f), Offset(size.width / 2 - size.height * 0.45f, size.height), 3f)
            drawLine(Color.Black.copy(alpha = 0.4f), Offset(size.width / 2 + size.height * 0.45f, 0f), Offset(size.width / 2 + size.height * 0.45f, size.height), 3f)
            val bx = size.width / 2 - ax * size.width * 0.45f
            drawCircle(Color.White.copy(alpha = 0.85f), size.height * 0.35f, Offset(bx.coerceIn(size.height * 0.4f, size.width - size.height * 0.4f), size.height / 2))
        }
        Text(if (ok) "" else "Apoya el móvil de lado sobre la superficie.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun NoiseMeter() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var granted by remember { mutableStateOf(ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted = it }
    var db by remember { mutableStateOf(0f) }
    if (granted) LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val size = android.media.AudioRecord.getMinBufferSize(22050, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            @Suppress("MissingPermission")
            val rec = runCatching { android.media.AudioRecord(android.media.MediaRecorder.AudioSource.MIC, 22050, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, size) }.getOrNull()
                ?: return@withContext
            val buf = ShortArray(size)
            try {
                rec.startRecording()
                while (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive != false) {
                    val n = rec.read(buf, 0, buf.size); if (n <= 0) continue
                    var sum = 0.0; for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
                    val rms = kotlin.math.sqrt(sum / n)
                    db = (20 * kotlin.math.log10(rms.coerceAtLeast(1.0)) + 10).toFloat().coerceIn(0f, 110f)   // aproximado: no es un sonómetro calibrado
                }
            } finally { runCatching { rec.stop(); rec.release() } }
        }
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!granted) {
            Text("Necesito el micrófono para medir el ruido. No grabo ni guardo nada.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { ask.launch(android.Manifest.permission.RECORD_AUDIO) }) { Text("Dar permiso 🎤") }
        } else {
            Text("${db.toInt()} dB (aprox.)", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
            Text(when { db < 40 -> "🤫 Silencio de biblioteca"; db < 60 -> "🙂 Ambiente tranquilo"; db < 80 -> "🗣️ Bastante ruido"; else -> "📢 ¡Mucho ruido! Cuida tus oídos" })
            Canvas(Modifier.fillMaxWidth().aspectRatio(6f)) {
                drawRoundRect(Color(0xFFE0E0E0), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f))
                drawRoundRect(if (db > 80) Color(0xFFE53935) else if (db > 60) Color(0xFFFFB300) else Color(0xFF43A047),
                    size = androidx.compose.ui.geometry.Size(size.width * db / 110f, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20f))
            }
        }
    }
}
