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
import com.nubo.pet.PetViewModel
import com.nubo.pet.xpForLevel
import kotlinx.coroutines.delay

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
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { vm.send(it) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            StatsBar(vm)
            Box(
                Modifier.fillMaxWidth().weight(0.46f).padding(horizontal = 10.dp).clip(RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Creature(
                    look = vm.look, mood = vm.mood, level = vm.level, showScene = true,
                    modifier = Modifier.fillMaxSize(),
                    tiltX = { vm.sensors.tiltX.floatValue }, tiltY = { vm.sensors.tiltY.floatValue },
                    onTap = vm::pet, onDoubleTap = vm::jump, onLongPress = vm::hug, onStroke = vm::stroke,
                )
                // bocadillo tipo cómic con lo último que ha dicho
                SpeechBubble(bubble, Modifier.align(Alignment.TopCenter).padding(10.dp))
                if (vm.thinking) Surface(Modifier.align(Alignment.BottomCenter).padding(8.dp), shape = RoundedCornerShape(12.dp), color = Color.Black.copy(alpha = 0.35f)) {
                    Text("pensando…", Modifier.padding(horizontal = 10.dp, vertical = 3.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                if (vm.torchOn) Text("🔦", Modifier.align(Alignment.TopEnd).padding(12.dp))
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(0.54f), state = list, reverseLayout = true,
                contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(count = vm.messages.size) { i ->
                    val m = vm.messages[vm.messages.size - 1 - i]
                    Bubble(m.text, m.fromPet, vm.look.color)
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(
                    "🍎 Comida" to "toma comida", "🎮 Jugar" to "jugamos", "📚 Dato" to "dato curioso", "😂 Chiste" to "cuéntame un chiste",
                    "📖 Cuento" to "cuéntame un cuento", "🎵 Canta" to "canta", "🧩 Adivinanza" to "una adivinanza", "📝 Quiz" to "quiz",
                    "🧠 ¿Qué sabes?" to "qué has aprendido", "🫶 ¿Y de mí?" to "qué sabes de mí", "📔 Diario" to "mi diario", "❓ Ayuda" to "ayuda",
                )) { (label, cmd) -> AssistChip(onClick = { vm.quick(cmd) }, label = { Text(label) }) }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.setVoice(!vm.voiceOn) }) { Text(if (vm.voiceOn) "🔊" else "🔈") }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; vm.typing = it.isNotEmpty() }, // reacciona mientras escribes
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Háblale a ${vm.look.name}…") },
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.send(input); input = "" }),
                )
                Spacer(Modifier.size(6.dp))
                if (input.isBlank()) FilledIconButton(onClick = {
                    runCatching {
                        mic.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
                            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla con ${vm.look.name} 🦎"))
                    }
                }) { Text("🎤") }
                else FilledIconButton(onClick = { vm.send(input); input = "" }, enabled = !vm.thinking) { Text("➤") }
            }
        }
        FxLayer(vm.fx, Modifier.fillMaxSize())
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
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
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(icon); Spacer(Modifier.size(4.dp))
        LinearProgressIndicator(progress = { v.coerceIn(0f, 1f) }, color = c, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
    }
}

@Composable
private fun Bubble(text: String, fromPet: Boolean, color: Long) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromPet) Arrangement.Start else Arrangement.End) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, if (fromPet) 18.dp else 4.dp, if (fromPet) 4.dp else 18.dp),
            color = if (fromPet) Color(color).copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary,
            contentColor = if (fromPet) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.widthIn(max = 300.dp),
        ) { Text(text, Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) }
    }
}
