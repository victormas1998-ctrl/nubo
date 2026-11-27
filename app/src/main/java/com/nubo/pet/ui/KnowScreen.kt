package com.nubo.pet.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nubo.pet.PetViewModel
import com.nubo.pet.norm

private val CATS = listOf(
    "todo" to "✨ Todo", "espacio" to "🪐 Espacio", "ciencia" to "🔬 Ciencia", "cuerpo" to "🫀 Cuerpo", "animales" to "🐙 Animales",
    "geografia" to "🌍 Geografía", "historia" to "🏛️ Historia", "personas" to "👩‍🔬 Personas", "tecnologia" to "💻 Tecnología",
    "mates" to "🔢 Mates", "comida" to "🍫 Comida", "bienestar" to "🧘 Bienestar", "cultura" to "🎭 Cultura",
)

/** Pestaña «Saber»: enciclopedia (con buscador y categorías) y lo que Nubo ha aprendido de ti. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowScreen(vm: PetViewModel, goChat: () -> Unit) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val sections = listOf("📚 Enciclopedia", "🧠 Aprendido", "🔑 Objetos")
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            sections.forEachIndexed { i, l ->
                SegmentedButton(selected = section == i, onClick = { section = i }, shape = SegmentedButtonDefaults.itemShape(i, sections.size)) { Text(l, maxLines = 1) }
            }
        }
        when (section) {
            0 -> Encyclopedia(vm, goChat)
            1 -> Learned(vm)
            else -> ObjectsList(vm)
        }
    }
}

@Composable
private fun Encyclopedia(vm: PetViewModel, goChat: () -> Unit) {
    var cat by rememberSaveable { mutableStateOf("todo") }
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableIntStateOf(-1) }
    val q = norm(query)
    val list = vm.encyclopedia.withIndex().filter { (_, e) ->
        (cat == "todo" || e.cat == cat) && (q.isBlank() || e.keys.any { it.contains(q) } || norm(e.answer).contains(q))
    }
    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Buscar: pulpo, Marte, ADN…") },
        leadingIcon = { Text("🔎") }, shape = RoundedCornerShape(20.dp))
    LazyRow(contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(CATS) { (id, label) -> FilterChip(selected = cat == id, onClick = { cat = id }, label = { Text(label) }) }
    }
    Text("${list.size} temas · ${vm.look.name} los conoce todos sin internet", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.index }) { (i, e) ->
            val title = e.keys.first().replaceFirstChar { it.uppercase() }
            Card(Modifier.fillMaxWidth().clickable { open = if (open == i) -1 else i }) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text((CATS.firstOrNull { it.first == e.cat }?.second?.take(2) ?: "📚") + "  " + title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (open == i) "▲" else "▼")
                    }
                    if (open == i) {
                        Text(e.answer, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { vm.quick("háblame de $title"); goChat() }) { Text("Que me lo cuente ${vm.look.name} 🦎") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Learned(vm: PetViewModel) {
    val facts = vm.facts()
    val likes = vm.likes()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Lo que ${vm.look.name} ha aprendido contigo (${facts.size}). Toca 🗑️ para que lo olvide.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        if (facts.isEmpty() && likes.isEmpty()) item {
            Text("Aún nada. Prueba en el chat: «aprende que mi gato se llama Kiwi» o «me gusta el chocolate» 🐾", Modifier.padding(vertical = 20.dp))
        }
        if (likes.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text("💖 Cosas que te gustan", fontWeight = FontWeight.Bold)
                    likes.forEach { l ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("• $l", Modifier.weight(1f)); IconButton(onClick = { vm.forgetLike(l) }) { Text("🗑️") }
                        }
                    }
                }
            }
        }
        items(facts, key = { "f" + it.first }) { (k, f) ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(when (f.kind) { 1 -> "❓ ${f.topic}"; 2 -> "🤝 ${f.topic}"; else -> "📝 ${f.topic.replaceFirstChar { it.uppercase() }}" },
                            fontWeight = FontWeight.Bold, maxLines = 2)
                        Text(if (f.kind == 0) f.say() else f.pred, style = MaterialTheme.typography.bodySmall, maxLines = 4)
                    }
                    IconButton(onClick = { vm.forgetFact(k) }) { Text("🗑️") }
                }
            }
        }
    }
}

@Composable
private fun ObjectsList(vm: PetViewModel) {
    val objs = vm.objects()
    var photoFor by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        val k = photoFor; if (uri != null && k != null) vm.setObjectPhoto(k, uri); photoFor = null
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Objetos que ${vm.look.name} vigila por ti. Dile «dejé las llaves en el cajón» y aparecerán aquí.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        items(objs, key = { "o" + it.first }) { (k, where) ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val bmp = remember(k, vm.photoStamp) { vm.objectPhoto(k) }
                    if (bmp != null) androidx.compose.foundation.Image(bmp, contentDescription = "Foto de $k",
                        modifier = Modifier.size(52.dp).padding(end = 8.dp).clip(RoundedCornerShape(10.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        Text("🔑 ${k.replaceFirstChar { it.uppercase() }}", fontWeight = FontWeight.Bold)
                        Text(where, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { vm.internalNavigation(); photoFor = k
                        picker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("📷") }
                    IconButton(onClick = { vm.forgetObject(k) }) { Text("🗑️") }
                }
            }
        }
    }
}
