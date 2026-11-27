package com.nubo.pet.ui

import android.location.Location
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nubo.pet.Mood
import com.nubo.pet.PetViewModel
import com.nubo.pet.Place
import kotlin.math.cos

/**
 * El mapa propio de Nubo: se dibuja con los sitios por los que pasáis (sin descargar mapas, sin internet).
 * Nubo camina en el centro (tú), y una flecha de brújula te guía al destino.
 */
@Composable
fun MapScreen(vm: PetViewModel) {
    val loc = vm.tracker.current
    val target = vm.target
    var dialog by remember { mutableIntStateOf(0) } // 1 = guardar, 2 = buscar
    var text by remember { mutableStateOf("") }
    val walking = (loc?.speed ?: 0f) > 0.6f

    Column(Modifier.fillMaxSize()) {
        Card(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (target != null && loc != null) {
                    val res = FloatArray(2)
                    Location.distanceBetween(loc.latitude, loc.longitude, target.lat, target.lon, res)
                    val bearing = (res[1] + 360f) % 360f
                    CompassArrow({ bearing - vm.sensors.heading.floatValue }, Modifier.size(56.dp))
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Hacia «${target.name}»", fontWeight = FontWeight.Bold)
                        val mins = (res[0] / 1.3f / 60f).toInt()   // andando, ~4,7 km/h
                        // pista frío / caliente según te acercas o te alejas
                        val prevDist = androidx.compose.runtime.remember(target) { floatArrayOf(res[0]) }
                        val lastHint = androidx.compose.runtime.remember(target) { arrayOf("") }
                        when { res[0] < prevDist[0] - 3f -> { lastHint[0] = "🔥 ¡Caliente!"; prevDist[0] = res[0] }; res[0] > prevDist[0] + 3f -> { lastHint[0] = "🧊 ¡Frío!"; prevDist[0] = res[0] } }
                        if (lastHint[0].isNotEmpty()) Text(lastHint[0], style = MaterialTheme.typography.labelLarge)
                        Text(distText(res[0]) + " · " + (if (mins < 1) "ya casi" else "unos $mins min andando") + " · " + (if (vm.sensors.hasCompass) "sigue la flecha" else "sin brújula: usa el mapa"),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    val shareCtx = androidx.compose.ui.platform.LocalContext.current
                    TextButton(onClick = {
                        vm.internalNavigation()
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, "📍 ${target.name}: https://maps.google.com/?q=${target.lat},${target.lon}")
                        runCatching { shareCtx.startActivity(android.content.Intent.createChooser(send, "Compartir sitio")) }
                    }) { Text("📤") }
                    TextButton(onClick = { vm.target = null }) { Text("✕") }
                } else {
                    Text(
                        when {
                            !vm.tracker.hasPermission() -> "Dame permiso de ubicación para explorar contigo 🛰️"
                            loc == null -> "Buscando señal GPS… sal a un sitio abierto 🛰️"
                            target == null && loc.hasAltitude() -> "Elige un destino abajo o dime «llévame a …» 🐾 · ⛰️ altitud ${loc.altitude.toInt()} m"
                            target == null -> "Elige un destino abajo o dime «llévame a …» en el chat 🐾"
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            NuboMap(vm, loc, target, Modifier.fillMaxSize())
            Creature(
                look = vm.look, mood = if (walking) Mood.HAPPY else vm.mood, level = vm.level,
                walking = walking, modifier = Modifier.size(84.dp).align(Alignment.Center).padding(bottom = 30.dp),
            )
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(vm.places) { p ->
                FilterChip(selected = target == p, onClick = { vm.target = if (target == p) null else p }, label = { Text("📍 ${p.name}") })
            }
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { text = ""; dialog = 1 }, modifier = Modifier.weight(1f)) { Text("📍 Guardar aquí") }
            OutlinedButton(
                onClick = { if (target != null) vm.openInMaps(target) else { text = ""; dialog = 2 } },
                modifier = Modifier.weight(1f),
            ) { Text(if (target != null) "🗺️ Ir con Maps" else "🔎 Buscar en Maps") }
        }
        if (target != null) TextButton(onClick = { vm.deletePlace(target) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Borrar «${target.name}» del mapa", color = MaterialTheme.colorScheme.error)
        }
    }

    if (dialog != 0) AlertDialog(
        onDismissRequest = { dialog = 0 },
        title = { Text(if (dialog == 1) "¿Cómo llamo a este sitio?" else "¿Qué buscamos?") },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text(if (dialog == 1) "casa, trabajo, coche…" else "farmacia, café, gasolinera…") }) },
        confirmButton = {
            TextButton(onClick = {
                if (dialog == 1) vm.saveHere(text.trim()) else if (text.isNotBlank()) vm.searchMaps(text.trim())
                dialog = 0
            }) { Text("Vale") }
        },
        dismissButton = { TextButton(onClick = { dialog = 0 }) { Text("Cancelar") } },
    )
}

private fun distText(m: Float) = if (m < 1000) "${m.toInt()} m" else "%.1f km".format(m / 1000f)

@Composable
private fun CompassArrow(angle: () -> Float, modifier: Modifier) {
    val c = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        drawCircle(c.copy(alpha = 0.12f))
        rotate(angle()) {
            val p = Path().apply {
                moveTo(center.x, size.height * 0.1f)
                lineTo(size.width * 0.72f, size.height * 0.78f)
                lineTo(center.x, size.height * 0.62f)
                lineTo(size.width * 0.28f, size.height * 0.78f)
                close()
            }
            drawPath(p, c)
        }
    }
}

@Composable
private fun NuboMap(vm: PetViewModel, loc: Location?, target: Place?, modifier: Modifier) {
    var zoom by remember { mutableFloatStateOf(1.2f) } // píxeles por metro
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val gridC = MaterialTheme.colorScheme.outlineVariant
    val trailC = Color(vm.look.color)
    val label = MaterialTheme.colorScheme.onSurface
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val placesSnapshot = vm.places.toList()

    Canvas(modifier.pointerInput(Unit) {
        detectTransformGestures { _, _, z, _ -> zoom = (zoom * z).coerceIn(0.02f, 10f) }
    }) {
        @Suppress("UNUSED_VARIABLE") val v = vm.trailVersion // redibuja cuando crece el mapa
        drawRect(bg)
        val stepM = listOf(25f, 50f, 100f, 250f, 500f, 1000f, 5000f).first { it * zoom > 60f || it == 5000f }
        val stepPx = stepM * zoom
        var x = center.x % stepPx
        while (x < size.width) { drawLine(gridC, Offset(x, 0f), Offset(x, size.height), 1f); x += stepPx }
        var y = center.y % stepPx
        while (y < size.height) { drawLine(gridC, Offset(0f, y), Offset(size.width, y), 1f); y += stepPx }
        paint.color = label.copy(alpha = 0.6f).toArgbInt(); paint.textSize = 28f
        drawContext.canvas.nativeCanvas.drawText("▬ ${stepM.toInt()} m", 16f, size.height - 16f, paint)
        if (loc == null) return@Canvas

        val cosLat = cos(Math.toRadians(loc.latitude)).toFloat()
        fun proj(lat: Double, lon: Double) = Offset(
            center.x + ((lon - loc.longitude) * 111_320.0 * cosLat).toFloat() * zoom,
            center.y - ((lat - loc.latitude) * 110_540.0).toFloat() * zoom,
        )

        // camino recorrido (el mapa que Nubo se va inventando)
        val path = Path(); var prev: DoubleArray? = null
        for (pt in vm.trail) {
            val o = proj(pt[0], pt[1])
            val gap = prev?.let { val r = FloatArray(1); Location.distanceBetween(it[0], it[1], pt[0], pt[1], r); r[0] } ?: Float.MAX_VALUE
            if (gap > 80f) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
            prev = pt
        }
        drawPath(path, trailC.copy(alpha = 0.7f), style = Stroke(10f, cap = StrokeCap.Round))

        // precisión
        drawCircle(trailC.copy(alpha = 0.12f), (loc.accuracy * zoom).coerceAtLeast(12f), center)

        // destino
        if (target != null) {
            val t = proj(target.lat, target.lon)
            drawLine(Color(0xFFE6455A), center, t, 6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 16f)), cap = StrokeCap.Round)
        }
        // sitios guardados
        paint.textSize = 32f
        for (p in placesSnapshot) {
            val o = proj(p.lat, p.lon)
            val isT = p == target
            drawCircle(if (isT) Color(0xFFE6455A) else Color(0xFF3A7BFF), if (isT) 18f else 13f, o)
            drawCircle(Color.White, 6f, o)
            paint.color = label.toArgbInt()
            drawContext.canvas.nativeCanvas.drawText(p.name, o.x + 20f, o.y + 10f, paint)
        }
    }
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())
