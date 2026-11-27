package com.nubo.pet.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nubo.pet.PetViewModel
import com.nubo.pet.xpForLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import com.nubo.pet.Mood
import androidx.compose.foundation.Canvas
import kotlinx.coroutines.launch
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import kotlin.random.Random

@Composable
fun HomeScreen(vm: PetViewModel) {
    var input by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    var bubble by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(vm.messages.size) {
        if (vm.messages.isNotEmpty()) list.animateScrollToItem(0)
        val last = vm.messages.lastOrNull()
        if (last?.fromPet == true) { bubble = last.text; delay(4500); bubble = null }
    }
    var voiceLoop by remember { mutableStateOf(false) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        voiceLoop = heard != null
        heard?.let { vm.send(it) }
    }
    fun launchMic() = runCatching {
        vm.internalNavigation()
        mic.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con ${vm.look.name} 🦎"))
    }
    // conversación continua: tras responder, vuelve a escuchar (si hablaste por voz)
    LaunchedEffect(vm.thinking) {
        if (!vm.thinking && voiceLoop && vm.continuousVoice) {
            delay((1500L + (vm.messages.lastOrNull()?.text?.length ?: 0) * 45L).coerceAtMost(9000L))
            if (voiceLoop) launchMic()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            StatsBar(vm)
            Box(
                Modifier.fillMaxWidth().weight(0.46f).padding(horizontal = 10.dp).clip(RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                SceneBackground(vm.look.scene, vm.level, Modifier.fillMaxSize(), vm.rainingNow, vm.photoStamp, vm.gardenFlowers) { vm.sensors.tiltX.floatValue }
                WanderingNubo(vm, Modifier.fillMaxSize())
                SpeechBubble(bubble, Modifier.align(Alignment.TopCenter).padding(10.dp))
                if (vm.thinking) Surface(Modifier.align(Alignment.BottomCenter).padding(8.dp), shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.35f)) {
                    Text("pensando…", Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                if (vm.torchOn) Text("🔦", Modifier.align(Alignment.TopEnd).padding(12.dp))
                // 🐌 desde el nivel 8, un caracolito amigo vive en su escenario
                if (vm.level >= 8) {
                    val snail = rememberInfiniteTransition(label = "snail").animateFloat(0f, 1f, infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Reverse), label = "sx")
                    Text("🐌", Modifier.align(Alignment.BottomStart).graphicsLayer { translationX = snail.value * 220.dp.toPx(); scaleX = if (snail.value > 0.5f) 1f else -1f }.padding(start = 12.dp, bottom = 20.dp), fontSize = 22.sp)
                }
            }
            // 📌 mensajes fijados (mantén pulsado un mensaje para fijarlo o quitarlo)
            val pins = vm.pinned()
            if (pins.isNotEmpty()) Surface(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer) {
                Text("📌 " + pins.last().take(90) + if (pins.size > 1) "  (+${pins.size - 1})" else "", Modifier.padding(8.dp), maxLines = 2,
                    style = MaterialTheme.typography.bodySmall)
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(0.54f), state = list, reverseLayout = true,
                contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(count = vm.messages.size) { i ->
                    val m = vm.messages[vm.messages.size - 1 - i]
                    Box(Modifier.animateItem().pointerInput(m.text) { detectTapGestures(onLongPress = { vm.togglePin(m.text) }) }) {
                        Bubble(m.text, m.fromPet, vm.look.color, vm.chatFont)
                    }
                }
            }
            // 💬 ideas para hablar: unas se envían, otras se escriben en la caja para que las completes
            val topics = remember(vm.messages.size, vm.memVersion) { vm.topics() }
            LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                item { Text("💬 Ideas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                items(topics) { tp ->
                    SuggestionChip(onClick = { if (tp.send) vm.quick(tp.text) else { input = tp.text; vm.typing = true } }, label = { Text(tp.label, maxLines = 1) })
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(
                    "🍎 Comida" to "toma comida", "🎮 Jugar" to "jugamos", "📚 Dato" to "dato curioso", "😂 Chiste" to "cuéntame un chiste",
                    "📖 Cuento" to "cuéntame un cuento", "🎵 Canta" to "canta", "🧩 Adivinanza" to "una adivinanza", "📝 Quiz" to "quiz",
                    "🧠 ¿Qué sabes?" to "qué has aprendido", "🫶 ¿Y de mí?" to "qué sabes de mí", "📔 Diario" to "mi diario", "❓ Ayuda" to "ayuda",
                )) { (label, cmd) -> AssistChip(onClick = { vm.quick(cmd) }, label = { Text(label) }) }
            }
            // modo zurdo: la fila se dibuja al revés (micro a la izquierda)
            val dir = if (vm.leftHanded) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides dir) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.setVoice(!vm.voiceOn) }, modifier = Modifier.semantics { contentDescription = if (vm.voiceOn) "Silenciar la voz" else "Activar la voz" }) { Text(if (vm.voiceOn) "🔊" else "🔈") }
                Box(Modifier.weight(1f)) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                OutlinedTextField(
                        value = input,
                        onValueChange = { input = it; vm.typing = it.isNotEmpty() }, // reacciona mientras escribes
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Háblale a ${vm.look.name}…") },
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { vm.send(input); input = "" }),
                    )
                } }
                Spacer(Modifier.size(6.dp))
                val pulse = rememberInfiniteTransition(label = "mic").animateFloat(1f, 1.12f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "p")
                if (input.isBlank()) FilledIconButton(modifier = Modifier.graphicsLayer { scaleX = pulse.value; scaleY = pulse.value }, onClick = {
                    launchMic()
                }) { Text("🎤") }
                else FilledIconButton(onClick = { vm.send(input); input = "" }, enabled = !vm.thinking,
                    modifier = Modifier.semantics { contentDescription = "Enviar" }) { Text("➤") }
            }
            }
        }
        FxLayer(vm.fx, Modifier.fillMaxSize())
    }
}

/**
 * Nubo paseando libremente por su escenario: elige sitios al azar, camina hacia ellos (girándose),
 * se para a mirar y vuelve a empezar. La posición se lee solo al dibujar: no recompone la pantalla.
 */
@Composable
private fun WanderingNubo(vm: PetViewModel, modifier: Modifier) {
    val x = remember { Animatable(0f) }
    var walking by remember { mutableStateOf(false) }
    var facingRight by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    var heightPx by remember { mutableFloatStateOf(0f) }
    // entrada: sube desde abajo, se asoma… y salta al escenario
    val enter = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        enter.animateTo(0.42f, tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        delay(650)
        enter.animateTo(-0.12f, tween(260))
        enter.animateTo(0f, spring(0.35f, 260f))
    }
    // juguetes para jugar solo: 1 = pelota, 2 = mariposa
    var toy by remember { mutableIntStateOf(0) }
    var bx by remember { mutableFloatStateOf(0f) }   // posición horizontal (mismas unidades que x)
    var ballY by remember { mutableFloatStateOf(0f) }   // altura sobre el suelo, en radios de Nubo
    var flap by remember { mutableFloatStateOf(0f) }
    var playMood by remember { mutableStateOf<Mood?>(null) }

    suspend fun playBall() {
        toy = 1; playMood = Mood.EXCITED
        val side = if (x.value > 0f) -1f else 1f
        bx = side * 0.7f; ballY = 4f
        var vx = 0f; var vy = 0f
        repeat(Random.nextInt(3, 6)) { kick ->
            // simula hasta que la pelota se para, mientras Nubo la persigue
            var last = 0L
            while (true) {
                val dt = withFrameNanos { t -> val d = if (last == 0L) 0.016f else ((t - last) / 1e9f).coerceAtMost(0.05f); last = t; d }
                vy -= 14f * dt; ballY += vy * dt; bx += vx * dt
                if (ballY < 0f) { ballY = 0f; vy = if (vy < -1.5f) -vy * 0.55f else 0f; vx *= 0.82f }
                if (bx > 0.9f || bx < -0.9f) { bx = bx.coerceIn(-0.9f, 0.9f); vx = -vx * 0.7f }
                if (ballY == 0f) vx *= (1f - 1.2f * dt)
                val target = bx - (if (bx > x.value) 0.14f else -0.14f)
                facingRight = bx > x.value
                walking = abs(target - x.value) > 0.02f
                x.snapTo(x.value + (target - x.value) * (3.2f * dt).coerceAtMost(1f))
                if (ballY == 0f && abs(vx) < 0.06f && vy == 0f && abs(target - x.value) < 0.04f) break
            }
            walking = false
            if (kick < 4) { // ¡patada!
                delay(250)
                vx = (if (bx > x.value) 1f else -1f) * (0.7f + Random.nextFloat() * 0.6f)
                vy = 4.5f + Random.nextFloat() * 2.5f
            }
        }
        delay(600); toy = 0; playMood = null
    }

    suspend fun chaseButterfly() {
        toy = 2; playMood = Mood.CURIOUS
        var t = 0f; var last = 0L
        val dur = 9f + Random.nextFloat() * 5f
        while (t < dur) {
            val dt = withFrameNanos { n -> val d = if (last == 0L) 0.016f else ((n - last) / 1e9f).coerceAtMost(0.05f); last = n; d }
            t += dt
            flap = abs(sin(t * 22f))
            bx = sin(t * 0.55f + 1f) * 0.75f
            ballY = 2.1f + sin(t * 2.3f) * 0.45f + (if (t > dur - 1.5f) (t - (dur - 1.5f)) * 3f else 0f)
            val target = bx
            facingRight = target > x.value
            walking = abs(target - x.value) > 0.03f
            x.snapTo(x.value + (target - x.value) * (1.6f * dt).coerceAtMost(1f))
            if (t > 3f && t < 3.1f) playMood = Mood.EXCITED
        }
        walking = false; toy = 0; playMood = null
    }

    LaunchedEffect(vm.wander, vm.reduceMotion) {
        delay(1800)
        if (!vm.wander || vm.reduceMotion) { walking = false; x.animateTo(0f, tween(600)); return@LaunchedEffect }
        while (true) {
            delay(Random.nextLong(2500, 6500))
            if (vm.thinking || vm.sleeping || vm.nightSleep || vm.typing) continue
            // de vez en cuando juega solo
            val r = Random.nextFloat()
            if (r < 0.14f) { playBall(); continue }
            if (r < 0.24f) { chaseButterfly(); continue }
            val target = Random.nextFloat() * 1.5f - 0.75f
            if (abs(target - x.value) < 0.15f) continue
            facingRight = target > x.value
            walking = true
            // si el portal lo teletransporta a mitad de camino, se cancela este paseo: no debe parar el bucle entero
            try { x.animateTo(target, tween((abs(target - x.value) * 2800).toInt().coerceAtLeast(400), easing = LinearEasing)) }
            catch (e: kotlinx.coroutines.CancellationException) { if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw e }
            walking = false
        }
    }
    // lanzaportales: de vez en cuando se mete en un portal y sale por otro
    val portal = remember { Animatable(0f) }
    val sink = remember { Animatable(1f) }
    var gadget by remember { mutableStateOf(false) }
    var spin by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(vm.look.portalGun) {
        if (!vm.look.portalGun) return@LaunchedEffect
        while (true) {
            delay(Random.nextLong(35_000, 80_000))
            if (vm.thinking || vm.sleeping || vm.nightSleep || vm.typing || toy != 0 || walking || vm.reduceMotion) continue
            gadget = true; delay(700)
            launch { while (gadget || portal.value > 0f) { spin += 9f; delay(16) } }
            portal.animateTo(1f, tween(350)); sink.animateTo(0f, tween(380)); portal.animateTo(0f, tween(250))
            gadget = false
            x.snapTo(if (x.value > 0f) Random.nextFloat() * -0.7f else Random.nextFloat() * 0.7f)
            portal.animateTo(1f, tween(300)); sink.animateTo(1f, spring(0.35f, 300f)); portal.animateTo(0f, tween(300))
        }
    }
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val stg = when { vm.level >= 6 -> 1f; vm.level >= 3 -> 0.9f; else -> 0.8f }
            val rr = size.minDimension * 0.30f * stg
            val gy = center.y + rr * 1.02f
            val px = center.x + bx * size.width * 0.3f
            if (toy == 1) drawToyBall(px, gy, rr, ballY, bx)
            if (toy == 2) drawButterfly(px, gy - ballY * rr, rr, flap)
            if (portal.value > 0f) {
                val stage = when { vm.level >= 6 -> 1f; vm.level >= 3 -> 0.9f; else -> 0.8f }
                val r = size.minDimension * 0.30f * stage
                drawPortal(center.x + x.value * size.width * 0.3f, center.y + r * 1.02f, r, portal.value, spin)
            }
        }
        Creature(
            look = vm.look, mood = playMood ?: vm.mood, level = vm.level, walking = walking, gadget = gadget,
            // la cola se dibuja a la derecha: sin voltear, Nubo mira a la izquierda
            modifier = Modifier.fillMaxSize().onSizeChanged { widthPx = it.width.toFloat(); heightPx = it.height.toFloat() }.graphicsLayer {
                translationX = x.value * widthPx * 0.3f
                translationY = enter.value * heightPx * 0.75f
                val hs = vm.homeScale / 100f
                scaleX = (if (facingRight) -1f else 1f) * sink.value * hs; scaleY = sink.value * hs
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.8f)
            },
            tiltX = { vm.sensors.tiltX.floatValue * (if (facingRight) -1f else 1f) }, tiltY = { vm.sensors.tiltY.floatValue },
            onTap = vm::pet, onDoubleTap = vm::jump, onLongPress = vm::hug, onStroke = vm::stroke,
        )
    }
}

/** Bocadillo tipo cómic (fuera de cualquier Column/Row para usar la versión genérica de AnimatedVisibility). */
@Composable
private fun SpeechBubble(text: String?, modifier: Modifier) {
    AnimatedVisibility(visible = text != null, modifier = modifier, enter = fadeIn() + scaleIn(initialScale = 0.7f), exit = fadeOut()) {
        Surface(shape = RoundedCornerShape(18.dp), color = Color.White.copy(alpha = 0.94f), modifier = Modifier.widthIn(max = 280.dp).shadow(4.dp, RoundedCornerShape(18.dp))) {
            Text(text ?: "", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Color(0xFF2B2440),
                maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StatsBar(vm: PetViewModel) {
    val lvl = vm.level
    val from = xpForLevel(lvl); val to = xpForLevel(lvl + 1)
    val shift = rememberInfiniteTransition(label = "hdr").animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Reverse), label = "g")
    val base = Color(vm.look.color)
    Column(
        Modifier.fillMaxWidth().drawBehind {
            drawRect(Brush.linearGradient(
                listOf(base.copy(alpha = 0.28f), Color(0xFFB9A6FF).copy(alpha = 0.18f), base.copy(alpha = 0.10f)),
                start = Offset(size.width * shift.value, 0f), end = Offset(size.width * (1 - shift.value), size.height),
            ))
        }.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(vm.look.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(8.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Text("Nv $lvl", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelLarge)
            }
            if (vm.streak > 1) { Spacer(Modifier.size(6.dp)); Text("🔥${vm.streak}", style = MaterialTheme.typography.labelLarge) }
            Spacer(Modifier.weight(1f))
            Text("🏆${vm.achievements.size}  ${vm.xp - from}/${to - from} XP", style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.size(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Meter("⚡", vm.energy / 100f, Color(0xFFFFB020), Modifier.weight(1f))
            Meter("💖", vm.happiness / 100f, Color(0xFFFF5C93), Modifier.weight(1f))
            Meter("⭐", (vm.xp - from).toFloat() / (to - from), Color(0xFF8E6BFF), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Meter(icon: String, v: Float, c: Color, modifier: Modifier) {
    val anim by animateFloatAsState(v.coerceIn(0f, 1f), spring(0.6f, 80f), label = "m")
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(icon); Spacer(Modifier.size(4.dp))
        LinearProgressIndicator(progress = { anim }, color = c, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun Bubble(text: String, fromPet: Boolean, color: Long, font: Int = 1) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromPet) Arrangement.Start else Arrangement.End) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, if (fromPet) 18.dp else 4.dp, if (fromPet) 4.dp else 18.dp),
            color = if (fromPet) Color(color).copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary,
            contentColor = if (fromPet) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.widthIn(max = 300.dp),
        ) {
            val size = when (font) { 0 -> 13.sp; 2 -> 19.sp; else -> 16.sp }
            Text(text, Modifier.padding(horizontal = 14.dp, vertical = 9.dp), fontSize = size, lineHeight = size * 1.3f)
        }
    }
}
