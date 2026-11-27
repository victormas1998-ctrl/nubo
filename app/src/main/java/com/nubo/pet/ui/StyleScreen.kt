package com.nubo.pet.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nubo.pet.Achievements
import com.nubo.pet.PetViewModel
import com.nubo.pet.Unlocks

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleScreen(vm: PetViewModel) {
    val look = vm.look
    val lvl = vm.level
    var name by remember(look.name) { mutableStateOf(look.name) }
    var confirmWipe by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importModel(it) } }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.exportBackup(it) } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.importBackup(it) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(28.dp))) {
            Creature(look, vm.mood, lvl, Modifier.fillMaxSize(), showScene = true, walking = false,
                tiltX = { vm.sensors.tiltX.floatValue }, tiltY = { vm.sensors.tiltY.floatValue },
                onTap = vm::pet, onDoubleTap = vm::jump, onLongPress = vm::hug, onStroke = vm::stroke)
        }

        OutlinedTextField(
            value = name, onValueChange = { name = it.take(16) }, label = { Text("Nombre") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = { TextButton(onClick = { if (name.isNotBlank()) vm.updateLook(look.copy(name = name.trim())) }) { Text("OK") } },
        )

        Section("Color")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Unlocks.colors.forEach { c ->
                Box(Modifier.size(40.dp).background(Color(c), CircleShape)
                    .border(if (c == look.color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    .clickable { vm.updateLook(look.copy(color = c)) })
            }
        }
        Chooser("Especie y orejas", Unlocks.ears, look.ears, lvl) { vm.updateLook(look.copy(ears = it)) }
        Chooser("Ojos", Unlocks.eyes, look.eyes, lvl) { vm.updateLook(look.copy(eyes = it)) }
        Chooser("Estampado", Unlocks.patterns, look.pattern, lvl) { vm.updateLook(look.copy(pattern = it)) }
        Chooser("Accesorios", Unlocks.accessories, look.accessory, lvl) { vm.updateLook(look.copy(accessory = it)) }
        Chooser("Segundo accesorio (combínalos)", Unlocks.accessories, look.accessory2, lvl) { vm.updateLook(look.copy(accessory2 = it)) }
        Chooser("Disfraz", Unlocks.outfits, look.outfit, lvl) { vm.updateLook(look.copy(outfit = it)) }
        // 👗 conjuntos favoritos
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("👗 Conjuntos guardados", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { vm.saveOutfit() }) { Text("Guardar el actual") }
        }
        val saved = vm.savedOutfits()
        if (saved.isEmpty()) Text("Guarda combinaciones de color, accesorio, disfraz y escenario para cambiar de look con un toque.", style = MaterialTheme.typography.bodySmall)
        else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            saved.forEach { e ->
                FilterChip(selected = false, onClick = { vm.applyOutfit(e) }, label = { Text(e.substringBefore('|')) },
                    trailingIcon = { Text("✕", Modifier.clickable { vm.deleteOutfit(e) }) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("🫧 Lanzaportales", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("De vez en cuando se mete en un portal y aparece en otro sitio (también en tu pantalla)", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = look.portalGun, onCheckedChange = { vm.updateLook(look.copy(portalGun = it)) })
        }
        val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.setBackgroundPhoto(it) } }
        Chooser("Escenario", Unlocks.scenes, look.scene, lvl) {
            if (it == Unlocks.scenes.lastIndex) { vm.internalNavigation(); photoPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            else vm.updateLook(look.copy(scene = it))
        }
        Text("Sube de nivel enseñándole cosas, jugando, cuidándolo y explorando. En el nivel 3 crece y en el 6 evoluciona ✨",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)

        // ---- comportamiento
        Section("⚙️ Comportamiento")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("¿Cuánto habla por su cuenta?", fontWeight = FontWeight.Bold)
                Segmented(listOf("🤫 Poco", "🙂 Normal", "🗣️ Mucho"), vm.chatty) { vm.changeChatty(it) }
                Text("Tema de la app", fontWeight = FontWeight.Bold)
                Segmented(listOf("📱 Auto", "☀️ Claro", "🌙 Oscuro", "◐ Contraste"), vm.theme) { vm.changeTheme(it) }
                ToggleRow("🫲 Modo zurdo", "El micrófono y el botón de enviar pasan al lado izquierdo", vm.leftHanded) { vm.changeLeftHanded(it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Pasear libremente", fontWeight = FontWeight.Bold)
                        Text("Camina solo por su escenario", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = vm.wander, onCheckedChange = { vm.changeWander(it) })
                }
                Text("Tamaño de ${look.name} en casa: ${vm.homeScale} %", fontWeight = FontWeight.Bold)
                androidx.compose.material3.Slider(value = vm.homeScale.toFloat(), onValueChange = { vm.changeHomeScale(it.toInt()) }, valueRange = 70f..130f, steps = 5)
                Text("Tamaño de letra del chat", fontWeight = FontWeight.Bold)
                Segmented(listOf("A pequeña", "A normal", "A grande"), vm.chatFont) { vm.changeChatFont(it) }
                ToggleRow("🐢 Animaciones reducidas", "Menos movimiento, por si te marea: no corretea ni da volteretas", vm.reduceMotion) { vm.changeReduceMotion(it) }
                ToggleRow("🌈 Modo sin presión", "Nunca se pone triste ni hambriento aunque no le hagas caso", vm.noPressure) { vm.changeNoPressure(it) }
            }
        }

        AutonomyCard(vm)
        SleepCard(vm)
        VideoCard(vm)
        ExplorerCard(vm)

        // ---- jugar en la pantalla
        SettingCard("🚪 Salir a la pantalla al minimizar", vm.autoOverlay, { vm.changeAutoOverlay(it) },
            "Cuando sales de la app (botón de inicio), ${look.name} sale a pasear por encima de lo que estés usando. Al volver, regresa a casa solo.")
        SettingCard("🐾 Paseo por tu pantalla (siempre)", vm.overlayOn, { vm.setOverlay(it) },
            "${look.name} sale de la app y pasea por encima de lo que estés usando. Arrástralo, suéltalo para que caiga, tócalo… " +
                "y caza las galletas que aparecen para darle de comer. Mantenlo pulsado para que vuelva a casa.")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("🔎 ${look.name} fuera de la app", fontWeight = FontWeight.Bold)
                Text("Tamaño: ${vm.petScale} %", style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Slider(value = vm.petScale.toFloat(), onValueChange = { vm.changePetScale(it.toInt()) }, valueRange = 70f..130f, steps = 5)
                Text("Opacidad: ${vm.petAlpha} %", style = MaterialTheme.typography.labelLarge)
                androidx.compose.material3.Slider(value = vm.petAlpha.toFloat(), onValueChange = { vm.changePetAlpha(it.toInt()) }, valueRange = 40f..100f, steps = 5)
                Text("Se aplica la próxima vez que salga a tu pantalla.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
        VoiceCard(vm)

        // ---- ayuda de Claude
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("🤝 Ayuda de Claude (con internet)", fontWeight = FontWeight.Bold)
                Text(if (vm.claudeOn) "Conectado ✅ Cuando ${look.name} no sepa algo y haya internet, me lo preguntará y lo guardará para responder después sin conexión. " +
                    "También puedes decirle «pregúntale a Claude …»."
                else "Opcional y de pago por uso. Crea TU propia clave en console.anthropic.com → API Keys (necesita añadir saldo; cada pregunta cuesta una fracción de céntimo) y pégala aquí. La clave solo se guarda en tu móvil. Si no quieres pagar nada, usa el «Cerebro IA» de abajo: es gratis y funciona sin internet.",
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(key, { key = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("sk-ant-…") },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { vm.setClaudeKey(key); key = "" }) { Text(if (vm.claudeOn) "Cambiar" else "Conectar") }
                }
                if (vm.claudeOn) TextButton(onClick = { vm.setClaudeKey("") }) { Text("Desconectar", color = MaterialTheme.colorScheme.error) }
            }
        }

        // ---- cerebro local
        BrainCard(vm) { vm.internalNavigation(); picker.launch(arrayOf("*/*")) }

        // ---- logros
        Section("🏆 Logros  ${vm.achievements.size}/${Achievements.all.size}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Achievements.all.forEach { (id, title, desc) ->
                val got = id in vm.achievements
                Surface(shape = RoundedCornerShape(14.dp), color = if (got) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.width(158.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Text((if (got) "🏆 " else "🔒 ") + title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("📊 Memoria", fontWeight = FontWeight.Bold)
                Spacer(Modifier.size(4.dp))
                Text("Nivel $lvl · ${vm.xp} XP · racha ${vm.streak} días\n${vm.factsCount} cosas aprendidas · ${vm.knowledgeCount} temas de serie · " +
                    "${vm.objectsCount} objetos · ${vm.places.size} sitios · ${vm.trail.size} puntos de mapa", style = MaterialTheme.typography.bodySmall)
                Text("Todo se guarda solo en tu móvil.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.internalNavigation(); exporter.launch("nubo-copia.json") }) { Text("💾 Exportar copia") }
                    OutlinedButton(onClick = { vm.internalNavigation(); importer.launch(arrayOf("application/json", "*/*")) }) { Text("📦 Importar") }
                }
                val shareCtx = androidx.compose.ui.platform.LocalContext.current
                OutlinedButton(onClick = {
                    vm.internalNavigation()
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_SUBJECT, "Mi chat con ${vm.look.name}")
                        .putExtra(android.content.Intent.EXTRA_TEXT, vm.chatAsText())
                    runCatching { shareCtx.startActivity(android.content.Intent.createChooser(send, "Compartir el chat")) }
                }) { Text("💬 Compartir el chat como texto") }
                OutlinedButton(onClick = {
                    vm.internalNavigation()
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(android.content.Intent.EXTRA_SUBJECT, "Informe de Nubo").putExtra(android.content.Intent.EXTRA_TEXT, vm.diagnostics())
                    runCatching { shareCtx.startActivity(android.content.Intent.createChooser(send, "Enviar informe")) }
                }) { Text("📨 Enviar informe de fallos") }
                vm.importPreview?.let { pv ->
                    androidx.compose.material3.AlertDialog(onDismissRequest = { vm.cancelImport() }, title = { Text("¿Recuperar esta copia?") },
                        text = { Text("Contiene: $pv\nSustituirá todo lo que sé ahora.") },
                        confirmButton = { TextButton(onClick = { vm.confirmImport() }) { Text("Recuperar") } },
                        dismissButton = { TextButton(onClick = { vm.cancelImport() }) { Text("Cancelar") } })
                }
                TextButton(onClick = { confirmWipe = true }) { Text("Borrar memoria y empezar de cero", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (confirmWipe) AlertDialog(
        onDismissRequest = { confirmWipe = false },
        title = { Text("¿Seguro?") },
        text = { Text("${look.name} olvidará todo lo aprendido, sus sitios, logros y nivel. No se puede deshacer.") },
        confirmButton = { TextButton(onClick = { vm.wipeMemory(); confirmWipe = false }) { Text("Borrar", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Cancelar") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chooser(title: String, options: List<Pair<String, Int>>, selected: Int, level: Int, onPick: (Int) -> Unit) {
    Section(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, (n, need) ->
            val ok = level >= need
            FilterChip(selected = selected == i, enabled = ok, onClick = { onPick(i) }, label = { Text(if (ok) n else "🔒 $n · Nv $need") })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceCard(vm: PetViewModel) {
    var showList by remember { mutableStateOf(false) }
    var voices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔊 Voz", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Switch(checked = vm.voiceOn, onCheckedChange = { vm.setVoice(it) })
            }
            Text("Estilo de voz", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                com.nubo.pet.VoicePresets.all.forEachIndexed { i, p ->
                    FilterChip(selected = vm.voicePreset == i, onClick = { vm.changeVoice(preset = i); vm.testVoice() }, label = { Text(p.first) })
                }
            }
            Text("Velocidad: ${vm.voiceRate} %", style = MaterialTheme.typography.labelLarge)
            androidx.compose.material3.Slider(value = vm.voiceRate.toFloat(), onValueChange = { vm.changeVoiceTune(rate = it.toInt()) },
                onValueChangeFinished = { vm.testVoice() }, valueRange = 50f..200f, steps = 14)
            Text("Tono: ${vm.voicePitch} %", style = MaterialTheme.typography.labelLarge)
            androidx.compose.material3.Slider(value = vm.voicePitch.toFloat(), onValueChange = { vm.changeVoiceTune(pitch = it.toInt()) },
                onValueChangeFinished = { vm.testVoice() }, valueRange = 50f..200f, steps = 14)
            Text("Volumen de los efectos: ${vm.fxVolume} %", style = MaterialTheme.typography.labelLarge)
            androidx.compose.material3.Slider(value = vm.fxVolume.toFloat(), onValueChange = { vm.changeFxVolume(it.toInt()) },
                onValueChangeFinished = { com.nubo.pet.SoundFx.squeak() }, valueRange = 0f..100f, steps = 9)
            ToggleRow("🌊 Sonido del escenario", "Olas en la playa y el mar, lluvia si llueve, un rumor suave en los demás (con la app abierta)", vm.sceneAmbient) { vm.changeSceneAmbient(it) }
            ToggleRow("🔁 Conversación continua", "Después de responderte por voz, vuelve a escucharte solo", vm.continuousVoice) { vm.changeContinuousVoice(it) }
            ToggleRow("✂️ Solo frases cortas", "Lee en voz alta solo la primera frase de las respuestas largas", vm.voiceShort) { vm.changeVoiceShort(it) }
            Text("De noche habla en susurros y, si pones el móvil boca abajo, se calla.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            Text("Voz del móvil", style = MaterialTheme.typography.labelLarge)
            OutlinedButton(onClick = { voices = vm.voices(); showList = !showList }, modifier = Modifier.fillMaxWidth()) {
                Text(voices.firstOrNull { it.first == vm.voiceName }?.second ?: if (vm.voiceName.isBlank()) "Predeterminada ▾" else "Voz elegida ▾")
            }
            if (showList) {
                if (voices.isEmpty()) Text("Cargando voces… toca otra vez en un segundo. Si no aparece ninguna, instala voces en español abajo.",
                    style = MaterialTheme.typography.bodySmall)
                Column {
                    (listOf("" to "Predeterminada") + voices).forEach { (id, label) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { vm.changeVoice(name = id); vm.testVoice() }.padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (vm.voiceName == id) "🔘" else "⚪"); Spacer(Modifier.width(8.dp)); Text(label)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.testVoice() }) { Text("▶ Probar") }
                TextButton(onClick = {
                    vm.internalNavigation()
                    runCatching { ctx.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }) { Text("Instalar más voces") }
            }
            Text("✨ = alta calidad · 🌐 = necesita internet. Con el 🎤 del chat puedes hablarle.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun BrainCard(vm: PetViewModel, onImport: () -> Unit) {
    var pick by remember { mutableStateOf(0) }
    var wifiOnly by remember { mutableStateOf(true) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🧠 Cerebro IA sin conexión (gratis)", fontWeight = FontWeight.Bold)
            val dl = vm.brainDownload
            when {
                vm.llmBusy -> { Text("Cargando cerebro…", style = MaterialTheme.typography.bodySmall); CircularProgressIndicator(Modifier.size(28.dp)) }
                dl != null -> {
                    Text("Descargando… ${(dl * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress = { dl }, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                    Text("Puedes salir de la app: sigue descargando y se instala solo al terminar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                    TextButton(onClick = vm::cancelBrainDownload) { Text("Cancelar", color = MaterialTheme.colorScheme.error) }
                }
                vm.llmReady -> {
                    Text("✅ Activado: ${vm.brainName}. ${vm.look.name} puede responder casi cualquier pregunta sin internet ⚡", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = vm::removeModel) { Text("Quitar cerebro") }
                }
                else -> {
                    Text("${vm.look.name} ya sabe ${vm.knowledgeCount} temas de serie. Con un cerebro IA podrá responder a CUALQUIER cosa sin internet. Se descarga una vez y ya está.",
                        style = MaterialTheme.typography.bodySmall)
                    com.nubo.pet.BrainModels.all.forEachIndexed { i, m ->
                        Surface(shape = RoundedCornerShape(14.dp), color = if (pick == i) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { pick = i }) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (pick == i) "🔘" else "⚪"); Spacer(Modifier.width(10.dp))
                                Column { Text(m.title, fontWeight = FontWeight.Bold); Text(m.desc, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Descargar solo con WiFi", Modifier.weight(1f)); Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                    }
                    Button(onClick = { vm.downloadBrain(com.nubo.pet.BrainModels.all[pick], wifiOnly) }, modifier = Modifier.fillMaxWidth()) { Text("📥 Descargar cerebro") }
                    TextButton(onClick = onImport) { Text("…o importar un archivo .task que ya tengas") }
                }
            }
        }
    }
}

@Composable
private fun AutonomyCard(vm: PetViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🤖 Vida propia (aunque la app esté cerrada)", fontWeight = FontWeight.Bold)
            Text("Android despierta a ${vm.look.name} cada media hora un momento: decide si hacer algo y se vuelve a dormir. Sin servicio en segundo plano ni gasto de batería.",
                style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🦎 Visitas por sorpresa", fontWeight = FontWeight.Bold)
                    Text("Aparece en tu pantalla, juega un rato y se va", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vm.visits, onCheckedChange = { vm.changeVisits(it) })
            }
            if (vm.visits) {
                Text("Como mucho, una visita cada…", style = MaterialTheme.typography.labelLarge)
                Segmented(listOf("45 min", "1,5 h", "3 h"), when (vm.visitMin) { 45 -> 0; 180 -> 2; else -> 1 }) { vm.changeVisitMin(listOf(45, 90, 180)[it]) }
                val hours = vm.activeHours()
                Text(if (hours.size >= 3) "🕐 Ha aprendido que sueles estar a las: ${hours.joinToString { "${it}h" }}"
                    else "🕐 Aún está aprendiendo tus horarios (mientras tanto, visita entre las 10 y las 21 h)", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = vm::visitNow) { Text("Probar una visita ahora") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("💌 Sus avisos", fontWeight = FontWeight.Bold)
                    Text("Buenos días, te echo de menos, tu cumpleaños, la racha y lo que le contaste", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vm.autoNotes, onCheckedChange = { vm.changeAutoNotes(it) })
            }
            ToggleRow("🏖️ Modo vacaciones", "Solo te avisa de cumpleaños: nada de rutinas, rachas ni visitas", vm.vacation) { vm.changeVacation(it) }
            val jp = com.nubo.pet.NuboJob.prefs(androidx.compose.ui.platform.LocalContext.current)
            jp.getString("lastAction", null)?.let { a ->
                val mins = (System.currentTimeMillis() - jp.getLong("lastActionAt", 0L)) / 60_000
                Text("🕐 Lo último que hizo por su cuenta: $a (hace ${if (mins < 60) "$mins min" else "${mins / 60} h"})", style = MaterialTheme.typography.bodySmall)
            }
            Text("Nunca te molesta mientras duermes ni con «No molestar». Al reiniciar el móvil se reactiva solo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun ExplorerCard(vm: PetViewModel) {
    var picking by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🧭 Modo explorador", fontWeight = FontWeight.Bold)
                    Text("Mientras pasea por tu pantalla, de vez en cuando abre por su cuenta una de las apps que elijas y la comenta",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vm.explorer, onCheckedChange = { vm.changeExplorer(it) })
            }
            if (vm.explorer) {
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (vm.explorerApps.isEmpty()) "Elegir apps ▾" else "${vm.explorerApps.size} apps elegidas ▾")
                }
                Text("Como mucho, una vez cada…", style = MaterialTheme.typography.labelLarge)
                Segmented(listOf("10 min", "20 min", "45 min"), when (vm.explorerMin) { 10 -> 0; 45 -> 2; else -> 1 }) { vm.changeExplorerMin(listOf(10, 20, 45)[it]) }
                if (!vm.usageAccess) {
                    Text("Para no interrumpirte, SOLO abre apps cuando estás en la pantalla de inicio. Para saberlo necesita el permiso «Acceso a uso».",
                        style = MaterialTheme.typography.bodySmall)
                    Button(onClick = vm::openUsageAccess) { Text("Dar permiso") }
                } else Text("✅ Solo curiosea cuando estás en la pantalla de inicio", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (picking) {
        val apps = remember { vm.launcherApps() }
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("¿Dónde puede curiosear?") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.height(380.dp)) {
                    items(apps.size) { i ->
                        val a = apps[i]
                        Row(Modifier.fillMaxWidth().clickable { vm.toggleExplorerApp(a.pkg) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = a.pkg in vm.explorerApps, onCheckedChange = { vm.toggleExplorerApp(a.pkg) })
                            Text(a.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Listo") } },
        )
    }
}

@Composable
private fun VideoCard(vm: PetViewModel) {
    val watched = vm.watchedList()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🍿 Ver vídeos contigo", fontWeight = FontWeight.Bold)
                    Text("Cuando pasea por tu pantalla y pones un vídeo o música, se sienta a verlo y reacciona al tema", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vm.reactVideos, onCheckedChange = { vm.changeReactVideos(it) })
            }
            if (vm.reactVideos && !vm.mediaAccess) {
                Text("Para saber QUÉ estás viendo (el título), Android pide «Acceso a notificaciones». Nubo no lee tus notificaciones: solo el título de lo que se reproduce. Sin este permiso solo nota que algo suena.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = vm::openMediaAccessSettings) { Text("Dar permiso") }
            } else if (vm.reactVideos) Text("✅ Permiso activado", style = MaterialTheme.typography.bodySmall)
            if (watched.isNotEmpty()) {
                Text("Últimos que habéis visto juntos:", style = MaterialTheme.typography.labelLarge)
                watched.take(5).forEach { (t, app, _) -> Text("• $t · $app", style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                TextButton(onClick = vm::forgetWatched) { Text("Borrar historial", color = MaterialTheme.colorScheme.error) }
            }
            Text("Todo se queda en tu móvil. Con «No molestar» o mientras duermes no comenta nada.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun SleepCard(vm: PetViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🌙 Horario de sueño", fontWeight = FontWeight.Bold)
                    Text(if (vm.nightSleep) "Ahora está durmiendo 😴" else "Duerme cuando tú duermes", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = vm.sleepOn, onCheckedChange = { vm.changeSleepOn(it) })
            }
            if (vm.sleepOn) {
                TimeStepper("🛏️ Se acuesta", vm.bedMin) { vm.changeSchedule(bed = it) }
                TimeStepper("☀️ Se levanta", vm.wakeMin) { vm.changeSchedule(wake = it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("⏰ Despertar con mi alarma", fontWeight = FontWeight.Bold)
                        Text(vm.nextAlarmText()?.let { "Tu próxima alarma: $it" } ?: "No veo ninguna alarma en las próximas horas",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = vm.useAlarms, onCheckedChange = { vm.changeUseAlarms(it) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (vm.nightSleep) Button(onClick = vm::wakeNow) { Text("☀️ Despertar") }
                    else OutlinedButton(onClick = vm::goToSleepNow) { Text("😴 Dormir ya") }
                }
            }
            Text("🤫 Mientras duermes (o con «No molestar» activado) guarda silencio: no habla en voz alta, no vibra, no comenta nada por su cuenta " +
                "y no sale a la pantalla. También aprende tu horario si se lo dices: «me acuesto a las 11», «me levanto a las 7».",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun TimeStepper(label: String, minutes: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        OutlinedButton(onClick = { onChange((minutes - 15 + 1440) % 1440) }) { Text("−") }
        Text("%02d:%02d".format(minutes / 60, minutes % 60), Modifier.padding(horizontal = 12.dp), fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { onChange((minutes + 15) % 1440) }) { Text("+") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Segmented(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, l ->
            SegmentedButton(selected = selected == i, onClick = { onPick(i) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) { Text(l, maxLines = 1) }
        }
    }
}

@Composable
private fun SettingCard(title: String, on: Boolean, onChange: (Boolean) -> Unit, desc: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = onChange)
            }
            Text(desc, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Section(t: String) = Text(t, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)


@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(desc, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
