package com.nubo.pet

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.nubo.pet.ui.GamesScreen
import com.nubo.pet.ui.HomeScreen
import com.nubo.pet.ui.KnowScreen
import com.nubo.pet.ui.MapScreen
import com.nubo.pet.ui.StyleScreen

class MainActivity : ComponentActivity() {
    private val vm: PetViewModel by viewModels()
    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.onPermissionsResult() }

    override fun onCreate(savedInstanceState: Bundle?) {
        // el informe de errores lo guarda NuboApp; aquí solo se enseña
        val crashFile = java.io.File(filesDir, "crash.txt")
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) perms.launch(wanted.toTypedArray())
        val lastCrash = crashFile.takeIf { it.exists() }?.readText()?.also { crashFile.delete() }
        // novedades de la versión (o bienvenida la primera vez)
        val uiPrefs = getSharedPreferences("ui", MODE_PRIVATE)
        val ver = BuildConfigLite.version(this)
        val seen = uiPrefs.getString("seenVersion", null)
        val news = if (seen == ver || lastCrash != null) null else if (seen == null && vm.isNewUser()) WELCOME else CHANGELOG
        uiPrefs.edit().putString("seenVersion", ver).apply()
        setContent {
            NuboTheme(vm.theme, vm.look.color) {
                App(vm, askPermission = { perms.launch(arrayOf(it)) }) { perms.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
                var showNews by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(news != null) }
                if (showNews && news != null) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { showNews = false },
                    title = { Text(news.first) },
                    text = { Text(news.second, style = MaterialTheme.typography.bodyMedium) },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { showNews = false }) { Text("¡Vamos! 🦎") } },
                )
                var show by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(lastCrash != null) }
                if (show && lastCrash != null) androidx.compose.material3.AlertDialog(
                    onDismissRequest = { show = false },
                    title = { Text("😵 Nubo se cayó la última vez") },
                    text = { Text("Copia este informe y mándaselo a Claude para que lo arregle:\n\n" + lastCrash.take(900), style = MaterialTheme.typography.bodySmall) },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            val cm = getSystemService(android.content.ClipboardManager::class.java)
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("Informe de Nubo", lastCrash))
                            toast(this@MainActivity, "Informe copiado 📋"); show = false
                        }) { Text("Copiar informe") }
                    },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { show = false }) { Text("Cerrar") } },
                )
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    /** Atajos de la pantalla de inicio y textos compartidos desde otras apps. */
    private fun handleIntent(i: Intent?) {
        when (i?.action) {
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.sharedText(it) }
            "com.nubo.pet.WALK" -> vm.setOverlay(true)
            "com.nubo.pet.PLAY" -> vm.openTab(10)
            "com.nubo.pet.TALK" -> vm.openTab(0)
        }
    }

    /** El usuario sale con Inicio/Recientes: Nubo sale a pasear por la pantalla (la app aún está en primer plano, así que se permite). */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        vm.onLeavingApp()
    }

    override fun onStart() { super.onStart(); vm.onForeground(true) }
    override fun onStop() { vm.onForeground(false); super.onStop() }
}

@Composable
fun NuboTheme(mode: Int = 0, seed: Long = 0xFFFFA6C9, content: @Composable () -> Unit) {
    val dark = when (mode) { 1, 3 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    if (mode == 3) { // alto contraste: negro sobre blanco y colores intensos
        MaterialTheme(colorScheme = lightColorScheme(primary = Color.Black, onPrimary = Color.White, secondary = Color(0xFF0033CC), primaryContainer = Color(0xFFFFEB3B),
            onPrimaryContainer = Color.Black, background = Color.White, surface = Color.White, onSurface = Color.Black, outline = Color.Black, tertiary = Color(0xFFB00020)), content = content)
        return
    }
    // los colores de la app siguen el color de tu Nubo
    val c = Color(seed)
    fun mix(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)
    val scheme = if (dark)
        darkColorScheme(primary = mix(c, Color.White, 0.15f), secondary = Color(0xFFB9A6FF), primaryContainer = mix(c, Color.Black, 0.6f), tertiary = Color(0xFFFFD27F))
    else lightColorScheme(primary = mix(c, Color.Black, 0.35f), secondary = Color(0xFF6C63FF), primaryContainer = mix(c, Color.White, 0.65f), tertiary = Color(0xFFFF9F1C))
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(vm: PetViewModel, askPermission: (String) -> Unit = {}, askNotifications: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.OpenTab -> if (e.index >= 0) tab = when (e.index) { 1 -> 3; 10 -> 1; else -> e.index } // 1 = mapa en el cerebro · 10 = jugar
                is UiEvent.OpenUri -> openUri(ctx, e)
                is UiEvent.Timer -> if (!Tools.timer(ctx, e.seconds, e.label)) toast(ctx, "No encuentro la app de reloj ⏱️")
                is UiEvent.Alarm -> if (!Tools.alarm(ctx, e.hour, e.minute, e.label)) toast(ctx, "No encuentro la app de reloj ⏰")
                is UiEvent.Haptic -> haptic.performHapticFeedback(if (e.strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                is UiEvent.Speak -> {}
                is UiEvent.AskPermission -> askPermission(e.permission)
                UiEvent.AskNotifications -> if (Build.VERSION.SDK_INT >= 33 &&
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotifications()
            }
        }
    }
    LaunchedEffect(tab) { vm.onMapVisible(tab == 3) }

    Scaffold(bottomBar = {
        NavigationBar {
            listOf("🦎" to vm.look.name, "🎮" to "Jugar", "📚" to "Saber", "🗺️" to "Mapa", "🎨" to "Estilo").forEachIndexed { i, (icon, label) ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(icon) }, label = { Text(label, maxLines = 1) })
            }
        }
    }) { pad ->
        // al abrir la app, la pantalla «escala» desde el centro, como si Nubo la abriera
        val open = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) { open.animateTo(1f, androidx.compose.animation.core.spring(0.7f, 180f)) }
        Box(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().graphicsLayer {
            val v = open.value
            scaleX = 0.86f + 0.14f * v; scaleY = 0.86f + 0.14f * v; alpha = v.coerceIn(0f, 1f)
            rotationX = (1 - v) * 12f; cameraDistance = 12f * density
        }) {
            AnimatedContent(
                targetState = tab, label = "tabs",
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(spring(0.85f, 380f)) { it / 4 * dir } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(200)) { -it / 4 * dir } + fadeOut(tween(160)))
                },
            ) { t ->
                when (t) {
                    0 -> HomeScreen(vm)
                    1 -> GamesScreen(vm) { tab = 0 }
                    2 -> KnowScreen(vm) { tab = 0 }
                    3 -> MapScreen(vm)
                    else -> StyleScreen(vm)
                }
            }
        }
    }
}

object BuildConfigLite {
    fun version(ctx: Context): String = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
}

private fun toast(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_LONG).show()

private fun openUri(ctx: Context, e: UiEvent.OpenUri) {
    if (e.pkg == PetViewModel.USAGE_ACCESS) {
        toast(ctx, "Busca «Nubo» y actívalo: así sabe cuándo estás en la pantalla de inicio 🧭")
        runCatching { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return
    }
    if (e.pkg == PetViewModel.NOTIF_ACCESS) {
        toast(ctx, "Busca «Nubo» y actívalo para que vea contigo tus vídeos 🍿")
        runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return
    }
    if (e.pkg == PetViewModel.OVERLAY_SETTINGS) {
        toast(ctx, "Activa «Mostrar sobre otras apps» para Nubo y vuelve 🦎")
        runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse(e.uri))) }
        return
    }
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(e.uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(if (e.pkg != null) Intent(i).setPackage(e.pkg) else i)
    } catch (_: ActivityNotFoundException) {
        try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) { toast(ctx, "No encuentro Google Maps en este móvil 😢") }
    }
}


private val WELCOME = "¡Hola! Soy tu ajolote 🦎" to ("Te pediré algunos permisos, y todos son opcionales:\n" +
    "• 📍 Ubicación: para mi mapa y guardar sitios.\n• 🔔 Notificaciones: buenos días, recordatorios y cumpleaños.\n• 👣 Actividad: contar tus pasos.\n" +
    "• 🪟 Superposición (en Estilo): salir a pasear por tu pantalla.\n\nTodo lo que aprendo se guarda solo en tu móvil. Escribe «ayuda» para ver lo que sé hacer.")
private val CHANGELOG = "✨ Novedades de Nubo" to ("• Notas, lista de la compra, tareas, hábitos, recetas, horario y tarjetas de estudio\n" +
    "• Más de 20 juegos nuevos: ahorcado, tres en raya, sopa de letras, Simón dice, carreras…\n• Burbujas y tienda, comida favorita secreta, misiones diarias\n" +
    "• Nuevos disfraces, accesorios y escenarios, con decoración de temporada\n• Widget, atajos, mosaico de ajustes rápidos y «Compartir con Nubo»\n" +
    "• Animaciones nuevas: bostezos, estornudos, rubor, zoom con dos dedos…\nEscribe «ayuda» para verlo todo 🦎")
