package com.nubo.pet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nubo.pet.Foods
import com.nubo.pet.PetViewModel

/** Pestaña «Jugar»: selector de sección (Comer / Cuidar / Jugar) con tarjetas para elegir. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(vm: PetViewModel, goChat: () -> Unit) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    var mini by rememberSaveable { mutableIntStateOf(0) }
    if (mini != 0) MiniGameDialog(mini, vm.look, { vm.sensors.tiltX.floatValue }, { vm.sensors.tiltY.floatValue }) { name, score -> mini = 0; if (score >= 0) vm.miniGameWon(name, score) }
    val sections = listOf("🍽️ Comer", "🛁 Cuidar", "🎮 Jugar", "🛒 Tienda")

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // mini Nubo que reacciona a lo que eliges
            Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(26.dp))) {
                SceneBackground(vm.look.scene, vm.level, Modifier.fillMaxSize()) { vm.sensors.tiltX.floatValue }
                Creature(vm.look, vm.mood, vm.level, Modifier.fillMaxSize(), onTap = vm::pet, onDoubleTap = vm::jump, onLongPress = vm::hug, onStroke = vm::stroke)
                // a partir del nivel 10, un bebé ajolote le acompaña
                if (vm.level >= 10) Creature(vm.look.copy(accessory = 0, outfit = 0, portalGun = false, name = "Bebé"), vm.mood, 1,
                    Modifier.size(70.dp).align(Alignment.BottomStart).padding(start = 18.dp))
                vm.lastPetMessage?.let {
                    Surface(Modifier.align(Alignment.TopCenter).padding(8.dp), shape = RoundedCornerShape(14.dp), color = Color.White.copy(alpha = 0.92f)) {
                        Text(it, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Color(0xFF2B2440), maxLines = 2,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("⚡ Energía", vm.energy / 100f, Color(0xFFFFB020), Modifier.weight(1f))
                Stat("💖 Felicidad", vm.happiness / 100f, Color(0xFFFF5C93), Modifier.weight(1f))
                Stat("🫶 Cariño", vm.affection, Color(0xFF8E7CFF), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("🧼 Limpieza", 1f - vm.dirt / 100f, Color(0xFF4FC3F7), Modifier.weight(1f))
                Stat("💪 En forma", vm.fitness / 100f, Color(0xFF66BB6A), Modifier.weight(1f))
            }
            if (vm.sick) Text("🤧 Está resfriado: dale abrazos o un jarabe de la tienda.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Text("🫧 ${vm.coins} burbujas · se ganan jugando, hablando y cuidándolo", style = MaterialTheme.typography.bodySmall)

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                sections.forEachIndexed { i, label ->
                    SegmentedButton(selected = section == i, onClick = { section = i }, shape = SegmentedButtonDefaults.itemShape(i, sections.size)) { Text(label) }
                }
            }

            when (section) {
                0 -> {
                    Text("¿Qué le das de comer?", fontWeight = FontWeight.Bold)
                    if (vm.favFoodKnown == null) Text("🤫 Tiene una comida favorita secreta (y otra que odia). ¿La descubres?", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Foods.all.forEach { f ->
                            val ok = vm.level >= f.level
                            Tile(f.emoji, if (!ok) "🔒 Nv ${f.level}" else if (vm.favFoodKnown == f) "❤️ ${f.name}" else f.name,
                                if (ok) "+${f.energy.toInt()}⚡ ${if (f.joy >= 0) "+" else ""}${f.joy.toInt()}💖" else "", ok) { vm.feedWith(f) }
                        }
                    }
                }
                1 -> {
                    Text("¿Qué hacemos?", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(
                            Triple("🛁", "Baño", "bath"), Triple("😴", "Siesta", "nap"), Triple("⚽", "Pelota", "ball"),
                            Triple("💃", "Bailar", "dance"), Triple("🎵", "Música", "music"), Triple("🧘", "Respirar", "breathe"),
                        ).forEach { (e, n, id) -> Tile(e, n, "", true) { vm.activity(id) } }
                        Tile("💇", "Peinar branquias", "", true) { vm.activity("comb") }
                        Tile("🫂", "Abrazo", "", true) { vm.hug() }
                        Tile("🤸", "Saltar", "", true) { vm.jump() }
                    }
                }
                3 -> {
                    Text("Tienda de ${vm.look.name} · tienes ${vm.coins} 🫧", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        vm.shop.forEach { item -> Tile(item.emoji, item.name, "${item.price} 🫧 · ${item.desc}", vm.coins >= item.price) { vm.buy(item) } }
                    }
                }
                else -> {
                    Text("Partidas: ${vm.gamesPlayed} · Victorias: ${vm.gamesWon} 🏆", style = MaterialTheme.typography.bodySmall)
                    Text("Minijuegos en la pantalla", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile("🫧", "Atrapa burbujas", "Récord ${vm.bestOf("burbujas")}", true) { mini = 1 }
                        Tile("🃏", "Parejas", "Récord ${vm.bestOf("parejas")}", true) { mini = 2 }
                        Tile("🧩", "Puzle deslizante", "Récord ${vm.bestOf("puzle")}", true) { mini = 3 }
                        Tile("🏃", "Corredor", "Récord ${vm.bestOf("corredor")}", true) { mini = 4 }
                        Tile("🎣", "Pesca", "Récord ${vm.bestOf("pesca")}", true) { mini = 5 }
                        Tile("🥁", "Ritmo", "Récord ${vm.bestOf("ritmo")}", true) { mini = 6 }
                        Tile("🌀", "Laberinto", "Récord ${vm.bestOf("laberinto")}", true) { mini = 7 }
                    }
                    Text("Herramientas", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Tile("📏", "Nivel de burbuja", "", true) { mini = 8 }
                        Tile("🔊", "Medidor de ruido", "", true) { mini = 9 }
                    }
                    Text("En el chat", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(
                            Triple("✊", "Piedra, papel o tijera", "piedra papel o tijera"),
                            Triple("🔢", "Adivina el número", "adivina el número"),
                            Triple("🧩", "Adivinanza", "una adivinanza"),
                            Triple("📝", "Quiz", "quiz"),
                            Triple("🪙", "Cara o cruz", "cara o cruz"),
                            Triple("🎲", "Tirar dado", "tira un dado"),
                            Triple("📖", "Cuento", "cuéntame un cuento"),
                            Triple("😂", "Chiste", "cuéntame un chiste"),
                            Triple("🪢", "Ahorcado", "ahorcado"),
                            Triple("❌", "Tres en raya", "tres en raya"),
                            Triple("🖖", "Lagarto Spock", "piedra papel tijera lagarto spock"),
                            Triple("🤔", "Verdad o mito", "verdad o mito"),
                            Triple("🐾", "Adivina el animal", "adivina el animal"),
                            Triple("🧮", "Cálculo mental", "cálculo mental"),
                            Triple("🔤", "Anagrama", "anagrama"),
                            Triple("🔗", "Encadenadas", "palabras encadenadas"),
                        ).forEach { (e, n, cmd) -> Tile(e, n, "", true) { vm.quick(cmd); goChat() } }
                    }
                    Text("Los juegos se juegan hablando en el chat: te llevo allí 🐾", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
        FxLayer(vm.fx, Modifier.fillMaxSize())
    }
}

@Composable
private fun Tile(emoji: String, name: String, sub: String, enabled: Boolean, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(0.35f, 500f), label = "tile")
    val wobble = rememberInfiniteTransition(label = "w").animateFloat(-2f, 2f, infiniteRepeatable(tween(1600 + (emoji.hashCode() and 511)), RepeatMode.Reverse), label = "r")
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.width(104.dp).graphicsLayer { scaleX = scale; scaleY = scale }.alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(18.dp)).clickable(interactionSource = src, indication = LocalIndication.current, enabled = enabled, onClick = onClick),
    ) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(emoji, fontSize = 32.sp, modifier = Modifier.graphicsLayer { rotationZ = if (enabled) wobble.value * 3 else 0f })
            Text(name, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun Stat(label: String, v: Float, c: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.size(3.dp))
        LinearProgressIndicator(progress = { v.coerceIn(0f, 1f) }, color = c, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
    }
}
