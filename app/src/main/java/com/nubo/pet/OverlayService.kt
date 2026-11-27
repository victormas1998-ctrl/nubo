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
import com.nubo.pet.ui.drawToyBall
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.joinAll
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

    /** Aleatorio en [a, b) que no falla si el hueco es demasiado pequeño (p. ej. con el móvil en horizontal). */
    private fun rnd(a: Int, b: Int) = if (b <= a) a else Random.nextInt(a, b)
    private val dens get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * dens).toInt()
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels
    /** Tamaño elegido en Estilo (70–130 %). */
    private val petScale by lazy { prefs(this).getFloat("scale", 1f).coerceIn(0.7f, 1.3f) }
    private val petW get() = maxOf(dp(120), (dp(140) * petScale).toInt())
    private val petH get() = dp(44) + (dp(116) * petScale).toInt()
    private val reduceMotion get() = prefs(this).getBoolean("reduceMotion", false)
    private val groundY get() = screenH - petH - dp(90)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (petView == null) { stopSelf(); return START_NOT_STICKY }  // no pudo ponerse en pantalla
        when (intent?.action) {
            ACTION_STOP -> { prefs(this).edit().putBoolean("stopped", true).apply(); stopSelf() }
            // visita por sorpresa: viene un rato y se marcha solo
            ACTION_COME -> walkTo((screenW - petW) / 2) { say(listOf("¡Voy! 🐾", "¿Me llamabas? 😊", "¡Aquí estoy!").random(), Mood.EXCITED) }
            ACTION_VISIT -> { reloadLook(); if (visitUntil == 0L) {
                // si sueles cerrar las visitas enseguida, vienen más cortas
                val factor = (1f - 0.15f * prefs(this).getInt("visitShort", 0)).coerceIn(0.4f, 1f)
                visitStart = System.currentTimeMillis(); visitUntil = visitStart + (Random.nextLong(70_000, 160_000) * factor).toLong() } }
            else -> { reloadLook(); visitUntil = 0L }  // paseo normal: se queda
        }
        return START_NOT_STICKY   // si Android lo cierra, no reaparece por sorpresa
    }

    override fun onCreate() {
        super.onCreate()
        ssc.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        reloadLook()
        Tools.ensureChannel(this)
        wm = getSystemService(WindowManager::class.java)
        petParams = params(petW, petH).apply { x = screenW - petW - dp(12); y = groundY }
        val ok = runCatching {
            ServiceCompat.startForeground(this, 77, notification(),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            check(android.provider.Settings.canDrawOverlays(this)) { "sin permiso de superposición" }
            petView = compose { PetContent() }.also { it.alpha = prefs(this).getFloat("alpha", 1f).coerceIn(0.4f, 1f); wm.addView(it, petParams) }
        }.isSuccess
        if (!ok) { prefs(this).edit().putBoolean("stopped", true).apply(); stopSelf(); return }
        registry.currentState = Lifecycle.State.RESUMED
        entrance()
        scope.launch { life() }
        // se gira a mirar cuando te llega una notificación (si tiene acceso a notificaciones)
        onNotification = { pkg -> mainHandler.post { lookAtNotification(pkg) } }
        // si inclinas mucho el móvil, se resbala hacia el lado de abajo
        runCatching { val sm = getSystemService(android.hardware.SensorManager::class.java)
            sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(tiltListener, it, android.hardware.SensorManager.SENSOR_DELAY_NORMAL) } }
        // saluda cuando desbloqueas el móvil
        runCatching { androidx.core.content.ContextCompat.registerReceiver(this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), androidx.core.content.ContextCompat.RECEIVER_EXPORTED) }
        scope.launch { watchMedia() }
    }

    override fun onDestroy() {
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel()
        onNotification = null
        runCatching { getSystemService(android.hardware.SensorManager::class.java).unregisterListener(tiltListener) }
        runCatching { unregisterReceiver(unlockReceiver) }
        prefs(this).edit().putLong("alive", 0L).apply()
        runCatching { petView?.let { wm.removeView(it) } }
        runCatching { snackView?.let { wm.removeView(it) } }
        tempViews.toList().forEach { removeTemp(it) }
        super.onDestroy()
    }

    // ------------------------------------------------------------ interfaz
    @androidx.compose.runtime.Composable
    private fun PetContent() {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { dragging = true; busy?.cancel(); walking = false; resetVisuals(); mood = Mood.DIZZY; dragTrack.clear() },
                    onDragEnd = {
                        dragging = false
                        // ¿lo has lanzado? velocidad de los últimos ~120 ms
                        val now = android.os.SystemClock.uptimeMillis()
                        val recent = dragTrack.filter { now - it.third < 120 }
                        var vx = 0f; var vy = 0f
                        if (recent.size >= 2) {
                            val dt = (recent.last().third - recent.first().third).coerceAtLeast(16) / 1000f
                            vx = (recent.last().first - recent.first().first) / dt; vy = (recent.last().second - recent.first().second) / dt
                        }
                        if (kotlin.math.hypot(vx, vy) > dp(1400) && !reduceMotion) fling(vx, vy) else fall()
                    },
                    onDragCancel = { dragging = false; fall() },
                ) { change, d ->
                    change.consume()
                    dragTrack += Triple(petParams.x.toFloat(), petParams.y.toFloat(), android.os.SystemClock.uptimeMillis())
                    dragLook = (dragLook * 0.7f + (d.x / 30f).coerceIn(-1f, 1f) * 0.3f)   // mira hacia donde lo llevas
                    if (dragTrack.size > 12) dragTrack.removeAt(0)
                    petParams.x = (petParams.x + d.x.toInt()).coerceIn(-dp(20), screenW - petW + dp(20))
                    petParams.y = (petParams.y + d.y.toInt()).coerceIn(-dp(30), screenH - petH)
                    update()
                }
            },
        ) {
            // hilo y portal, detrás de Nubo
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2
                if (chute > 0f) { // paracaídas
                    val w = size.width * 0.42f * chute; val top = 6.dp.toPx(); val hgt = 30.dp.toPx()
                    val canopy = androidx.compose.ui.graphics.Path().apply { moveTo(cx - w, top + hgt); quadraticTo(cx, top - hgt * 0.6f, cx + w, top + hgt); quadraticTo(cx, top + hgt * 0.7f, cx - w, top + hgt); close() }
                    drawPath(canopy, androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFFFF8FAB), Color(0xFFFFD27F), Color(0xFF8FD3FF), Color(0xFFB79CFF)), cx - w, cx + w))
                    val body = 44.dp.toPx() + 45.dp.toPx() * petScale
                    for (k in listOf(-1f, -0.35f, 0.35f, 1f)) drawLine(Color.White.copy(alpha = 0.8f), Offset(cx + w * k, top + hgt), Offset(cx + k * 14.dp.toPx(), body), 1.5f)
                }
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
                    // con música, se pone los cascos (si no lleva otro accesorio)
                    look = if (watching?.isVideo == false && look.accessory == 0) look.copy(accessory = 3) else look,
                    mood = mood, level = level, walking = walking, gadget = gadget,
                    tiltX = { if (dragging) dragLook * (if (facingRight) -1f else 1f) else 0f },
                    modifier = Modifier.size(dp2((110 * petScale).toInt())).graphicsLayer {
                        rotationZ = rotationDeg
                        scaleX = (if (facingRight) -1f else 1f) * appearScale; scaleY = appearScale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, if (appearScale < 1f) 1f else 0.5f)
                    },
                    onTap = { tap() }, onDoubleTap = { doubleTap() }, onLongPress = { goHome() },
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
            prefs(this).edit().putLong("alive", System.currentTimeMillis()).apply()   // latido: «sigo en pantalla»
            if (visitUntil > 0L && System.currentTimeMillis() > visitUntil && !dragging) { leaveVisit(); continue }
            if (visitUntil == -1L) { if (busy?.isActive != true && !dragging) leaveVisit(); continue }  // la despedida se interrumpió: otra vez
            if (dragging || busy?.isActive == true) continue
            if (kotlin.math.abs(tiltX) > 5.5f && !reduceMotion && System.currentTimeMillis() - lastSlide > 20_000) { lastSlide = System.currentTimeMillis(); slide(tiltX > 0); continue }
            val nm = getSystemService(android.app.NotificationManager::class.java)
            if (nm.currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL) { mood = Mood.SLEEPY; continue }
            val now = System.currentTimeMillis()
            // viendo un vídeo: se queda sentado, sin galletas, y comenta muy de vez en cuando
            val np = watching
            if (np != null) {
                // dos horas seguidas de vídeos: propone descansar (una vez)
                if (np.isVideo && watchStart > 0 && now - watchStart > 2 * 3_600_000L && !warnedLong) { warnedLong = true; say("👀 Llevamos 2 horas de vídeos… ¿descansamos los ojos un ratito?", Mood.SLEEPY); continue }
                if (!np.isVideo && !reduceMotion && Random.nextInt(3) == 0) { dance(); continue }   // con música, baila
                if (now - lastWatchTalk > Random.nextLong(150_000, 300_000)) { lastWatchTalk = now; say(MediaWatcher.idleLine(np), Mood.CURIOUS) }
                continue
            }
            if (snackView == null && now > nextSnack) { spawnSnack(); nextSnack = now + Random.nextLong(25_000, 60_000); continue }
            // modo explorador: abre una de las apps que elegiste (solo si estás en la pantalla de inicio)
            if (tryExplore(now)) continue
            if (reduceMotion) {   // animaciones reducidas: solo paseos tranquilos, frases y siestas
                when (Random.nextInt(6)) { 0, 1, 2 -> walkTo(rnd(0, screenW - petW)); 3 -> napCorner(); else -> say(randomLine(), Mood.HAPPY) }
                continue
            }
            when (Random.nextInt(17)) {
                in 0..3 -> walkTo(rnd(0, screenW - petW))
                4, 5 -> climbTour()
                10 -> zoomies()
                11 -> screenBall()
                12 -> cornerPeel(appear = false)
                13 -> peekaboo()
                14 -> napCorner()
                15 -> when (Random.nextInt(3)) { 0 -> bubbles(); 1 -> swing(); else -> fishing() }
                16 -> when (Random.nextInt(4)) { 0 -> snackParty(); 1 -> friendVisit(); else -> walkTo(rnd(0, screenW - petW)) }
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
            if (np?.isVideo == true && watching?.isVideo != true) { watchStart = System.currentTimeMillis(); warnedLong = false }
            if (np == null) watchStart = 0L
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

    /** Deja el aspecto normal: visible, sin portal, sin hilo, sin lanzaportales. */
    private fun resetVisuals() { appearScale = 1f; portal = 0f; thread = 0f; gadget = false; chute = 0f }

    /** Si una acción se interrumpió en una pared, en el techo o en el aire, vuelve al suelo antes de seguir. */
    private suspend fun ensureGround() {
        if (rotationDeg == 0f && petParams.y == groundY) return
        val r0 = rotationDeg; val y0 = petParams.y; val x0 = petParams.x
        val tx = x0.coerceIn(0, maxOf(0, screenW - petW))
        tween(260, easeOut) { t -> rotationDeg = r0 * (1 - t); petParams.y = (y0 + (groundY - y0) * t).toInt(); petParams.x = (x0 + (tx - x0) * t).toInt(); update() }
        rotationDeg = 0f
    }

    /** Lanza una acción cancelando la anterior, siempre desde un estado limpio. */
    private fun action(needsGround: Boolean = true, block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) {
        busy?.cancel()
        resetVisuals()
        busy = scope.launch {
            if (needsGround) ensureGround()
            block()
        }
    }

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
        action(needsGround = false) {
            if (Random.nextInt(5) == 4) { cornerPeelInline(); appearScale = 1f; return@action }
            when (Random.nextInt(4)) {
                0 -> { // trepa desde el borde de abajo: se asoma, mira y salta
                    petParams.x = rnd(dp(10), screenW - petW - dp(10)); petParams.y = screenH; update()
                    moveTo(petParams.x, groundY + dp(70), 110, easeOut)
                    say("👀 ¿Hay alguien?", Mood.CURIOUS); delay(900)
                    tween(420, overshoot) { t -> petParams.y = (groundY + dp(70) - (dp(70) + dp(45)) * t).toInt(); update() }
                    say("¡Hop! ¡Ya estoy aquí! 🦎", Mood.EXCITED); fall()
                }
                1 -> { // baja colgado de un hilo desde arriba y se suelta
                    petParams.x = rnd(dp(10), screenW - petW - dp(10)); petParams.y = -petH; update()
                    thread = 1f; rotationDeg = 0f
                    moveTo(petParams.x, (screenH * 0.3f).toInt(), 90, easeOut)
                    say("¡Holaaa desde arriba! 🕸️", Mood.EXCITED)
                    repeat(3) { tween(300) { t -> rotationDeg = kotlin.math.sin(t * 6.283f) * 8f } }
                    delay(400); thread = 0f; say("¡Me suelto! 😆", Mood.EXCITED); fall()
                }
                2 -> { // sale de un portal de agua
                    petParams.x = rnd(dp(10), screenW - petW - dp(10)); petParams.y = groundY; update()
                    appearScale = 0f
                    tween(380, easeOut) { t -> portal = t }
                    tween(520, overshoot) { t -> appearScale = t.coerceAtLeast(0f) }
                    say("¡Tachán! ✨", Mood.EXCITED)
                    tween(380) { t -> portal = 1 - t }
                }
                else -> { // salpicón: la pantalla «se mueve» con ondas y salta desde abajo
                    petParams.x = rnd(dp(10), screenW - petW - dp(10)); petParams.y = screenH; update()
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
        if (addTemp(v, p)) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ removeTemp(v) }, 1600)
    }

    // ------------------------------------------------------------ jugar solo por la pantalla
    /** ¡Ataque de energía! Corre de lado a lado a toda velocidad. */
    private fun zoomies() {
        action {
            rotationDeg = 0f; say(listOf("¡¡ZOOMIES!! 💨", "¡No puedo parar! 🌀", "¡Correeeer! 🏃").random(), Mood.EXCITED)
            repeat(rnd(3, 6)) { k ->
                val tx = if (k % 2 == 0) screenW - petW else 0
                facingRight = tx > petParams.x; walking = true
                moveTo(tx, groundY, 320)
            }
            walking = false; say("Uff… 😮‍💨 ¡qué carrera!", Mood.DIZZY)
        }
    }

    /** Saca una pelota que rebota por TODA la pantalla y va a por ella. ¡Tú también puedes chutarla tocándola! */
    private var ballTapped = false
    private fun screenBall() {
        action {
            rotationDeg = 0f
            val size = dp(56)
            val bp = params(size, size).apply { x = rnd(0, screenW - size); y = -size }
            ballTapped = false
            val ballView = compose {
                Canvas(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { ballTapped = true } }) {
                    drawToyBall(this.size.width / 2f, this.size.height, this.size.minDimension * 1.6f, 0f, bp.x / 300f)
                }
            }
            if (!addTemp(ballView, bp)) return@action
            try {
                say("¡Pelota! ⚽ (¡tócala para chutar tú!)", Mood.EXCITED)
                val floor = groundY + dp(154) - size   // a la altura de los pies de Nubo
                var bx = bp.x.toFloat(); var by = bp.y.toFloat(); var vx = (Random.nextFloat() - 0.5f) * dp(300); var vy = 0f
                var kicks = 0; var last = android.os.SystemClock.uptimeMillis()
                val deadline = last + 45_000          // nunca se queda para siempre
                while (kicks < 5 && android.os.SystemClock.uptimeMillis() < deadline) {
                    delay(16)
                    val now = android.os.SystemClock.uptimeMillis(); val dt = ((now - last) / 1000f).coerceAtMost(0.05f); last = now
                    if (ballTapped) { // patada del humano
                        ballTapped = false
                        vx = (if (bx + size / 2 < screenW / 2) 1 else -1) * (dp(350) + Random.nextInt(dp(300))).toFloat()
                        vy = -(dp(1100) + Random.nextInt(dp(500))).toFloat()
                        say(listOf("¡Buen chut! 😮", "¡Eh, que es mía! 😆", "¡Golazo tuyo!").random(), Mood.EXCITED)
                    }
                    vy += dp(2400) * dt; bx += vx * dt; by += vy * dt
                    if (by > floor) { by = floor.toFloat(); vy = if (vy > dp(250)) -vy * 0.6f else 0f; vx *= 0.85f }
                    if (by < -size) { by = -size.toFloat(); vy = kotlin.math.abs(vy) * 0.5f }                   // techo
                    if (bx < 0 || bx > screenW - size) { bx = bx.coerceIn(0f, (screenW - size).toFloat()); vx = -vx * 0.8f }
                    if (by >= floor) vx *= (1f - 1.5f * dt)
                    if (kotlin.math.abs(vx) < dp(4)) vx = 0f
                    bp.x = bx.toInt(); bp.y = by.toInt(); runCatching { wm.updateViewLayout(ballView, bp) }
                    // Nubo la persigue por el suelo (a la izquierda o a la derecha de la pelota, para poder chutar)
                    val ballCenter = bx + size / 2
                    val side = if (ballCenter > screenW / 2) 1 else -1
                    val target = (ballCenter - petW / 2 + side * dp(30)).toInt().coerceIn(0, screenW - petW)
                    val diff = target - petParams.x
                    facingRight = (ballCenter - (petParams.x + petW / 2)) > 0; walking = kotlin.math.abs(diff) > dp(6)
                    val step = (diff * (5f * dt)).toInt()
                    petParams.x += if (step == 0 && kotlin.math.abs(diff) > 2) diff.sign() * 2 else step
                    petParams.y = groundY; update()
                    val resting = by >= floor && vx == 0f && vy == 0f
                    if (resting && kotlin.math.abs(diff) < dp(24)) {
                        walking = false; delay(200); kicks++
                        // chuta hacia el centro de la pantalla para que no se quede pegada a un borde
                        vx = -side * (dp(250) + Random.nextInt(dp(300))).toFloat(); vy = -(dp(900) + Random.nextInt(dp(600))).toFloat()
                        if (kicks == 3) say(listOf("¡Golazo! ⚽", "¡Toma ya!", "¡Mira qué chut!").random(), Mood.EXCITED)
                    }
                }
                walking = false
                say("¡Qué divertido! 😄", Mood.HAPPY)
            } finally {
                walking = false
                removeTemp(ballView)   // pase lo que pase (arrastrarle, otra acción, fin de visita…)
            }
        }
    }
    private fun Int.sign() = if (this > 0) 1 else -1

    // ------------------------------------------------------------ «mover» la pantalla
    /** Dobla una esquina de la pantalla como una página: detrás hay agua, y Nubo sale (o se mete) por ahí. */
    private fun cornerPeel(appear: Boolean) {
        action { cornerPeelInline() }
    }

    private suspend fun cornerPeelInline() {
        rotationDeg = 0f
        val right = Random.nextBoolean()
        var curl by mutableFloatStateOf(0f)
        val v = compose { PeelFx(right) { curl } }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        if (!addTemp(v, p)) return
        try {
        // Nubo encima de la esquina doblada
        runCatching { petView?.let { wm.removeView(it); wm.addView(it, petParams) } }
        appearScale = 0f
        petParams.x = if (right) screenW - petW - dp(10) else dp(10); petParams.y = groundY; update()
        say(listOf("¡Eh! ¡Detrás de tu pantalla hay agua! 🫧", "*levanta la esquina de la pantalla* 👀").random(), Mood.CURIOUS)
        tween(650, easeOut) { curl = it }
        tween(500, overshoot) { appearScale = it.coerceAtLeast(0f) }
        delay(500)
        walking = true; facingRight = !right
        moveTo(if (right) screenW - petW - dp(140) else dp(140), groundY, 110)
        walking = false
        say("¡Ya estoy fuera! Cierro, que entra frío 🥶", Mood.HAPPY)
        tween(450, easeOut) { curl = 1 - it }
        } finally {
            removeTemp(v)
            appearScale = 1f
        }
    }

    /** Dibujo de la esquina doblada: el «papel» de la pantalla se levanta y deja ver agua con burbujas. */
    @androidx.compose.runtime.Composable
    private fun PeelFx(right: Boolean, curl: () -> Float) {
        Canvas(Modifier.fillMaxSize()) {
            val c = curl(); if (c <= 0f) return@Canvas
            val W = size.width; val H = size.height - dp(40).toFloat()
            val d = kotlin.math.min(W, H) * 0.42f * c
            val cx = if (right) W else 0f
            val ax = if (right) W - d else d // punto en el borde inferior
            val corner = Offset(cx, H); val a = Offset(ax, H); val b = Offset(cx, H - d); val fold = Offset(ax, H - d)
            val hole = androidx.compose.ui.graphics.Path().apply { moveTo(corner.x, corner.y); lineTo(a.x, a.y); lineTo(b.x, b.y); close() }
            drawPath(hole, androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF3FA9F5), Color(0xFF145A8C), Color(0xFF07233D)), corner, d))
            for (i in 0 until 6) drawCircle(Color.White.copy(alpha = 0.5f), d * 0.025f + i % 3, Offset(corner.x + (if (right) -1 else 1) * d * (0.15f + i * 0.09f), corner.y - d * (0.12f + (i * 37 % 5) * 0.05f)))
            // sombra del pliegue
            drawLine(Color.Black.copy(alpha = 0.35f), a, b, d * 0.06f)
            val flap = androidx.compose.ui.graphics.Path().apply { moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(fold.x, fold.y); close() }
            drawPath(flap, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFFF7F7FA), Color(0xFFD5D8E2), Color(0xFF9EA3B3)),
                Offset((a.x + b.x) / 2, (a.y + b.y) / 2), fold))
            drawPath(flap, Color.White.copy(alpha = 0.6f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
        }
    }

    // ------------------------------------------------------------ modo explorador
    /** Ventanas temporales (pelota, esquina doblada, ondas): se quitan SIEMPRE, pase lo que pase. */
    private val tempViews = mutableListOf<android.view.View>()
    private fun addTemp(v: android.view.View, p: WindowManager.LayoutParams) = runCatching { wm.addView(v, p); tempViews += v }.isSuccess
    private fun removeTemp(v: android.view.View) { runCatching { wm.removeView(v) }; tempViews.remove(v) }

    private var lastExplore = 0L
    private var visitUntil = 0L

    /** Fin de la visita: se despide, se mete en un portal y desaparece. */
    private fun leaveVisit() {
        visitUntil = -1L
        action {
            say(listOf("¡Me vuelvo a casa! 👋 Ábreme cuando quieras", "¡Qué buena visita! Hasta luego 🦎", "Me voy a nadar un rato 🫧 ¡Chao!").random(), Mood.HAPPY)
            delay(1800)
            if (Random.nextInt(3) == 0) stickyNote(listOf("Volveré pronto 🦎", "¡Bebe agua! 💧", "Te quiero 💖", "¡Sonríe! 😊", "Gracias por jugar 🫧", "Eres genial ✨").random())
            tween(350, easeOut) { portal = it }
            tween(380) { appearScale = 1 - it }
            tween(250) { portal = 1 - it }
            prefs(this@OverlayService).edit().putBoolean("stopped", true).apply()
            stopSelf()
        }
    }
    private fun tryExplore(now: Long): Boolean {
        val pr = prefs(this)
        if (!pr.getBoolean("explorer", false)) return false
        val apps = pr.getString("explorerApps", "").orEmpty().split(",").filter { it.isNotBlank() }
        if (apps.isEmpty() || now - lastExplore < pr.getInt("explorerMin", 20) * 60_000L || watching != null) return false
        if (Explorer.onHomeScreen(this) != true) return false   // solo si estás en la pantalla de inicio
        if (Random.nextFloat() > 0.35f) return false
        lastExplore = now
        val pkg = apps.random(); val label = Explorer.label(this, pkg)
        action {
            say("👀 ¿Qué habrá en $label? ¡Voy a curiosear!", Mood.CURIOUS)
            walking = true; facingRight = true; moveTo(screenW - petW, groundY, 140); walking = false
            delay(400)
            if (Explorer.open(this@OverlayService, pkg)) {
                delay(1500)
                say(Explorer.comment(pkg, label), Mood.EXCITED)
                pr.edit().putInt("xp", pr.getInt("xp", 0) + 2).putInt("explored", pr.getInt("explored", 0) + 1).apply()
            } else say("Mmm, no he podido entrar en $label 😅", Mood.SAD)
        }
        return true
    }

    /** Lanzaportales: dispara al suelo, se mete en el portal y sale por otro en otra parte de la pantalla. */
    private fun portalJump() {
        action {
            gadget = true
            say(listOf("¡Pium! 🫧", "¡Lanzaportales activado! ✨", "¡Nos vemos al otro lado!").random(), Mood.EXCITED)
            delay(700)
            tween(350, easeOut) { portal = it }
            tween(380) { appearScale = 1 - it }
            tween(250) { portal = 1 - it }
            gadget = false
            val high = Random.nextBoolean()
            petParams.x = rnd(dp(10), screenW - petW - dp(10))
            petParams.y = if (high) dp(80) + rnd(0, (screenH * 0.4f).toInt()) else groundY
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
        action {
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
            val topY = dp(70) + rnd(0, (screenH * 0.25f).toInt())
            moveTo(wallX, topY, 60)
            walking = false
            if (Random.nextBoolean()) {
                // al techo, boca abajo
                turnTo(180f, if (right) screenW - petW - dp(20) else dp(20), -dp(20))
                walking = true; facingRight = !right
                moveTo(rnd(dp(20), screenW - petW - dp(20)), -dp(20), 55)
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
        action {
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
        appearScale = 1f; portal = 0f; gadget = false
        busy = scope.launch {
            var v = 0f
            val r0 = rotationDeg; thread = 0f
            // desde muy alto, abre el paracaídas
            val high = groundY - petParams.y > screenH * 0.4f
            if (high && !reduceMotion) { tween(250) { chute = it }; say("¡Paracaídas! 🪂", Mood.EXCITED) }
            while (petParams.y < groundY) {
                rotationDeg = r0 * ((groundY - petParams.y).toFloat() / maxOf(1, groundY)).coerceIn(0f, 1f) * 0.6f
                delay(16); v += dp(2200) * 0.016f
                if (chute > 0f) v = v.coerceAtMost(dp(260).toFloat())
                petParams.y = (petParams.y + (v * 0.016f).toInt()).coerceAtMost(groundY)
                petParams.x = petParams.x.coerceIn(0, screenW - petW); update()
            }
            rotationDeg = 0f
            if (chute > 0f) { tween(250) { chute = 1 - it }; chute = 0f; say(listOf("¡Aterrizaje de experto! 🪂", "¡Qué vistas desde arriba!").random(), Mood.EXCITED); delay(1200); mood = Mood.HAPPY; return@launch }
            mood = Mood.DIZZY; say(listOf("¡Uiii! 😵", "¡Aterrizaje perfecto! …más o menos", "¡Otra vez, otra vez!").random(), Mood.DIZZY)
            delay(1500); mood = Mood.HAPPY
        }
    }

    /** Doble toque: voltereta. Otro doble toque enseguida: abre la app. */
    private var lastFlip = 0L
    private fun doubleTap() {
        val now = System.currentTimeMillis()
        if (now - lastFlip < 4000) { lastFlip = 0L; openApp(); return }
        lastFlip = now
        action {
            say(listOf("¡Voltereta! 🤸", "¡Mira qué salto! 🌀", "¡Wiii! 🤸").random() + " (otro doble toque y abro la app)", Mood.EXCITED)
            val y0 = petParams.y
            tween(700) { t -> rotationDeg = 360f * t; petParams.y = (y0 - dp(110) * 4 * t * (1 - t)).toInt(); update() }
            rotationDeg = 0f; petParams.y = groundY; update()
        }
    }

    /** Escondite: se mete tras el borde de la pantalla y asoma la cabeza. */
    private fun peekaboo() = action {
        val right = Random.nextBoolean()
        facingRight = right; walking = true
        moveTo(if (right) screenW - petW else 0, groundY)
        val hidden = if (right) screenW - dp(6) else -petW + dp(6)
        val peek = if (right) screenW - (petW * 0.55f).toInt() else -(petW * 0.45f).toInt()
        moveTo(hidden, groundY, 160)
        walking = false
        delay(Random.nextLong(1500, 3500))
        moveTo(peek, groundY, 130, easeOut)
        say("👀 ¡Cucú!", Mood.CURIOUS); delay(1400)
        moveTo(hidden, groundY, 220); delay(900)
        moveTo(peek, groundY, 160, easeOut)
        say(listOf("¡Te vi! 😆", "¡Escondite ganado! 🙈", "¿Me habías perdido? 😜").random(), Mood.EXCITED); delay(1000)
        facingRight = !right; walking = true
        moveTo(rnd(dp(20), screenW - petW - dp(20)), groundY, 90)
        walking = false
    }

    /** Se va a una esquina y se echa una siesta. */
    private fun napCorner() = action {
        val right = Random.nextBoolean(); facingRight = right; walking = true
        moveTo(if (right) screenW - petW else 0, groundY)
        walking = false
        // su tienda de campaña, al lado
        val tw = dp(70); val tp = params(tw, tw).apply { x = if (right) screenW - petW - tw + dp(20) else petW - dp(20); y = groundY + petH - tw - dp(6) }
        val tent = compose { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("⛺", fontSize = 46.sp) } }
        val placed = addTemp(tent, tp)
        try {
            say("Zzz… 😴", Mood.SLEEPY)
            repeat(3) { delay(3200); mood = Mood.SLEEPY; if (Random.nextInt(2) == 0) say("Zzz… 💤", Mood.SLEEPY) }
            say(listOf("¡Ah! ¿Me había dormido? 😳", "Mmm… qué siesta más rica 😌").random(), Mood.HAPPY)
            delay(1200)
        } finally { if (placed) removeTemp(tent) }
    }

    /** Pompas de jabón que suben por la pantalla: tócalas para explotarlas (+1 🫧 cada una). */
    private fun bubbles() = action(needsGround = false) {
        say("¡Pompas! ¡Explótalas! 🫧", Mood.EXCITED)
        val n = Random.nextInt(4, 8)
        (0 until n).map { k -> launch { delay(k * 380L); oneBubble() } }.joinAll()
    }

    private suspend fun oneBubble() {
        val size = dp(Random.nextInt(44, 64))
        val p = params(size, size).apply { x = rnd(0, screenW - size); y = screenH - dp(80) }
        var popped = false
        val v = compose {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { popped = true } }) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Color(0x443FA9F5))
                    drawCircle(Color.White.copy(alpha = 0.75f), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    drawCircle(Color.White.copy(alpha = 0.85f), this.size.minDimension * 0.12f, Offset(this.size.width * 0.33f, this.size.height * 0.3f))
                }
            }
        }
        if (!addTemp(v, p)) return
        try {
            val dur = Random.nextLong(4500, 7000); val start = android.os.SystemClock.uptimeMillis()
            val y0 = p.y; val x0 = p.x; val drift = rnd(dp(15), dp(45))
            while (!popped) {
                val t = (android.os.SystemClock.uptimeMillis() - start) / dur.toFloat()
                if (t >= 1f) break
                p.y = (y0 - (y0 + size) * t).toInt(); p.x = (x0 + drift * kotlin.math.sin(t * 9f)).toInt()
                runCatching { wm.updateViewLayout(v, p) }
                delay(16)
            }
            if (popped) {
                val pr = prefs(this)
                pr.edit().putInt("coins", pr.getInt("coins", 0) + 1).apply()
                say(listOf("¡Plop! 🫧", "¡Pum! +1 🫧", "¡Otra! 😆").random(), Mood.EXCITED)
            }
        } finally { removeTemp(v) }
    }

    /** Nota adhesiva de despedida, unos segundos. */
    private suspend fun stickyNote(text: String) {
        val w = dp(150); val h = dp(110)
        val p = params(w, h).apply { x = (petParams.x + petW / 2 - w / 2).coerceIn(0, maxOf(0, screenW - w)); y = (petParams.y - h).coerceAtLeast(dp(40)) }
        val v = compose {
            Box(Modifier.fillMaxSize().padding(8.dp).graphicsLayer { rotationZ = -4f }.background(Color(0xFFFFE97A), RoundedCornerShape(4.dp)).padding(10.dp),
                contentAlignment = Alignment.Center) {
                Text(text, fontSize = 15.sp, color = Color(0xFF4A3B00), textAlign = TextAlign.Center)
            }
        }
        if (!addTemp(v, p)) return
        try { say("Te dejo una nota 📝", Mood.HAPPY); delay(3500) } finally { removeTemp(v) }
    }

    private val dragTrack = mutableListOf<Triple<Float, Float, Long>>()
    private var dragLook = 0f
    private var chute by mutableFloatStateOf(0f)

    /** Lanzado con un gesto rápido: vuela, rebota en los bordes y en el suelo. */
    private fun fling(vx0: Float, vy0: Float) {
        busy?.cancel(); resetVisuals()
        busy = scope.launch {
            var vx = vx0.coerceIn(-dp(4000).toFloat(), dp(4000).toFloat()); var vy = vy0.coerceIn(-dp(4000).toFloat(), dp(4000).toFloat())
            say(listOf("¡Wiiiii! 🚀", "¡Que me lanzaaas! 😆", "¡Soy un cohete! 🛸").random(), Mood.EXCITED)
            var last = android.os.SystemClock.uptimeMillis(); var bounces = 0
            val deadline = last + 8000
            while (last < deadline) {
                delay(16)
                val now = android.os.SystemClock.uptimeMillis(); val dt = ((now - last) / 1000f).coerceAtMost(0.05f); last = now
                vy += dp(2200) * dt
                var x = petParams.x + vx * dt; var y = petParams.y + vy * dt
                if (x < 0f) { x = 0f; vx = -vx * 0.6f; bounces++ }
                if (x > (screenW - petW).toFloat()) { x = (screenW - petW).toFloat(); vx = -vx * 0.6f; bounces++ }
                if (y < -dp(20).toFloat()) { y = -dp(20).toFloat(); vy = -vy * 0.5f }
                if (y >= groundY) { y = groundY.toFloat(); if (kotlin.math.abs(vy) > dp(500)) { vy = -vy * 0.45f; vx *= 0.7f; bounces++ } else { petParams.x = x.toInt(); petParams.y = groundY; break } }
                rotationDeg = (rotationDeg + vx * dt * 0.4f) % 360f
                petParams.x = x.toInt(); petParams.y = y.toInt(); update()
            }
            petParams.y = groundY; rotationDeg = 0f; update()
            mood = Mood.DIZZY; say(if (bounces >= 3) "¡$bounces rebotes! Estoy mareadísimo 😵‍💫" else "¡Otra vez, otra vez! 🤩", Mood.DIZZY)
            delay(1500); mood = Mood.HAPPY
        }
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var watchStart = 0L
    private var warnedLong = false
    private var lastNotifLook = 0L

    private val unlockReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_USER_PRESENT && !dragging && busy?.isActive != true)
                say(listOf("¡Hola de nuevo! 👋", "¡Has vuelto! Te estaba esperando 🦎", "¡Buenas! ¿Qué hacemos? 😄").random(), Mood.EXCITED)
        }
    }

    private fun lookAtNotification(pkg: String) {
        val now = System.currentTimeMillis()
        if (now - lastNotifLook < 60_000 || dragging || busy?.isActive == true || visitUntil == -1L) return
        lastNotifLook = now
        val label = Explorer.label(this, pkg)
        action { facingRight = false; tween(250) { rotationDeg = -12f * it }; say("👀 ¡Te ha llegado algo de $label!", Mood.CURIOUS); delay(1500); tween(250) { rotationDeg = -12f * (1 - it) } }
    }

    /** Baile cuando suena música. */
    private fun dance() = action {
        repeat(4) { k -> tween(260) { t -> rotationDeg = kotlin.math.sin(t * 6.283f) * 14f; petParams.y = (groundY - dp(18) * kotlin.math.sin(t * 3.1416f)).toInt(); update() } ; facingRight = k % 2 == 0 }
        rotationDeg = 0f; petParams.y = groundY; update()
        if (Random.nextInt(3) == 0) say(listOf("🎶 ¡Este ritmo me encanta!", "💃 *mueve las branquias*", "🎵 la-la-lá").random(), Mood.EXCITED)
    }

    /** Columpio colgado de un hilo desde arriba. */
    private fun swing() = action {
        val x = rnd(dp(30), screenW - petW - dp(30))
        walking = true; moveTo(x, groundY); walking = false
        thread = 1f; say("¡Al columpio! 🎠", Mood.EXCITED)
        moveTo(x, (screenH * 0.28f).toInt(), 120, easeOut)
        repeat(4) { tween(700) { t -> rotationDeg = kotlin.math.sin(t * 6.283f) * 22f; petParams.x = (x + kotlin.math.sin(t * 6.283f) * dp(30)).toInt(); update() } }
        rotationDeg = 0f; thread = 0f
        say("¡Me tiroooo! 😆", Mood.EXCITED); fall()
    }

    /** Visita de un amigo ajolote: llega, pasean juntos un rato y se va. */
    private fun friendVisit() = action {
        val fw = (petW * 0.8f).toInt(); val fh = (petH * 0.8f).toInt()
        val fromLeft = petParams.x > screenW / 2
        val fp = params(fw, fh).apply { x = if (fromLeft) -fw else screenW; y = groundY + petH - fh }
        val names = listOf("Pipo", "Lola", "Burbu", "Toto")
        val friend = Look(name = names.random(), color = listOf(0xFF8FB8FF, 0xFFFFD27F, 0xFF7ED957, 0xFFB18CFF).random(), ears = 5, accessory = listOf(0, 1, 6, 9).random(), portalGun = false)
        var fWalk by androidx.compose.runtime.mutableStateOf(true)
        var fRight by androidx.compose.runtime.mutableStateOf(fromLeft)
        val v = compose {
            Creature(look = friend, mood = Mood.HAPPY, level = 2, walking = fWalk,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (fRight) -1f else 1f })
        }
        if (!addTemp(v, fp)) return@action
        fun moveFriend(x: Int) { fp.x = x; runCatching { wm.updateViewLayout(v, fp) } }
        try {
            say("¡Mira! ¡Ha venido mi amigo ${friend.name}! 🦎🦎", Mood.EXCITED)
            val meet = if (fromLeft) petParams.x - fw + dp(10) else petParams.x + petW - dp(10)
            val x0 = fp.x
            tween(1800) { t -> moveFriend((x0 + (meet - x0) * t).toInt()) }
            fWalk = false; say(listOf("¡Hola, ${friend.name}! 👋", "¡Qué alegría verte! 💖").random(), Mood.LOVE); delay(1500)
            repeat(3) {
                val tx = rnd(dp(20) + fw, screenW - petW - dp(20))
                val sx = petParams.x; val fsx = fp.x; val off = fp.x - petParams.x
                facingRight = tx > sx; fRight = tx > sx; walking = true; fWalk = true
                tween(1600) { t -> petParams.x = (sx + (tx - sx) * t).toInt(); update(); moveFriend((fsx + (tx + off - fsx) * t).toInt()) }
                walking = false; fWalk = false; delay(700)
            }
            say("¡Adiós, ${friend.name}! ¡Vuelve pronto! 👋", Mood.HAPPY)
            fRight = !fromLeft; fWalk = true
            val fx0 = fp.x; val out = if (fromLeft) -fw else screenW
            tween(2000) { t -> moveFriend((fx0 + (out - fx0) * t).toInt()) }
        } finally { removeTemp(v) }
    }

    /** Pesca: lanza una caña desde arriba y saca algo (o nada). */
    private fun fishing() = action {
        say("🎣 ¡Voy a pescar!", Mood.EXCITED)
        val w = dp(60); val h = dp(60)
        var line by mutableFloatStateOf(0f)
        val hx = petParams.x + petW / 2 - w / 2
        val p = params(w, screenH).apply { x = hx; y = 0 }
        val catchE = listOf("🐟", "🐠", "👢", "🪱", "⭐", "🦀", "").random()
        var shown by androidx.compose.runtime.mutableStateOf("")
        val v = compose {
            Canvas(Modifier.fillMaxSize()) {
                val endY = (groundY - dp(30)).toFloat() * line
                drawLine(Color.White.copy(alpha = 0.85f), Offset(size.width / 2, 0f), Offset(size.width / 2, endY), 2f)
                drawArc(Color(0xFFB0BEC5), 0f, 180f, false, Offset(size.width / 2 - 8f, endY - 4f), androidx.compose.ui.geometry.Size(16f, 16f), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (shown.isNotEmpty()) Text(shown, fontSize = 30.sp, modifier = Modifier.graphicsLayer { translationY = (groundY - dp(30)).toFloat() * line })
            }
        }
        if (!addTemp(v, p)) return@action
        try {
            tween(1200, easeOut) { line = it }
            delay(Random.nextLong(1200, 2600)); say("¡Ha picado algo! 😮", Mood.CURIOUS)
            shown = catchE
            tween(900) { line = 1 - it * 0.95f }
            say(when (catchE) { "👢" -> "¡Una bota! 😂 Esto no se come"; "" -> "Nada… ¡el pez era más listo que yo! 😅"; "⭐" -> "¡Una estrella de mar! ⭐ La devuelvo al agua"
                else -> "¡He pescado $catchE! Y lo devuelvo al agua, que somos amigos 💙" }, Mood.EXCITED)
            delay(1500)
        } finally { removeTemp(v) }
    }

    /** Fiesta de galletas: varias a la vez. */
    private fun snackParty() = action(needsGround = false) {
        say("🎉 ¡FIESTA DE GALLETAS! ¡Atrápalas todas!", Mood.EXCITED)
        (0 until 5).map { k -> launch { delay(k * 300L); partySnack() } }.joinAll()
    }

    private suspend fun partySnack() {
        val size = dp(54)
        val p = params(size, size).apply { x = rnd(dp(16), screenW - size - dp(16)); y = rnd(dp(120), groundY) }
        var eaten = false
        val emoji = listOf("🍪", "🍩", "🧁", "🍓", "🍬").random()
        val v = compose { Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { eaten = true } }, contentAlignment = Alignment.Center) { Text(emoji, fontSize = 32.sp) } }
        if (!addTemp(v, p)) return
        try {
            val end = System.currentTimeMillis() + 8000
            while (!eaten && System.currentTimeMillis() < end) delay(50)
            if (eaten) {
                val pr = prefs(this)
                pr.edit().putInt("coins", pr.getInt("coins", 0) + 1).putInt("xp", pr.getInt("xp", 0) + 1).putInt("snacks", pr.getInt("snacks", 0) + 1).apply()
                say(listOf("¡Ñam! 😋", "¡Una menos!", "¡Riquísima! 🎉").random(), Mood.EXCITED)
            }
        } finally { removeTemp(v) }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // al girar el móvil cambia el suelo: se recoloca y cae a su sitio
        if (petView != null) { petParams.x = petParams.x.coerceIn(0, maxOf(0, screenW - petW)); petParams.y = petParams.y.coerceAtMost(groundY); update(); fall() }
    }

    private var visitStart = 0L
    @Volatile private var tiltX = 0f
    private var lastSlide = 0L
    private val tiltListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) { tiltX = tiltX * 0.8f + e.values[0] * 0.2f }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
    }

    /** Se resbala hacia el lado que has bajado. */
    private fun slide(toLeft: Boolean) = action {
        say(listOf("¡Que me resbalooo! 😱", "¡Wiii, tobogán! 🛝", "¡Eh, no inclines tanto! 😵").random(), Mood.DIZZY)
        facingRight = !toLeft
        moveTo(if (toLeft) 0 else screenW - petW, groundY, 260, easeOut)
        delay(800)
    }

    private fun tap() {
        // si juegas con él durante una visita, se queda un poco más (hasta 4 min en total)
        if (visitUntil > 0L) visitUntil = minOf(visitUntil + 20_000, visitStart + 240_000)
        mood = Mood.EXCITED
        say(listOf("¡Jijiji! 🤭", "¡Cosquillas!", "¡Hola! 👋", "¿Me has llamado? 😄").random(), Mood.EXCITED)
        prefs(this).edit().putInt("pets", prefs(this).getInt("pets", 0) + 1).apply()
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun goHome() {
        // ¿le has mandado a casa nada más llegar de visita? lo apunta para molestar menos
        if (visitUntil > 0L && System.currentTimeMillis() - visitStart < 25_000) {
            val p = prefs(this); val dow = java.time.LocalDate.now().dayOfWeek.value
            p.edit().putInt("visitShort", p.getInt("visitShort", 0) + 1).putInt("visitNo-$dow", p.getInt("visitNo-$dow", 0) + 1).apply()
        }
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
        val p = params(size, size).apply { x = rnd(dp(16), screenW - size - dp(16)); y = rnd(dp(120), groundY) }
        val snack = listOf("🍪", "🍓", "🍩", "🧁", "🍎").random()
        snackParams = p
        snackView = compose {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { eatSnack() } }, contentAlignment = Alignment.Center) {
                Text(snack, fontSize = 34.sp)
            }
        }
        if (runCatching { wm.addView(snackView, p) }.isFailure) { snackView = null; snackParams = null; return }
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
                .putInt("coins", prefs(this).getInt("coins", 0) + 1)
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
            .setContentText("Toca galletas para darle de comer. Doble toque: voltereta. Mantén pulsado a ${look.name} para guardarlo.")
            .setContentIntent(open).setOngoing(true)
            .addAction(0, "Ven aquí", PendingIntent.getService(this, 3, Intent(this, OverlayService::class.java).setAction(ACTION_COME), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Guardar a ${look.name}", stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.nubo.pet.STOP_OVERLAY"
        const val ACTION_VISIT = "com.nubo.pet.VISIT"
        const val ACTION_COME = "com.nubo.pet.COME"
        fun prefs(c: Context) = c.getSharedPreferences("overlay", Context.MODE_PRIVATE)
        /** Aviso de notificación nueva (lo pone el servicio mientras Nubo pasea). */
        @Volatile var onNotification: ((String) -> Unit)? = null
    }
}
