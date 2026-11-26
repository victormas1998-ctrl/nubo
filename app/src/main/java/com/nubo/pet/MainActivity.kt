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
        // Informe de errores: si la app se cierra de golpe, se guarda qué pasó para enseñártelo al volver a abrirla
        val crashFile = java.io.File(filesDir, "crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { crashFile.writeText("Nubo ${BuildConfigLite.version(this)} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}\n\n" + e.stackTraceToString().take(6000)) }
            previous?.uncaughtException(t, e)
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 29) add(Manifest.permission.ACTIVITY_RECOGNITION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) perms.launch(wanted.toTypedArray())
        val lastCrash = crashFile.takeIf { it.exists() }?.readText()?.also { crashFile.delete() }
        setContent {
            NuboTheme(vm.theme) {
                App(vm) { perms.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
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
fun NuboTheme(mode: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val scheme = if (dark)
        darkColorScheme(primary = Color(0xFFFFA6C9), secondary = Color(0xFFB9A6FF), primaryContainer = Color(0xFF5A2A45), tertiary = Color(0xFFFFD27F))
    else lightColorScheme(primary = Color(0xFFD9468A), secondary = Color(0xFF6C63FF), primaryContainer = Color(0xFFFFD9E8), tertiary = Color(0xFFFF9F1C))
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(vm: PetViewModel, askNotifications: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.OpenTab -> if (e.index >= 0) tab = if (e.index == 1) 3 else e.index // 1 = mapa en el cerebro
                is UiEvent.OpenUri -> openUri(ctx, e)
                is UiEvent.Timer -> if (!Tools.timer(ctx, e.seconds, e.label)) toast(ctx, "No encuentro la app de reloj ⏱️")
                is UiEvent.Alarm -> if (!Tools.alarm(ctx, e.hour, e.minute, e.label)) toast(ctx, "No encuentro la app de reloj ⏰")
                is UiEvent.Haptic -> haptic.performHapticFeedback(if (e.strong) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                is UiEvent.Speak -> {}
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
