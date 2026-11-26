package com.nubo.pet

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.nubo.pet.ui.Creature
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.random.Random

/**
 * Nubo fuera de la app: pasea por encima de cualquier pantalla.
 * - Arrástralo y suéltalo: se cae con gravedad. Tócalo: se ríe. Doble toque: abre la app. Mantener: se va a casa.
 * - Minijuego: aparecen galletas 🍪 por la pantalla; si tocas una, Nubo corre a comérsela y gana XP.
 * Necesita el permiso «Mostrar sobre otras apps». Se puede parar desde la notificación.
 */
class OverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry

    private val scope = MainScope()
    private lateinit var wm: WindowManager
    private var petView: ComposeView? = null
    private var snackView: ComposeView? = null
    private lateinit var petParams: WindowManager.LayoutParams
    private var snackParams: WindowManager.LayoutParams? = null

    private var look by mutableStateOf(Look())
    private var level by mutableStateOf(1)

    /** Lee el aspecto actual (color, orejas, accesorios…) del archivo de memoria. */
    private fun reloadLook() {
        runCatching { Memory(File(filesDir, "nubo.json")).apply { load() }.let { look = it.look; level = levelFor(it.xp) } }
    }
    private var mood by mutableStateOf(Mood.HAPPY)
    private var walking by mutableStateOf(false)
    private var facingRight by mutableStateOf(false)
    private var bubble by mutableStateOf<String?>(null)
    // animaciones de trepar y aparecer
    private var rotationDeg by mutableFloatStateOf(0f)   // 0 suelo, -90 pared derecha, 180 techo, 90 pared izquierda
    private var appearScale by mutableFloatStateOf(1f)
    private var thread by mutableFloatStateOf(0f)        // hilo de araña al bajar desde arriba
    private var portal by mutableFloatStateOf(0f)        // portal de agua bajo sus pies
    private var gadget by mutableStateOf(false)          // lleva el lanzaportales en la mano
    private var dragging = false
    private var watching: NowPlaying? = null
    private var lastMediaKey = ""
    private var lastWatchTalk = 0L
    private var busy: Job? = null
    private var bubbleJob: Job? = null

    private val dens get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * dens).toInt()
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels
    private val petW get() = dp(140)
    private val petH get() = dp(160)
    private val groundY get() = screenH - petH - dp(90)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { prefs(this).edit().putBoolean("stopped", true).apply(); stopSelf() }
        else reloadLook()
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        ssc.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        reloadLook()
        Tools.ensureChannel(this)
        ServiceCompat.startForeground(this, 77, notification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)

        wm = getSystemService(WindowManager::class.java)
        petParams = params(petW, petH).apply { x = screenW - petW - dp(12); y = groundY }
        petView = compose { PetContent() }.also { wm.addView(it, petParams) }
        registry.currentState = Lifecycle.State.RESUMED
        entrance()
        scope.launch { life() }
        scope.launch { watchMedia() }
    }

    override fun onDestroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel()
        runCatching { petView?.let { wm.removeView(it) } }
        runCatching { snackView?.let { wm.removeView(it) } }
        super.onDestroy()
    }

    // ------------------------------------------------------------ interfaz
    @androidx.compose.runtime.Composable
    private fun PetContent() {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true; busy?.cancel(); walking = false; thread = 0f; mood = Mood.DIZZY },
                    onDragEnd = { dragging = false; fall() },
                    onDragCancel = { dragging = false; fall() },
                ) { change, d ->
                    change.consume()
                    petParams.x = (petParams.x + d.x.toInt()).coerceIn(-dp(20), screenW - petW + dp(20))
                    petParams.y = (petParams.y + d.y.toInt()).coerceIn(-dp(30), screenH - petH)
                    update()
                }
            },
        ) {
            // hilo y portal, detrás de Nubo
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2
                if (thread > 0f) drawLine(Color.White.copy(alpha = 0.85f), Offset(cx, 0f), Offset(cx, 44.dp.toPx() + 14.dp.toPx()), 2.dp.toPx())
                if (portal > 0f) {
                    val fy = 150.dp.toPx(); val w = size.width * 0.48f * portal
                    drawOval(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF1B3A8A), Color(0xFF3FA9F5), Color(0x003FA9F5)), Offset(cx, fy), w),
                        Offset(cx - w, fy - w * 0.22f), androidx.compose.ui.geometry.Size(w * 2, w * 0.44f))
                    drawOval(Color.White.copy(alpha = 0.6f * portal), Offset(cx - w * 0.8f, fy - w * 0.17f), androidx.compose.ui.geometry.Size(w * 1.6f, w * 0.34f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(dp2(44)), contentAlignment = Alignment.BottomCenter) {
                    bubble?.let {
                        Text(
                            it, fontSize = 11.sp, lineHeight = 13.sp, color = Color(0xFF2B2440), textAlign = TextAlign.Center, maxLines = 3,
                            modifier = Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Creature(
                    look = look, mood = mood, level = level, walking = walking, gadget = gadget,
                    modifier = Modifier.size(dp2(110)).graphicsLayer {
                        rotationZ = rotationDeg
                        scaleX = (if (facingRight) -1f else 1f) * appearScale; scaleY = appearScale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (appearScale < 1f) 1f else 0.5f)
                    },
                    onTap = { tap() }, onDoubleTap = { openApp() }, onLongPress = { goHome() },
                )
            }
        }
    }

    /** Ondas de agua por TODA la pantalla, como si la pantalla se moviera al aparecer Nubo. */
    @androidx.compose.runtime.Composable
    private fun RippleFx(cx: Float, cy: Float) {
        val a = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
        androidx.compose.runtime.LaunchedEffect(Unit) { a.animateTo(1f, androidx.compose.animation.core.tween(1400)) }
        Canvas(Modifier.fillMaxSize()) {
            for (k in 0..3) {
                val t = ((a.value - k * 0.14f) / 0.86f).coerceIn(0f, 1f); if (t <= 0f || t >= 1f) continue
                drawCircle(Color(0xFF8FDBFF).copy(alpha = (1 - t) * 0.55f), t * size.maxDimension * 0.7f, Offset(cx, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke((1 - t) * 14.dp.toPx() + 1.dp.toPx()))
            }
            for (i in 0 until 10) { // gotitas
                val ang = i * 0.628f; val d = a.value * 160.dp.toPx(); val up = 4 * a.value * (1 - a.value) * 120.dp.toPx()
                drawCircle(Color(0xCCBFEFFF).copy(alpha = (1 - a.value).coerceIn(0f, 1f)), 5.dp.toPx(),
                    Offset(cx + kotlin.math.cos(ang) * d, cy - up + kotlin.math.sin(ang) * d * 0.25f))
            }
        }
    }

    private fun dp2(v: Int) = v.dp

    // ------------------------------------------------------------ comportamiento
    private suspend fun life() {
        var nextSnack = System.currentTimeMillis() + 15_000
        while (true) {
            delay(Random.nextLong(3500, 8000))
            if (dragging || busy?.isActive == true) continue
            val nm = getSystemService(android.app.NotificationManager::class.java)
            if (nm.currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) { mood = Mood.SLEEPY; continue }
            val now = System.currentTimeMillis()
            // viendo un vídeo: se queda sentado, sin galletas, y comenta muy de vez en cuando
            val np = watching
            if (np != null) {
                if (now - lastWatchTalk > Random.nextLong(150_000, 300_000)) { lastWatchTalk = now; say(MediaWatcher.idleLine(np), Mood.CURIOUS) }
                continue
            }
            if (snackView == null && now > nextSnack) { spawnSnack(); nextSnack = now + Random.nextLong(25_000, 60_000); continue }
            when (Random.nextInt(10)) {
                in 0..3 -> walkTo(Random.nextInt(0, screenW - petW))
                4, 5 -> climbTour()
                6 -> say(randomLine(), Mood.HAPPY)
                7 -> if (look.portalGun) portalJump() else say(randomLine(), Mood.HAPPY)
                8 -> { mood = Mood.SLEEPY; delay(4000); mood = Mood.HAPPY }
                else -> { mood = Mood.CURIOUS; say("👀", Mood.CURIOUS) }
            }
        }
    }

    /** Mira cada pocos segundos qué se reproduce y reacciona al empezar algo nuevo. */
    private suspend fun watchMedia() {
        while (true) {
            delay(4000)
            if (!prefs(this).getBoolean("reactVideos", true)) { watching = null; continue }
            val nm = getSystemService(android.app.NotificationManager::class.java)
            if (nm.currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) { watching = null; continue }
            val np = runCatching { MediaWatcher.current(this) }.getOrNull()
            watching = np
            if (np == null) { if (lastMediaKey.isNotEmpty()) { lastMediaKey = ""; say("¿Ya se acabó? ¡Me ha gustado! 👏", Mood.HAPPY) }; continue }
            val key = "${np.pkg}|${np.title}"
            if (key == lastMediaKey || dragging) continue
            lastMediaKey = key; lastWatchTalk = System.currentTimeMillis()
            val (line, m) = MediaWatcher.react(np, look.name)
            // se va a una esquina de abajo para no tapar el vídeo
            walkTo(screenW - petW - dp(4)) { say(line, m) }
            if (np.title != null) recordWatched(np)
        }
    }

    private fun recordWatched(np: NowPlaying) = runCatching {
        val p = prefs(this)
        val arr = org.json.JSONArray(p.getString("watched", "[]"))
        arr.put(org.json.JSONArray().put(np.title).put(np.app).put(System.currentTimeMillis()).put(np.isVideo))
        val trimmed = org.json.JSONArray(); val from = maxOf(0, arr.length() - 30)
        for (i in from until arr.length()) trimmed.put(arr.get(i))
        p.edit().putString("watched", trimmed.toString()).putInt("xp", p.getInt("xp", 0) + 1).apply()
    }

    // ------------------------------------------------------------ animaciones
    private suspend fun tween(ms: Long, ease: (Float) -> Float = { it }, f: (Float) -> Unit) {
        val start = android.os.SystemClock.uptimeMillis()
        while (true) {
            val t = ((android.os.SystemClock.uptimeMillis() - start) / ms.toFloat()).coerceAtMost(1f)
            f(ease(t)); if (t >= 1f) break; delay(16)
        }
    }
    private val easeOut: (Float) -> Float = { 1 - (1 - it) * (1 - it) }
    private val overshoot: (Float) -> Float = { t -> val c = 1.7f; 1 + (c + 1) * (t - 1) * (t - 1) * (t - 1) + c * (t - 1) * (t - 1) }

    private suspend fun moveTo(tx: Int, ty: Int, speedDp: Int = 75, ease: (Float) -> Float = { it }) {
        val sx = petParams.x; val sy = petParams.y
        val dist = kotlin.math.hypot((tx - sx).toFloat(), (ty - sy).toFloat())
        tween((dist / dp(speedDp) * 1000).toLong().coerceAtLeast(150), ease) { t ->
            petParams.x = (sx + (tx - sx) * t).toInt(); petParams.y = (sy + (ty - sy) * t).toInt(); update()
        }
    }

    private suspend fun turnTo(deg: Float, tx: Int, ty: Int, ms: Long = 380) {
        val r0 = rotationDeg; val sx = petParams.x; val sy = petParams.y
        tween(ms, easeOut) { t -> rotationDeg = r0 + (deg - r0) * t; petParams.x = (sx + (tx - sx) * t).toInt(); petParams.y = (sy + (ty - sy) * t).toInt(); update() }
    }

    /** Entrada al aparecer en la pantalla: una de cuatro, al azar. */
    private fun entrance() {
        busy?.cancel()
        busy = scope.launch {
            when (Random.nextInt(4)) {
                0 -> { // trepa desde el borde de abajo: se asoma, mira y salta
                    petParams.x = Random.nextInt(dp(10), screenW - petW - dp(10)); petParams.y = screenH; update()
                    moveTo(petParams.x, groundY + dp(70), 110, easeOut)
                    say("👀 ¿Hay alguien?", Mood.CURIOUS); delay(900)
                    tween(420, overshoot) { t -> petParams.y = (groundY + dp(70) - (dp(70) + dp(45)) * t).toInt(); update() }
                    say("¡Hop! ¡Ya estoy aquí! 🦎", Mood.EXCITED); fall()
                }
                1 -> { // baja colgado de un hilo desde arriba y se suelta
                    petParams.x = Random.nextInt(dp(10), screenW - petW - dp(10)); petParams.y = -petH; update()
                    thread = 1f; rotationDeg = 0f
                    moveTo(petParams.x, (screenH * 0.3f).toInt(), 90, easeOut)
                    say("¡Holaaa desde arriba! 🕸️", Mood.EXCITED)
                    repeat(3) { tween(300) { t -> rotationDeg = kotlin.math.sin(t * 6.283f) * 8f } }
                    delay(400); thread = 0f; say("¡Me suelto! 😆", Mood.EXCITED); fall()
                }
                2 -> { // sale de un portal de agua
                    petParams.x = Random.nextInt(dp(10), screenW - petW - dp(10)); petParams.y = groundY; update()
                    appearScale = 0f
                    tween(380, easeOut) { t -> portal = t }
                    tween(520, overshoot) { t -> appearScale = t.coerceAtLeast(0f) }
                    say("¡Tachán! ✨", Mood.EXCITED)
                    tween(380) { t -> portal = 1 - t }
                }
                else -> { // salpicón: la pantalla «se mueve» con ondas y salta desde abajo
                    petParams.x = Random.nextInt(dp(10), screenW - petW - dp(10)); petParams.y = screenH; update()
                    ripple(petParams.x + petW / 2, groundY + dp(150))
                    delay(250)
                    tween(520, easeOut) { t -> petParams.y = (screenH + (groundY - dp(90) - screenH) * t).toInt(); update() }
                    say("¡SPLASH! 🫧", Mood.EXCITED); fall()
                }
            }
            appearScale = 1f; portal = 0f; thread = 0f
        }
    }
    // (fall() cancela la animación en curso y toma el relevo: por eso «fall» va siempre al final)

    private fun ripple(cx: Int, cy: Int) = runCatching {
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        val v = compose { RippleFx(cx.toFloat(), cy.toFloat()) }
        wm.addView(v, p)
        scope.launch { delay(1600); runCatching { wm.removeView(v) } }
    }

    /** Lanzaportales: dispara al suelo, se mete en el portal y sale por otro en otra parte de la pantalla. */
    private fun portalJump() {
        busy?.cancel()
        busy = scope.launch {
            rotationDeg = 0f; gadget = true
            say(listOf("¡Pium! 🫧", "¡Lanzaportales activado! ✨", "¡Nos vemos al otro lado!").random(), Mood.EXCITED)
            delay(700)
            tween(350, easeOut) { portal = it }
            tween(380) { appearScale = 1 - it }
            tween(250) { portal = 1 - it }
            gadget = false
            val high = Random.nextBoolean()
            petParams.x = Random.nextInt(dp(10), screenW - petW - dp(10))
            petParams.y = if (high) dp(80) + Random.nextInt(0, (screenH * 0.4f).toInt()) else groundY
            update(); delay(300)
            tween(300, easeOut) { portal = it }
            tween(480, overshoot) { appearScale = it.coerceAtLeast(0f) }
            say(listOf("¡Tachán! ✨", "¡Aquí estoy! 🦎", "¡Teletransporte completado!").random(), Mood.EXCITED)
            tween(300) { portal = 1 - it }
            appearScale = 1f
            if (high) fall()
        }
    }

    /** Trepa por la pared, a veces cruza el techo boca abajo y se deja caer. */
    private fun climbTour() {
        busy?.cancel()
        busy = scope.launch {
            val right = Random.nextBoolean()
            val cornerX = if (right) screenW - petW else 0
            val wallX = if (right) screenW - dp(125) else -dp(15)
            val wallDeg = if (right) -90f else 90f
            facingRight = right; walking = true
            moveTo(cornerX, groundY)
            walking = false
            say(listOf("¡A escalar! 🧗", "¿Qué habrá ahí arriba? 👀", "¡Modo lagartija! 🦎").random(), Mood.EXCITED)
            turnTo(wallDeg, wallX, groundY - dp(50))
            walking = true
            val topY = dp(70) + Random.nextInt(0, (screenH * 0.25f).toInt())
            moveTo(wallX, topY, 60)
            walking = false
            if (Random.nextBoolean()) {
                // al techo, boca abajo
                turnTo(180f, if (right) screenW - petW - dp(20) else dp(20), -dp(20))
                walking = true; facingRight = !right
                moveTo(Random.nextInt(dp(20), screenW - petW - dp(20)), -dp(20), 55)
                walking = false
                say(listOf("¡Estoy boca abajo! 🙃", "¡Mira, sin manos! 😎").random(), Mood.EXCITED); delay(1200)
                say("¡Me suelto! 😆", Mood.EXCITED)
                fall()
            } else {
                delay(800); say("¡Qué vistas! 🏔️", Mood.HAPPY); delay(900)
                walking = true; moveTo(wallX, groundY - dp(50), 80); walking = false
                turnTo(0f, cornerX, groundY)
            }
        }
    }

    private fun walkTo(targetX: Int, then: (() -> Unit)? = null) {
        busy?.cancel()
        busy = scope.launch {
            facingRight = targetX > petParams.x
            walking = true; mood = Mood.HAPPY
            val speed = dp(70) // px por segundo
            while (abs(petParams.x - targetX) > 4) {
                delay(16)
                val step = (speed * 0.016f).toInt().coerceAtLeast(1)
                petParams.x += if (targetX > petParams.x) minOf(step, targetX - petParams.x) else -minOf(step, petParams.x - targetX)
                update()
            }
            walking = false
            then?.invoke()
        }
    }

    private fun fall() {
        busy?.cancel()
        busy = scope.launch {
            var v = 0f
            val r0 = rotationDeg; thread = 0f
            while (petParams.y < groundY) {
                rotationDeg = r0 * ((groundY - petParams.y).toFloat() / maxOf(1, groundY)).coerceIn(0f, 1f) * 0.6f
                delay(16); v += dp(2200) * 0.016f
                petParams.y = (petParams.y + (v * 0.016f).toInt()).coerceAtMost(groundY)
                petParams.x = petParams.x.coerceIn(0, screenW - petW); update()
            }
            rotationDeg = 0f
            mood = Mood.DIZZY; say(listOf("¡Uiii! 😵", "¡Aterrizaje perfecto! …más o menos", "¡Otra vez, otra vez!").random(), Mood.DIZZY)
            delay(1500); mood = Mood.HAPPY
        }
    }

    private fun tap() {
        mood = Mood.EXCITED
        say(listOf("¡Jijiji! 🤭", "¡Cosquillas!", "¡Hola! 👋", "¿Me has llamado? 😄").random(), Mood.EXCITED)
        prefs(this).edit().putInt("pets", prefs(this).getInt("pets", 0) + 1).apply()
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun goHome() {
        say("¡Me vuelvo a casa! 👋", Mood.SAD)
        scope.launch { delay(1200); prefs(this@OverlayService).edit().putBoolean("stopped", true).apply(); stopSelf() }
    }

    private fun say(text: String, m: Mood) {
        bubble = text; mood = m
        bubbleJob?.cancel()
        bubbleJob = scope.launch { delay(3500); bubble = null; if (!walking) mood = Mood.HAPPY }
    }

    private fun randomLine(): String {
        val bat = registerReceiver(null, IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val h = LocalTime.now()
        return listOf(
            "Paseíto 🐾", "¿Qué miras? 👀", "¡Esta pantalla es enorme!", "¿Jugamos? Busca galletas 🍪",
            "Son las ${h.format(DateTimeFormatter.ofPattern("HH:mm"))} ⏰", "Me gusta estar contigo 💖",
            if (bat in 1..20) "Batería al $bat%… ¡a cargar! 🔋" else "¡Batería al $bat%, a tope! ⚡",
            if (h.hour >= 23 || h.hour < 6) "Es tardísimo… 🥱" else "¡Qué buen día!",
        ).random()
    }

    // ------------------------------------------------------------ minijuego de galletas
    private fun spawnSnack() {
        val size = dp(56)
        val p = params(size, size).apply { x = Random.nextInt(dp(16), screenW - size - dp(16)); y = Random.nextInt(dp(120), groundY) }
        val snack = listOf("🍪", "🍓", "🍩", "🧁", "🍎").random()
        snackParams = p
        snackView = compose {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { eatSnack() } }, contentAlignment = Alignment.Center) {
                Text(snack, fontSize = 34.sp)
            }
        }.also { wm.addView(it, p) }
        say("¡Mira! ¡Comida! ¡Tócala! 😋", Mood.HUNGRY)
        scope.launch { delay(12_000); if (snackParams === p) { removeSnack(); say("Ooh… se fue 😢", Mood.SAD) } }
    }

    private fun removeSnack() { runCatching { snackView?.let { wm.removeView(it) } }; snackView = null; snackParams = null }

    private fun eatSnack() {
        val target = ((snackParams?.x ?: 0) - petW / 2 + dp(28)).coerceIn(0, screenW - petW)
        removeSnack()
        walkTo(target) {
            say(listOf("¡Ñam ñam! 😋", "¡Riquísimo!", "¡Gracias! +XP ⭐").random(), Mood.EXCITED)
            prefs(this).edit()
                .putInt("xp", prefs(this).getInt("xp", 0) + 3)
                .putInt("snacks", prefs(this).getInt("snacks", 0) + 1).apply()
        }
    }

    // ------------------------------------------------------------ utilidades
    private fun compose(content: @androidx.compose.runtime.Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@OverlayService)
        setViewTreeSavedStateRegistryOwner(this@OverlayService)
        setContent(content)
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun update() = runCatching { petView?.let { wm.updateViewLayout(it, petParams) } }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, OverlayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, Tools.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nubo)
            .setContentTitle("${look.name} está paseando por tu pantalla 🐾")
            .setContentText("Toca galletas para darle de comer. Mantén pulsado a ${look.name} para guardarlo.")
            .setContentIntent(open).setOngoing(true)
            .addAction(0, "Guardar a ${look.name}", stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.nubo.pet.STOP_OVERLAY"
        fun prefs(c: Context) = c.getSharedPreferences("overlay", Context.MODE_PRIVATE)
    }
}
