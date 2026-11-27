package com.nubo.pet

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import androidx.compose.ui.graphics.asImageBitmap
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

class PetViewModel(app: Application) : AndroidViewModel(app) {
    private val mem = Memory(File(app.filesDir, "nubo.json")).apply { load() }
    private val llm = LocalLlm(app)
    private val claude = ClaudeHelper(app).apply {
        apiKey = KeyCrypt.decrypt(mem.claudeKey)
        if (mem.claudeKey.isNotBlank() && !mem.claudeKey.startsWith("enc1:")) mem.claudeKey = KeyCrypt.encrypt(mem.claudeKey)   // migra claves antiguas
    }
    private val knowledge = loadKnowledge(app)
    private val brain = Brain(mem, llm, knowledge)
    val sensors = SensorHub(app)
    val tracker = LocationTracker(app)
    private var voice: Voice? = null

    val messages = mutableStateListOf<ChatMsg>().apply { addAll(mem.chat.takeLast(80)) }
    val places = mutableStateListOf<Place>().apply { addAll(mem.places) }
    val achievements = mutableStateListOf<String>().apply { addAll(mem.achievements) }
    val trail: List<DoubleArray> get() = mem.trail
    var trailVersion by mutableIntStateOf(0); private set

    var look by mutableStateOf(mem.look); private set
    var xp by mutableIntStateOf(mem.xp); private set
    val level get() = levelFor(xp)
    var energy by mutableFloatStateOf(mem.energy); private set
    var happiness by mutableFloatStateOf(mem.happiness); private set
    var streak by mutableIntStateOf(mem.streak); private set
    var thinking by mutableStateOf(false); private set
    var typing by mutableStateOf(false)
    var target by mutableStateOf<Place?>(null)
    var llmReady by mutableStateOf(false); private set
    var llmBusy by mutableStateOf(false); private set
    /** Progreso de descarga del cerebro (0..1) o null si no se está descargando. */
    var brainDownload by mutableStateOf<Float?>(null); private set
    val brainName get() = llm.modelName
    var voiceOn by mutableStateOf(mem.voice); private set
    var claudeOn by mutableStateOf(claude.configured); private set
    var overlayOn by mutableStateOf(false); private set
    var sleeping by mutableStateOf(false); private set
    var torchOn by mutableStateOf(false); private set
    var autoOverlay by mutableStateOf(mem.autoOverlay); private set
    var chatty by mutableIntStateOf(mem.chatty); private set
    var theme by mutableIntStateOf(mem.theme); private set
    var wander by mutableStateOf(mem.wander); private set
    var voicePreset by mutableIntStateOf(mem.voicePreset); private set
    // ---- tanda 3: monedas y ajustes (guardados en los contadores de la memoria)
    var coins by mutableIntStateOf(mem.count("coins")); private set
    var chatFont by mutableIntStateOf(mem.counters["chatFont"] ?: 1); private set
    var reduceMotion by mutableStateOf(mem.count("reduceMotion") == 1); private set
    var noPressure by mutableStateOf(mem.count("noPressure") == 1); private set
    var voiceRate by mutableIntStateOf(mem.counters["voiceRate"] ?: 100); private set
    var voicePitch by mutableIntStateOf(mem.counters["voicePitch"] ?: 100); private set
    @Suppress("unused") private val tuneInit = run { Voice.rateMul = voiceRate / 100f; Voice.pitchMul = voicePitch / 100f }
    var petScale by mutableIntStateOf(mem.counters["petScale"] ?: 100); private set
    var petAlpha by mutableIntStateOf(mem.counters["petAlpha"] ?: 100); private set
    var vacation by mutableStateOf(NuboJob.prefs(app).getBoolean("vacation", false)); private set
    var voiceShort by mutableStateOf(mem.count("voiceShort") == 1); private set
    var homeScale by mutableIntStateOf(mem.counters["homeScale"] ?: 100); private set
    var continuousVoice by mutableStateOf(mem.count("contVoice") == 1); private set
    var fxVolume by mutableIntStateOf(mem.counters["fxVol"] ?: 60); private set
    var sceneAmbient by mutableStateOf(mem.count("sceneAmbient") == 1); private set
    var photoStamp by mutableIntStateOf(0); private set
    var leftHanded by mutableStateOf(mem.count("leftHanded") == 1); private set
    val gardenFlowers: Int get() { memVersion; return mem.count("garden") }
    @Suppress("unused") private val fxInit = run { SoundFx.volume = fxVolume / 100f }
    // ---- tanda 9: cuidados
    /** Suciedad 0..100: sube con el tiempo y al explorar; el baño la quita. */
    var dirt by mutableFloatStateOf((mem.counters["dirt"] ?: 0).toFloat()); private set
    /** Resfriado leve: aparece si está muy descuidado y se cura con mimos o jarabe. */
    var sick by mutableStateOf(mem.count("sick") == 1); private set
    /** En forma 0..100: sube jugando a la pelota y bailando. */
    var fitness by mutableFloatStateOf((mem.counters["fitness"] ?: 60).toFloat()); private set
    // ---- horario de sueño
    var bedMin by mutableIntStateOf(mem.bedMin); private set
    var wakeMin by mutableIntStateOf(mem.wakeMin); private set
    var useAlarms by mutableStateOf(mem.useAlarms); private set
    var sleepOn by mutableStateOf(mem.sleepOn); private set
    /** Dormido por horario (de noche). Distinto de una siesta. */
    var nightSleep by mutableStateOf(mem.sleepUntil > System.currentTimeMillis()); private set
    var sleepUntil by mutableStateOf(mem.sleepUntil); private set
    private var wokenUntil = 0L
    private var lastSleepyMsg = 0L
    private var annoyTaps = 0
    var voiceName by mutableStateOf(mem.voiceName); private set
    /** Cambia cuando cambia lo aprendido, para refrescar la pestaña «Saber». */
    var memVersion by mutableIntStateOf(0); private set
    private var autoStarted = false
    private var reaction by mutableStateOf<Mood?>(null)
    private var reactionJob: Job? = null

    val events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val fx = MutableSharedFlow<Fx>(extraBufferCapacity = 8)
    val factsCount get() = mem.facts.size
    val objectsCount get() = mem.objects.size
    val knowledgeCount get() = knowledge.size
    val encyclopedia: List<KnowEntry> get() = knowledge
    val gamesPlayed get() = mem.count("games")
    val gamesWon get() = mem.count("wins")
    fun facts(): List<Pair<String, Fact>> { memVersion; return mem.facts.entries.map { it.key to it.value }.reversed() }
    fun objects(): List<Pair<String, String>> { memVersion; return mem.objects.entries.map { it.key to it.value }.reversed() }
    fun likes(): List<String> { memVersion; return mem.likes.toList() }
    fun forgetFact(key: String) { mem.facts.remove(key); memVersion++; save() }
    fun forgetObject(key: String) { mem.objects.remove(key); memVersion++; save() }
    fun forgetLike(l: String) { mem.likes.remove(l); memVersion++; save() }
    val lastPetMessage get() = messages.lastOrNull { it.fromPet }?.text

    private var foreground = false
    private var mapVisible = false
    private var lastInteraction = System.currentTimeMillis()
    private var lastPetTalk = 0L
    private val saveLock = Mutex()

    /** Estado de ánimo visible: reacción momentánea > lo que pasa ahora > necesidades. */
    val mood: Mood
        get() = reaction ?: when {
            sleeping || nightSleep -> Mood.SLEEPY
            thinking || typing -> Mood.CURIOUS
            sensors.dark || sensors.covered -> Mood.SLEEPY
            energy < 25 -> Mood.HUNGRY
            happiness < 30 -> Mood.SAD
            happiness > 85 -> Mood.LOVE
            happiness > 70 -> Mood.HAPPY
            else -> Mood.NEUTRAL
        }

    init {
        // Como un Tamagotchi: el tiempo pasa aunque la app esté cerrada
        val hours = (System.currentTimeMillis() - mem.lastSeen) / 3_600_000f
        energy = (energy - hours * 3f).coerceIn(5f, 100f)
        happiness = (happiness - hours * 2f).coerceIn(10f, 100f)
        when {
            messages.isEmpty() -> say("¡Hola! Soy ${look.name}, un ajolote 🦎 Acabo de nacer en tu móvil y quiero aprenderlo TODO. ¿Cómo te llamas? (Escribe «me llamo …»)", Mood.EXCITED)
            hours > 12 -> say("¡Has vuelto! 🥺 Han pasado ${hours.toInt()} horas… te eché de menos.", Mood.SAD)
            hours > 1 -> say(listOf("¡Hola de nuevo! 👋", "¡Bienvenido de vuelta! ✨", "¡Por fin! Me aburría 😴").random(), Mood.HAPPY)
        }
        checkStreak()
        if (nightSleep) messages += ChatMsg(true, "😴 Zzz… (estoy durmiendo hasta las ${hhmm(sleepUntil)})")
        else updateSleep(announce = false)
        brain.askClaude = { q, c -> claude.ask(q, c, look.name) }
        OverlayService.prefs(app).edit().putBoolean("reactVideos", mem.reactVideos).apply()
        syncExplorer()
        NuboJob.schedule(app)
        tracker.onUpdate = ::onLocation
        viewModelScope.launch { if (llm.modelFile.exists()) { llmBusy = true; llmReady = llm.load(); llmBusy = false } }
        if (llm.downloadId >= 0) watchDownload()
        viewModelScope.launch {
            sensors.shakes.collect {
                react(Mood.DIZZY, 2500)
                if (mem.inc("shakes") == 10) unlock("shake")
                talkMaybe(listOf("¡Uuuuh! ¡Que me mareooo! 😵‍💫", "¡Terremotooo! 🌪️", "Vale, vale, ¡ya estoy despierto! 😵").random())
                if (!quiet) events.tryEmit(UiEvent.Haptic(true))
            }
        }
        viewModelScope.launch {
            snapshotFlow { sensors.dark }.drop(1).collect { d ->
                if (d) talkMaybe("Uy, qué oscuro… 🥱 me entra sueñito") else { sleeping = false; talkMaybe("¡Luz! ¡Buenos días! ☀️") }
            }
        }
        viewModelScope.launch { snapshotFlow { sensors.covered }.drop(1).collect { if (it) talkMaybe("¿Eh? ¿Quién ha apagado la luz? 🙈") } }
        viewModelScope.launch { tick() }
    }

    // ---------------- chat ----------------
    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || thinking) return
        messages += ChatMsg(false, clean)
        typing = false; sleeping = false
        if (nightSleep) {
            val now = System.currentTimeMillis()
            if (now - lastSleepyMsg > 90_000) {
                lastSleepyMsg = now
                say("😴 Zzz… mmm… es mi hora de dormir (hasta las ${hhmm(sleepUntil)}). Si es importante, insiste y me despierto…", Mood.SLEEPY)
                fx.tryEmit(Fx.ZZZ); save(); return
            }
            wakeUp(grumpy = true)
        }
        lastInteraction = System.currentTimeMillis()
        // 🔎 buscar en el chat (lo hace la app, que tiene todo el historial)
        Regex("^busca(?:r)? en (?:el|nuestro|mi) chat (.+)$").find(norm(clean))?.let { m ->
            val q = m.groupValues[1].trim()
            val hits = messages.dropLast(1).filter { norm(it.text).contains(q) }.takeLast(5)
            val f = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es", "ES"))
            say(if (hits.isEmpty()) "🔎 No encuentro «$q» en nuestro chat." else "🔎 He encontrado ${hits.size}:\n" +
                hits.joinToString("\n") { "• [${f.format(java.util.Date(it.time))}] ${if (it.fromPet) look.name else "Tú"}: ${it.text.take(90)}" }, Mood.CURIOUS)
            save(); return
        }
        val hour = LocalTime.now().hour
        if (hour in 0..4) unlock("night")
        learnActiveHour(hour)
        viewModelScope.launch {
            thinking = true
            val r = brain.respond(clean, ctx())
            thinking = false
            happiness = (happiness + 2f).coerceAtMost(100f)
            say(r.text, r.mood)
            if (r.text.startsWith("📖 Capítulo") && !quiet) { SoundFx.bubble(); SoundFx.squeak() }   // cuento con efectos
            r.fx?.let { fx.tryEmit(it) }
            gainXp(r.xp)
            r.action?.let { handle(it) }
            checkAchievements()
            memVersion++
            save()
        }
    }

    fun quick(text: String) = send(text)

    private fun say(text: String, mood: Mood) {
        messages += ChatMsg(true, text)
        if (messages.size > 120) messages.removeRange(0, 40)
        react(mood, 3500)
        if (voiceOn && foreground && !quiet && !sensors.faceDown) {   // boca abajo = silencio
            val h = LocalTime.now().hour
            val spoken = if (voiceShort && text.length > 140) text.split(Regex("(?<=[.!?…])\\s+")).first() else text
            val name = mem.userName; val pron = brain.pronunciation()
            val said = if (name != null && pron != null) spoken.replace(name, pron) else spoken
            val outfitPitch = when (look.outfit) { 4 -> 0.85f; 7 -> 0.9f; 9 -> 0.8f; 3 -> 1.15f; else -> 1f }   // astronauta, mago y dinosaurio más graves; saltarín más agudo
            voice?.say(said, whisper = h >= 22 || h < 8, extraPitch = outfitPitch)   // de noche, en susurros
        }
    }

    private fun talkMaybe(text: String) {
        val now = System.currentTimeMillis()
        if (!foreground || quiet || now - lastPetTalk < 8000) return
        lastPetTalk = now
        messages += ChatMsg(true, text)
    }

    private fun react(m: Mood, ms: Long) {
        reaction = m
        reactionJob?.cancel()
        reactionJob = viewModelScope.launch { delay(ms); reaction = null }
    }

    private fun gainXp(n: Int) {
        if (n <= 0) return
        val before = level
        xp += n; mem.xp = xp
        addCoins((n + 1) / 2)
        if (level > before) {
            val all = Unlocks.accessories + Unlocks.eyes + Unlocks.ears + Unlocks.patterns + Unlocks.scenes
            val unlocked = all.filter { it.second == level }.map { it.first }
            val extra = if (unlocked.isNotEmpty()) "\nDesbloqueado en «Estilo»: ${unlocked.joinToString()} ✨" else ""
            val evo = when (level) { 3 -> "\n¡He crecido! 🌱"; 6 -> "\n¡He evolucionado! Mira qué brillo ✨"; else -> "" }
            say("¡¡SUBO A NIVEL $level!! 🎉$evo$extra", Mood.EXCITED)
            fx.tryEmit(Fx.CONFETTI)
            events.tryEmit(UiEvent.Haptic(true))
            if (level >= 5) unlock("lvl5"); if (level >= 10) unlock("lvl10")
        }
    }

    // ---------------- logros y rachas ----------------
    private fun unlock(id: String) {
        if (id in mem.achievements) return
        val a = Achievements.all.firstOrNull { it.first == id } ?: return
        if (foreground && !quiet) SoundFx.fanfare()
        mem.achievements += id; achievements += id
        messages += ChatMsg(true, "🏆 ¡Logro desbloqueado: «${a.second}»! ${a.third}.")
        fx.tryEmit(Fx.STARS)
        xp += 10; mem.xp = xp
    }

    private fun checkAchievements() {
        val f = mem.facts.size
        if (f >= 1) unlock("first_fact"); if (f >= 10) unlock("ten_facts"); if (f >= 50) unlock("fifty_facts")
        if (mem.userName != null) unlock("name")
        if (mem.places.isNotEmpty()) unlock("first_place")
        if (mem.places.size >= 5) unlock("places5"); if (mem.places.size >= 15) unlock("places15")
        if (mem.trail.size >= 300) unlock("explorer")
        if (mem.count("games") >= 10) unlock("gamer"); if (mem.count("wins") >= 5) unlock("winner")
        if (mem.count("feeds") >= 10) unlock("feed10"); if (mem.count("pets") >= 50) unlock("pet50")
        if (mem.count("diary") >= 5) unlock("diary")
        if (mem.count("claude") >= 1) unlock("claude"); if (mem.count("encyclopedia") >= 20) unlock("curious")
        if (mem.count("snacks") >= 10) unlock("snacks")
        if (llmReady) unlock("brain")
        if (mem.count("taught") >= 10) unlock("teacher")
    }

    private fun checkStreak() {
        val today = LocalDate.now().toEpochDay()
        if (mem.lastDay == today) return
        mem.streak = if (mem.lastDay == today - 1) mem.streak + 1 else 1
        mem.lastDay = today; streak = mem.streak
        if (mem.streak > 1) {
            messages += ChatMsg(true, "🔥 ¡Llevamos ${mem.streak} días seguidos juntos! +${mem.streak.coerceAtMost(10) * 2} XP")
            gainXp(mem.streak.coerceAtMost(10) * 2)
        }
        if (mem.streak >= 3) unlock("streak3"); if (mem.streak >= 7) unlock("streak7")
        // 🥚 huevo misterioso: a los 7 días seguidos eclosiona
        if (mem.streak >= 7 && mem.count("eggHatched") == 0) {
            mem.counters["eggHatched"] = 1; addCoins(50)
            messages += ChatMsg(true, "🥚✨ ¡El huevo misterioso ha eclosionado tras 7 días seguidos! Dentro había 50 burbujas y… ¡un brillo dorado! Me pinto de oro (puedes cambiarlo en Estilo) 🌟")
            updateLook(look.copy(color = 0xFFFFD54F)); fx.tryEmit(Fx.CONFETTI)
        }
        // 🎂 «cumplemés» de Nubo: cada 30 días desde que os conocisteis
        val first = mem.count("firstDay")
        if (first > 0 && (today - first) > 0 && (today - first) % 30 == 0L) {
            val months = ((today - first) / 30).toInt()
            messages += ChatMsg(true, "🎂🎉 ¡Hoy cumplo $months ${if (months == 1) "mes" else "meses"} contigo! ¡Fiesta de burbujas! 🫧 +20 burbujas")
            addCoins(20); fx.tryEmit(Fx.CONFETTI)
        }
    }

    // ---------------- acciones del cerebro ----------------
    private suspend fun handle(a: PetAction) {
        val ctx = getApplication<Application>()
        when (a) {
            is PetAction.SavePlace -> {
                val l = tracker.current
                if (l == null) { say("Aún no tengo señal GPS 🛰️ Activa la ubicación (y dame permiso) y vuelve a pedírmelo.", Mood.SAD); return }
                val p = Place(a.name, l.latitude, l.longitude)
                places.removeAll { norm(it.name) == norm(a.name) }; places += p
                mem.places.removeAll { norm(it.name) == norm(a.name) }; mem.places += p
                say("📍 «${a.name}» guardado en mi mapa (precisión ±${l.accuracy.toInt()} m).", Mood.HAPPY)
            }
            is PetAction.GuideTo -> { target = a.place; events.emit(UiEvent.OpenTab(1)) }
            is PetAction.MapsSearch -> {
                val l = tracker.current
                val base = if (l != null) "geo:${l.latitude},${l.longitude}" else "geo:0,0"
                events.emit(UiEvent.OpenUri("$base?q=${Uri.encode(a.query)}"))
            }
            is PetAction.MapsNavigate -> events.emit(UiEvent.OpenUri("google.navigation:q=${Uri.encode(a.query)}&mode=w", MAPS_PKG))
            is PetAction.Rename -> updateLook(look.copy(name = a.name))
            is PetAction.Timer -> { events.emit(UiEvent.Timer(a.seconds, a.label)); Tools.countdownNotification(ctx, a.seconds, a.label) }
            is PetAction.Alarm -> events.emit(UiEvent.Alarm(a.hour, a.minute, a.label))
            is PetAction.Remind -> {
                Tools.remind(ctx, a.minutes, a.text, look.name)
                events.emit(UiEvent.AskNotifications)
            }
            is PetAction.Torch -> {
                val ok = Tools.torch(ctx, a.on)
                torchOn = ok && a.on
                if (!ok) say("Mmm, tu móvil no me deja usar la linterna 🔦😢", Mood.SAD)
            }
            is PetAction.Open -> events.emit(UiEvent.OpenTab(a.tab))
            is PetAction.TorchSos -> viewModelScope.launch {
                // ··· ––– ··· tres veces
                val pattern = listOf(200L, 200L, 200L, 600L, 600L, 600L, 200L, 200L, 200L)
                repeat(3) {
                    for (d in pattern) { if (!Tools.torch(ctx, true)) { say("Tu móvil no me deja usar la linterna 🔦😢", Mood.SAD); return@launch }; delay(d); Tools.torch(ctx, false); delay(200) }
                    delay(1000)
                }
            }
            is PetAction.Storage -> {
                val st = android.os.StatFs(android.os.Environment.getDataDirectory().path)
                val free = st.availableBytes / 1_000_000_000.0; val total = st.totalBytes / 1_000_000_000.0
                say("💾 Tienes %.1f GB libres de %.0f GB (%d %% libre). %s".format(free, total, (free * 100 / total).toInt(),
                    if (free < 2) "¡Está casi lleno! Borra fotos o vídeos que no necesites 🧹" else "¡Hay sitio de sobra! 👍"), Mood.HAPPY)
            }
            is PetAction.OpenApp -> {
                val q = norm(a.name)
                val app = Explorer.launcherApps(ctx).maxByOrNull { (pkg, label) ->
                    val l = norm(label); when { l == q -> 3; l.startsWith(q) -> 2; l.contains(q) || q.contains(l) -> 1; else -> 0 }
                }?.takeIf { (_, label) -> norm(label).let { l -> l == q || l.startsWith(q) || l.contains(q) || q.contains(l) } }
                if (app == null) say("No encuentro ninguna app que se llame «${a.name}» 🤔", Mood.CURIOUS)
                else { skipLeave = true; Explorer.open(ctx, app.pkg) }
            }
            is PetAction.OpenSettings -> {
                val action = when (a.kind) {
                    "wifi" -> android.provider.Settings.ACTION_WIFI_SETTINGS; "bluetooth" -> android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
                    "display" -> android.provider.Settings.ACTION_DISPLAY_SETTINGS; "sound" -> android.provider.Settings.ACTION_SOUND_SETTINGS
                    "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY; "location" -> android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS
                    "data" -> android.provider.Settings.ACTION_DATA_ROAMING_SETTINGS; else -> android.provider.Settings.ACTION_SETTINGS
                }
                skipLeave = true
                runCatching { ctx.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
            is PetAction.Weather -> fetchWeather()
            is PetAction.Ambient -> if (a.kind == "stop") SoundFx.stopAmbient() else SoundFx.ambient(a.kind, a.minutes)
            is PetAction.Calendar -> readCalendar(a.dayOffset)
            is PetAction.CarMode -> { setVoice(a.on); changeContinuousVoice(a.on); changeVoiceShort(a.on) }
            is PetAction.ScreenTime -> {
                val ms = screenTimeToday()
                if (ms == null) { say("📱 Para saberlo necesito el permiso «Acceso a uso» (está en Estilo → Modo explorador).", Mood.CURIOUS) }
                else { val h = ms / 3_600_000; val m = ms / 60_000 % 60
                    say("📱 Hoy llevas ${if (h > 0) "$h h " else ""}$m min con el móvil. " + when { h >= 5 -> "Uf… ¿un descanso? Di «modo desconexión» 🌳"; h >= 3 -> "Ni mucho ni poco 😉"; else -> "¡Muy bien! 👍" }, Mood.HAPPY) }
            }
            is PetAction.ShareText -> {
                skipLeave = true
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a.text)
                runCatching { ctx.startActivity(Intent.createChooser(send, "Compartir").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            is PetAction.PasteNote -> {
                val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                val txt = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() }.getOrNull()?.trim()
                if (txt.isNullOrEmpty()) say("📋 El portapapeles está vacío (o Android no me deja leerlo).", Mood.CURIOUS)
                else { mem.notes += txt.take(300) to System.currentTimeMillis(); mem.inc("notesMade"); say("📋 Guardado en tus notas: «${txt.take(120)}»", Mood.HAPPY) }
            }
            is PetAction.RandomLook -> {
                val lvl = level
                fun pickIdx(l: List<Pair<String, Int>>) = l.indices.filter { l[it].second <= lvl }.random()
                updateLook(look.copy(accessory = pickIdx(Unlocks.accessories), outfit = pickIdx(Unlocks.outfits)))
                say("✨ ¿Qué tal estoy? Hoy voy de ${Unlocks.outfits[look.outfit].first.ifBlank { "calle" }} con ${Unlocks.accessories[look.accessory].first.lowercase()} 😎", Mood.EXCITED)
            }
            is PetAction.PlayMusic -> {
                skipLeave = true
                val i = Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(android.app.SearchManager.QUERY, a.query)
                    .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(i) }.onFailure {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(a.query))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            is PetAction.Schedule -> {
                a.bedMin?.let { bedMin = it; mem.bedMin = it }
                a.wakeMin?.let { wakeMin = it; mem.wakeMin = it }
                save()
            }
            PetAction.Feed -> feed()
            PetAction.Sleep -> { sleeping = true; energy = (energy + 10f).coerceAtMost(100f) }
        }
    }

    // ---------------- cuidados y gestos ----------------
    fun feed() {
        if (energy > 95) { say("Estoy llenísimo… 🫃 no me cabe ni una miga", Mood.SLEEPY); return }
        energy = (energy + 25f).coerceAtMost(100f); happiness = (happiness + 5f).coerceAtMost(100f)
        mem.energy = energy; mem.happiness = happiness
        mem.inc("feeds"); react(Mood.EXCITED, 2000); fx.tryEmit(Fx.FOOD)
        gainXp(2); checkAchievements()
    }

    /** Comida favorita secreta y comida que no le gusta (se eligen al azar la primera vez). */
    private fun foodPrefs(): Pair<Int, Int> {
        if (mem.count("favFood") == 0) {
            val idx = Foods.all.indices.drop(1).shuffled()        // el gusanito ya es su favorito «oficial»
            mem.counters["favFood"] = idx[0] + 1; mem.counters["badFood"] = idx[1] + 1
        }
        return mem.count("favFood") - 1 to mem.count("badFood") - 1
    }
    val favFoodKnown get() = if (mem.count("favFound") == 1) Foods.all.getOrNull(mem.count("favFood") - 1) else null

    fun feedWith(f: Food) {
        if (level < f.level) return
        if (energy > 95) { say("Estoy llenísimo… 🫃 no me cabe ni una miga", Mood.SLEEPY); return }
        val (fav, bad) = foodPrefs(); val i = Foods.all.indexOf(f)
        val onTime = mealBonus()
        val joy = f.joy + when (i) { fav -> 10f; bad -> -8f; else -> 0f } + if (onTime) 5f else 0f
        care("wkFeeds")
        if (onTime) messages += ChatMsg(true, "🕐 ¡Comida a su hora! +5 💖")
        energy = (energy + f.energy).coerceIn(0f, 100f); happiness = (happiness + joy).coerceIn(0f, 100f)
        mem.energy = energy; mem.happiness = happiness
        mem.inc("feeds"); fx.tryEmit(Fx.FOOD); if (!quiet) SoundFx.munch()
        when {
            i == fav && mem.count("favFound") == 0 -> { mem.counters["favFound"] = 1; say("¡¡${f.emoji}!! ¡Has descubierto mi comida favorita secreta! 😍 (+10 💖)", Mood.LOVE); fx.tryEmit(Fx.HEARTS); addCoins(10) }
            i == fav -> say("¡${f.name}! Mi favorito secreto 😍", Mood.LOVE)
            i == bad -> say("Puaj… ${f.emoji} no me gusta nada 😖 (pero gracias por intentarlo)", Mood.SAD)
            else -> say(f.reaction, if (f.joy < 0) Mood.SAD else Mood.EXCITED)
        }
        gainXp(2); checkAchievements(); save()
    }

    fun activity(id: String) {
        lastInteraction = System.currentTimeMillis()
        when (id) {
            "comb" -> { happiness = (happiness + 8f).coerceAtMost(100f); fx.tryEmit(Fx.HEARTS); care("wkPets")
                say(listOf("💇 ¡Peinado de branquias! Ahora soy el ajolote más guapo del lago ✨", "Mmm, cosquillitas en las branquias 🥰").random(), Mood.LOVE) }
            "bath" -> { happiness = (happiness + 10f).coerceAtMost(100f); fx.tryEmit(Fx.BUBBLES); updateDirt(0f); care("wkBaths"); fx.tryEmit(Fx.RAINBOW); if (!quiet) repeat(3) { SoundFx.bubble() }
                say(listOf("¡Splash! 🫧 Los ajolotes vivimos en el agua, ¡esto es el paraíso!", "Burbujitas… 🛁 qué gustito", "¡Glu glu glu! 🫧").random(), Mood.LOVE) }
            "nap" -> { sleeping = true; energy = (energy + 15f).coerceAtMost(100f); fx.tryEmit(Fx.ZZZ); say("Una siestecita… 😴 Tócame para despertarme.", Mood.SLEEPY) }
            "ball" -> { mem.inc("games"); fx.tryEmit(Fx.STARS); react(Mood.EXCITED, 2500); updateFitness(fitness + 15f); updateDirt(dirt + 5f); care("wkPlays")
                say(listOf("⚽ ¡Golazo! ¿Has visto eso?", "⚽ ¡La paré con la cola!", "⚽ Uy, se me escapó… ¡otra!").random(), Mood.EXCITED); gainXp(2) }
            "dance" -> { updateFitness(fitness + 10f); care("wkPlays"); fx.tryEmit(Fx.NOTES); fx.tryEmit(Fx.CONFETTI); say("💃 ¡Mira qué pasos de ajolote! Branquias arriba, cola abajo…", Mood.EXCITED); gainXp(1) }
            "breathe" -> { say("🧘 Respira conmigo: inspira 4 segundos… aguanta 4… suelta 4… espera 4. Repite 3 veces. Yo muevo las branquias al ritmo 🫧", Mood.LOVE) }
            "music" -> { fx.tryEmit(Fx.NOTES); say("🎵 La-la-lá… soy un ajolote y canto bajo el agua, glu-glu 🎶", Mood.HAPPY) }
        }
        energy = (energy - if (id == "ball" || id == "dance") 4f else 0f).coerceAtLeast(0f)
        checkAchievements(); save()
    }

    fun changeAutoOverlay(on: Boolean) {
        val ctx = getApplication<Application>()
        if (on && !Settings.canDrawOverlays(ctx)) { skipLeave = true; events.tryEmit(UiEvent.OpenUri("package:${ctx.packageName}", OVERLAY_SETTINGS)); return }
        autoOverlay = on; mem.autoOverlay = on; save()
    }
    fun changeVoice(preset: Int = voicePreset, name: String = voiceName) {
        voicePreset = preset; voiceName = name; mem.voicePreset = preset; mem.voiceName = name
        if (voice == null) voice = Voice(getApplication(), preset, name) else voice?.configure(preset, name)
        save()
    }
    fun voices(): List<Pair<String, String>> { if (voice == null) voice = Voice(getApplication(), voicePreset, voiceName); return voice?.spanishVoices().orEmpty() }
    fun testVoice() {
        if (voice == null) voice = Voice(getApplication(), voicePreset, voiceName)
        voice?.say(listOf("¡Hola! Soy ${look.name}, tu ajolote de bolsillo.", "¿Te gusta mi nueva voz? ¡A mí me encanta!", "Glu glu, ¡qué bien suena esto!").random())
    }
    val voiceReady get() = voice?.ready == true

    var reactVideos by mutableStateOf(mem.reactVideos); private set
    // ---- modo explorador
    var explorer by mutableStateOf(mem.explorer); private set
    var explorerMin by mutableIntStateOf(mem.explorerMin); private set
    val explorerApps = mutableStateListOf<String>().apply { addAll(mem.explorerApps) }
    val usageAccess get() = Explorer.hasUsageAccess(getApplication())
    fun launcherApps() = Explorer.launcherApps(getApplication())
    // Lee de «mem» (no de los estados): se llama desde init, antes de que existan las propiedades de más abajo
    private fun syncExplorer() {
        OverlayService.prefs(getApplication()).edit().putBoolean("explorer", mem.explorer).putInt("explorerMin", mem.explorerMin)
            .putString("explorerApps", mem.explorerApps.joinToString(",")).apply()
    }
    fun changeExplorer(v: Boolean) { explorer = v; mem.explorer = v; syncExplorer(); save() }
    fun changeExplorerMin(v: Int) { explorerMin = v; mem.explorerMin = v; syncExplorer(); save() }
    fun toggleExplorerApp(pkg: String) {
        if (pkg in explorerApps) explorerApps.remove(pkg) else explorerApps.add(pkg)
        mem.explorerApps.clear(); mem.explorerApps.addAll(explorerApps); syncExplorer(); save()
    }
    fun openUsageAccess() { internalNavigation(); events.tryEmit(UiEvent.OpenUri("", USAGE_ACCESS)) }
    val mediaAccess get() = MediaWatcher.hasAccess(getApplication())
    fun changeReactVideos(v: Boolean) {
        reactVideos = v; mem.reactVideos = v
        OverlayService.prefs(getApplication()).edit().putBoolean("reactVideos", v).apply(); save()
    }
    fun openMediaAccessSettings() {
        internalNavigation()
        events.tryEmit(UiEvent.OpenUri("", NOTIF_ACCESS))
    }
    fun watchedList(): List<Triple<String, String, Long>> { memVersion; return mem.watched.reversed() }
    fun forgetWatched() { mem.watched.clear(); memVersion++; save() }

    /** Ideas para hablar (se recalculan cuando cambia la conversación). */
    fun topics(): List<Topic> { memVersion; return brain.suggestTopics(ctx()) }

    fun changeChatty(v: Int) { chatty = v; mem.chatty = v; save() }
    fun changeTheme(v: Int) { theme = v; mem.theme = v; save() }

    // ---------------- tanda 3: monedas, tienda y ajustes ----------------
    fun addCoins(n: Int) { if (n == 0) return; coins = (coins + n).coerceAtLeast(0); mem.counters["coins"] = coins }

    /** Cariño hacia ti (0..1), según lo que le cuidas, le hablas y le enseñas. */
    val affection: Float get() = ((mem.count("pets") + mem.count("feeds") * 2 + mem.count("taught") * 3 + mem.count("games") * 2 + mem.streak * 10) / 600f).coerceIn(0f, 1f)

    data class ShopItem(val id: String, val emoji: String, val name: String, val price: Int, val desc: String)
    val shop = listOf(
        ShopItem("party", "🎉", "Fiesta sorpresa", 15, "+20 💖 y confeti"),
        ShopItem("spa", "🫧", "Baño de espuma", 20, "+30 💖"),
        ShopItem("feast", "🍱", "Banquete", 25, "+40 ⚡"),
        ShopItem("color", "🎨", "Color sorpresa", 40, "Le pinta de un color al azar"),
        ShopItem("potion", "⭐", "Poción de sabiduría", 60, "+15 XP"),
        ShopItem("syrup", "🍓", "Jarabe de fresa", 10, "Cura el resfriado"),
    )
    fun buy(item: ShopItem) {
        if (coins < item.price) { say("Me faltan ${item.price - coins} burbujas 🫧 ¡Juega y habla conmigo para ganar más!", Mood.SAD); return }
        addCoins(-item.price); mem.inc("bought")
        when (item.id) {
            "party" -> { happiness = (happiness + 20f).coerceAtMost(100f); fx.tryEmit(Fx.CONFETTI); say("¡¡FIESTAAA!! 🎉🥳 ¡Gracias!", Mood.EXCITED) }
            "spa" -> { happiness = (happiness + 30f).coerceAtMost(100f); fx.tryEmit(Fx.BUBBLES); say("Mmm… espuma de lujo 🫧🛁 Soy un ajolote de spa", Mood.LOVE) }
            "feast" -> { energy = (energy + 40f).coerceAtMost(100f); fx.tryEmit(Fx.FOOD); say("¡Un banquete! 🍱 Me como hasta el plato… ¡es broma!", Mood.EXCITED) }
            "color" -> { val c = Unlocks.colors.filter { it != look.color }.random(); updateLook(look.copy(color = c)); fx.tryEmit(Fx.STARS); say("🎨 ¡Tachán! ¿Qué tal mi nuevo color?", Mood.EXCITED) }
            "potion" -> { fx.tryEmit(Fx.STARS); say("⭐ Glu, glu… ¡me siento más listo!", Mood.EXCITED); gainXp(15) }
            "syrup" -> { updateSick(false); happiness = (happiness + 5f).coerceAtMost(100f); say(if (sick) "🍓 ¡Qué rico! Ya no estoy resfriado" else "🍓 ¡Mmm! Sabe a fresa… aunque no estaba malito 😜", Mood.HAPPY) }
        }
        mem.energy = energy; mem.happiness = happiness; save()
    }

    /** Contadores de cuidados de esta semana (para «¿cómo lo he cuidado esta semana?»). */
    private fun care(k: String) {
        val week = (LocalDate.now().toEpochDay() / 7).toInt()
        if (mem.count("wkStamp") != week) { mem.counters["wkStamp"] = week; listOf("wkFeeds", "wkPets", "wkBaths", "wkPlays").forEach { mem.counters.remove(it) } }
        mem.inc(k)
    }

    private fun updateDirt(v: Float) { dirt = v.coerceIn(0f, 100f); mem.counters["dirt"] = dirt.toInt() }
    private fun updateFitness(v: Float) { fitness = v.coerceIn(0f, 100f); mem.counters["fitness"] = fitness.toInt() }
    private fun updateSick(v: Boolean) { sick = v; mem.counters["sick"] = if (v) 1 else 0 }

    /** Comida a su hora (desayuno 8-10, comida 13-15, cena 20-22): da un extra. */
    private fun mealBonus(): Boolean {
        val h = LocalTime.now().hour
        val meal = when (h) { in 8..10 -> 1; in 13..15 -> 2; in 20..22 -> 3; else -> 0 }
        if (meal == 0) return false
        val key = LocalDate.now().toEpochDay().toInt() * 10 + meal
        if (mem.count("lastMeal") == key) return false
        mem.counters["lastMeal"] = key; return true
    }

    private fun setCounter(k: String, v: Int) { mem.counters[k] = v; save(); syncOverlay() }
    /** Premio de los minijuegos de la pestaña Jugar. */
    fun miniGameWon(name: String, score: Int) {
        mem.inc("games"); if (score > 0) mem.inc("wins")
        val best = mem.count("best_$name")
        if (score > best) mem.counters["best_$name"] = score
        addCoins(score.coerceIn(1, 30)); gainXp((score / 2).coerceIn(1, 15)); care("wkPlays")
        say("🎮 ¡$score puntos en $name!" + if (score > best) " ¡Nuevo récord! 🏆" else " (récord: $best)", Mood.EXCITED)
        fx.tryEmit(Fx.CONFETTI); checkAchievements(); save()
    }
    fun bestOf(name: String) = mem.count("best_$name")

    // ---------------- el tiempo (internet + ubicación) ----------------
    private fun fetchWeather() = viewModelScope.launch {
        val l = tracker.current
        if (l == null) { say("🛰️ Para saber el tiempo necesito tu ubicación: activa el GPS y dame permiso.", Mood.CURIOUS); return@launch }
        val res = withContext(Dispatchers.IO) {
            runCatching {
                val url = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=${"%.3f".format(java.util.Locale.US, l.latitude)}&longitude=${"%.3f".format(java.util.Locale.US, l.longitude)}" +
                    "&current=temperature_2m,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=1")
                val con = (url.openConnection() as java.net.HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
                try { org.json.JSONObject(con.inputStream.bufferedReader().readText()) } finally { con.disconnect() }
            }.getOrNull()
        }
        if (res == null) { say("📵 No he podido mirar el tiempo (¿hay internet?).", Mood.SAD); return@launch }
        val cur = res.optJSONObject("current"); val day = res.optJSONObject("daily")
        val temp = cur?.optDouble("temperature_2m") ?: Double.NaN
        val code = cur?.optInt("weather_code") ?: -1
        val max = day?.optJSONArray("temperature_2m_max")?.optDouble(0) ?: Double.NaN
        val min = day?.optJSONArray("temperature_2m_min")?.optDouble(0) ?: Double.NaN
        val rain = day?.optJSONArray("precipitation_probability_max")?.optInt(0) ?: -1
        val (emoji, desc) = when (code) {
            0 -> "☀️" to "despejado"; 1, 2 -> "🌤️" to "algo nuboso"; 3 -> "☁️" to "nublado"; 45, 48 -> "🌫️" to "con niebla"
            in 51..57 -> "🌦️" to "con llovizna"; in 61..67, in 80..82 -> "🌧️" to "lloviendo"; in 71..77, 85, 86 -> "❄️" to "nevando"; in 95..99 -> "⛈️" to "con tormenta"
            else -> "🌡️" to "raro"
        }
        mem.counters["wxCode"] = code; mem.counters["wxAt"] = (System.currentTimeMillis() / 60_000).toInt()
        // ❄️ primera nevada del invierno / 🔥 primer día de calor del verano
        val season = LocalDate.now().let { if (it.monthValue >= 7) it.year else it.year - 1 }
        if (code in 71..77 && mem.count("firstSnow") != season) { mem.counters["firstSnow"] = season; say("❄️❄️ ¡¡LA PRIMERA NEVADA DEL INVIERNO!! ¡Haz una bola por mí! ⛄", Mood.EXCITED); fx.tryEmit(Fx.CONFETTI) }
        if (!max.isNaN() && max >= 30 && mem.count("firstHeat") != LocalDate.now().year) { mem.counters["firstHeat"] = LocalDate.now().year; say("🔥 ¡Primer día de calor del año! Yo me quedo en el agua fresquita 🧊", Mood.EXCITED) }
        val tip = when { code in 61..67 || code in 80..82 || rain >= 60 -> "¡Coge paraguas! ☂️"; code in 71..77 -> "¡Abrígate mucho! 🧣"
            !max.isNaN() && max >= 30 -> "¡Bebe agua y busca sombra! 🥤"; !min.isNaN() && min <= 5 -> "Hace frío, ponte chaqueta 🧥"; else -> "¡Buen día para pasear! 🐾" }
        say("$emoji Ahora ${if (!temp.isNaN()) "${temp.toInt()} °C" else ""}, $desc." +
            (if (!max.isNaN()) " Hoy entre ${min.toInt()} y ${max.toInt()} °C" else "") + (if (rain >= 0) ", $rain % de lluvia." else ".") + " $tip", Mood.HAPPY)
    }
    /** ¿Está lloviendo según el último parte (de hace menos de 3 h)? Para el escenario. */
    val rainingNow: Boolean get() = (System.currentTimeMillis() / 60_000).toInt() - mem.count("wxAt") < 180 && mem.count("wxCode").let { it in 51..67 || it in 80..82 || it in 95..99 }

    fun changeLeftHanded(v: Boolean) { leftHanded = v; setCounter("leftHanded", if (v) 1 else 0) }

    // ---------------- mensajes fijados ----------------
    fun pinned(): List<String> { memVersion; return mem.lists["fijados"].orEmpty().toList() }
    fun togglePin(text: String) {
        val l = mem.list("fijados")
        if (text in l) l.remove(text) else { l += text.take(400); while (l.size > 8) l.removeAt(0) }
        memVersion++; save()
    }

    /** Tiempo de uso del móvil hoy (con el permiso «Acceso a uso»). */
    fun screenTimeToday(): Long? {
        val ctx = getApplication<Application>()
        if (!Explorer.hasUsageAccess(ctx)) return null
        val usm = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java) ?: return null
        val start = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return runCatching { usm.queryAndAggregateUsageStats(start, System.currentTimeMillis()).values.sumOf { it.totalTimeInForeground } }.getOrNull()
    }

    fun changeFxVolume(v: Int) { fxVolume = v; SoundFx.volume = v / 100f; setCounter("fxVol", v) }
    fun changeSceneAmbient(v: Boolean) { sceneAmbient = v; setCounter("sceneAmbient", if (v) 1 else 0); if (v) startSceneAmbient() else SoundFx.stopAmbient() }
    private fun startSceneAmbient() {
        if (!sceneAmbient || quiet) return
        SoundFx.ambient(when { rainingNow -> "lluvia"; look.scene in listOf(2, 6, 7, 9) -> "olas"; else -> "suave" }, 120)
    }

    /** Lee tus eventos del día del calendario del móvil (pide permiso la primera vez). */
    private fun readCalendar(off: Int) {
        val ctx = getApplication<Application>()
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            say("📅 Necesito permiso para leer tu calendario (solo lo leo, no cambio nada). Acéptalo y pregúntamelo otra vez.", Mood.CURIOUS)
            events.tryEmit(UiEvent.AskPermission(android.Manifest.permission.READ_CALENDAR)); return
        }
        val day = LocalDate.now().plusDays(off.toLong())
        val zone = java.time.ZoneId.systemDefault()
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli(); val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val uri = android.provider.CalendarContract.Instances.CONTENT_URI.buildUpon().also { android.content.ContentUris.appendId(it, start); android.content.ContentUris.appendId(it, end) }.build()
        val items = runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.CalendarContract.Instances.TITLE, android.provider.CalendarContract.Instances.BEGIN, android.provider.CalendarContract.Instances.ALL_DAY),
                null, null, android.provider.CalendarContract.Instances.BEGIN + " ASC")?.use { c ->
                val f = java.text.SimpleDateFormat("HH:mm", java.util.Locale("es", "ES"))
                buildList { while (c.moveToNext() && size < 10) add((if (c.getInt(2) == 1) "Todo el día" else f.format(java.util.Date(c.getLong(1)))) + " · " + (c.getString(0) ?: "(sin título)")) }
            }
        }.getOrNull().orEmpty()
        val d = if (off == 0) "hoy" else "mañana"
        say(if (items.isEmpty()) "📅 No tienes nada en el calendario para $d. ¡Día libre! 🎉" else "📅 Para $d tienes:\n" + items.joinToString("\n") { "• $it" }, Mood.HAPPY)
    }

    /** Foto de un objeto (para encontrarlo mejor): se guarda reducida dentro de la app. */
    private fun objFile(k: String) = File(getApplication<Application>().filesDir, "obj_${norm(k).hashCode().toUInt()}.jpg")
    fun objectPhoto(k: String): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
        objFile(k).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
    }.getOrNull()
    fun setObjectPhoto(k: String, uri: Uri) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val ok = withContext(Dispatchers.IO) { runCatching {
            val bmp = ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }) } ?: return@runCatching false
            objFile(k).outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }; true }.getOrDefault(false) }
        if (ok) { photoStamp++; say("📷 ¡Foto de «$k» guardada! Así sabrás exactamente cómo es y dónde estaba.", Mood.HAPPY) }
    }

    /** Foto propia de fondo: se reduce y se guarda dentro de la app. */
    fun setBackgroundPhoto(uri: Uri) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
                var sample = 1; while (maxOf(opts.outWidth, opts.outHeight) / sample > 1600) sample *= 2
                val bmp = ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@runCatching false
                java.io.File(ctx.filesDir, "fondo.jpg").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                true
            }.getOrDefault(false)
        }
        if (ok) { photoStamp++; updateLook(look.copy(scene = Unlocks.scenes.lastIndex)); say("📷 ¡Qué fondo más bonito! Ahora vivo en tu foto 🖼️", Mood.EXCITED) }
        else say("No he podido usar esa foto 😢", Mood.SAD)
    }

    fun changeContinuousVoice(v: Boolean) { continuousVoice = v; setCounter("contVoice", if (v) 1 else 0) }

    // ---------------- conjuntos guardados ----------------
    fun savedOutfits(): List<String> { memVersion; return mem.lists["conjuntos"].orEmpty().toList() }
    fun saveOutfit() {
        val l = mem.list("conjuntos"); if (l.size >= 12) { say("Ya tienes 12 conjuntos guardados: borra alguno primero 👗", Mood.CURIOUS); return }
        l += "Conjunto ${l.size + 1}|${look.color}|${look.eyes}|${look.accessory}|${look.ears}|${look.pattern}|${look.scene}|${look.outfit}"
        memVersion++; save(); say("👗 ¡Conjunto guardado! Lo tienes en Estilo para ponértelo cuando quieras.", Mood.EXCITED)
    }
    fun applyOutfit(e: String) {
        val p = e.split('|'); if (p.size < 8) return
        updateLook(look.copy(color = p[1].toLongOrNull() ?: look.color, eyes = p[2].toIntOrNull() ?: 0, accessory = p[3].toIntOrNull() ?: 0,
            ears = p[4].toIntOrNull() ?: 5, pattern = p[5].toIntOrNull() ?: 0, scene = p[6].toIntOrNull() ?: 0, outfit = p[7].toIntOrNull() ?: 0))
    }
    fun deleteOutfit(e: String) { mem.list("conjuntos").remove(e); memVersion++; save() }

    fun changeHomeScale(v: Int) { homeScale = v; setCounter("homeScale", v) }

    /** Comenta cuando enchufas el móvil (solo con la app abierta). */
    private val powerReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            if (i.action == Intent.ACTION_HEADSET_PLUG && i.getIntExtra("state", 0) == 1 && !isInitialStickyBroadcast)
                talkMaybe(listOf("🎧 ¡Auriculares puestos! ¿Qué escuchamos?", "🎧 Modo concierto privado activado 🎶").random())
            if (i.action == Intent.ACTION_POWER_CONNECTED) talkMaybe(listOf("🔌 ¡Ñam, energía! Gracias por enchufarme", "⚡ ¡Cargando pilas! Glu, glu", "🔋 Mmm, electricidad fresquita").random())
        }
    }
    private var powerRegistered = false

    fun changeVoiceShort(v: Boolean) { voiceShort = v; setCounter("voiceShort", if (v) 1 else 0) }
    fun openTab(i: Int) { events.tryEmit(UiEvent.OpenTab(i)) }
    fun isNewUser() = mem.count("taught") == 0 && mem.facts.isEmpty() && xp < 5

    /** Texto compartido desde otra app: se guarda como nota y, con la voz activada, se lee en voz alta. */
    fun sharedText(text: String) {
        val t = text.trim(); if (t.isEmpty()) return
        mem.notes += t.take(300) to System.currentTimeMillis(); mem.inc("notesMade")
        say("📥 ¡Guardado en tus notas lo que me has compartido! «${t.take(120)}${if (t.length > 120) "…" else ""}»", Mood.HAPPY)
        if (voiceOn) voice?.say(t.take(800))
        gainXp(2); save()
    }

    fun changeChatFont(v: Int) { chatFont = v; setCounter("chatFont", v) }
    fun changeReduceMotion(v: Boolean) { reduceMotion = v; setCounter("reduceMotion", if (v) 1 else 0) }
    fun changeNoPressure(v: Boolean) { noPressure = v; setCounter("noPressure", if (v) 1 else 0) }
    fun changeVoiceTune(rate: Int = voiceRate, pitch: Int = voicePitch) {
        voiceRate = rate; voicePitch = pitch; mem.counters["voiceRate"] = rate; mem.counters["voicePitch"] = pitch
        Voice.rateMul = rate / 100f; Voice.pitchMul = pitch / 100f; voice?.reapply(); save()
    }
    fun changePetScale(v: Int) { petScale = v; setCounter("petScale", v) }
    fun changePetAlpha(v: Int) { petAlpha = v; setCounter("petAlpha", v) }
    fun changeVacation(v: Boolean) { vacation = v; NuboJob.prefs(getApplication()).edit().putBoolean("vacation", v).apply() }

    /** Informe para enviar si algo falla: versión, móvil, permisos y el último error guardado. */
    fun diagnostics(): String {
        val ctx = getApplication<Application>()
        val crash = runCatching { java.io.File(ctx.filesDir, "ultimo_fallo.txt").takeIf { it.exists() }?.readText()?.take(3000) }.getOrNull()
        return "Informe de ${look.name} · Nubo ${BuildConfigLite.version(ctx)} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n" +
            "Superposición: ${Settings.canDrawOverlays(ctx)} · Acceso a notificaciones: ${MediaWatcher.hasAccess(ctx)} · Uso de apps: ${Explorer.hasUsageAccess(ctx)}\n" +
            "Nivel $level · XP $xp · cerebro local: $llmReady\n\n" + (crash?.let { "Último fallo:\n$it" } ?: "Sin fallos guardados ✅")
    }
    fun changeWander(v: Boolean) { wander = v; mem.wander = v; save() }

    /** Al minimizar la app: Nubo sale a pasear por la pantalla (si está activado y hay permiso). */
    // ================= autonomía =================
    var visits by mutableStateOf(NuboJob.prefs(app).getBoolean("visits", true)); private set
    var autoNotes by mutableStateOf(NuboJob.prefs(app).getBoolean("notes", true)); private set
    var visitMin by mutableIntStateOf(NuboJob.prefs(app).getInt("visitMin", 90)); private set
    fun changeVisits(v: Boolean) { visits = v; NuboJob.prefs(getApplication()).edit().putBoolean("visits", v).apply() }
    fun changeAutoNotes(v: Boolean) { autoNotes = v; NuboJob.prefs(getApplication()).edit().putBoolean("notes", v).apply() }
    fun changeVisitMin(v: Int) { visitMin = v; NuboJob.prefs(getApplication()).edit().putInt("visitMin", v).apply() }
    /** Horas a las que sueles hablar con Nubo (para que sus visitas lleguen cuando sueles estar con el móvil). */
    fun activeHours(): List<Int> = (0..23).filter { mem.count("h$it") > 0 }.sortedByDescending { mem.count("h$it") }.take(6).sorted()
    private fun learnActiveHour(h: Int) {
        mem.inc("h$h")
        NuboJob.prefs(getApplication()).edit().putString("activeHours", activeHours().joinToString(",")).apply()
    }
    fun visitNow() { NuboJob.startVisit(getApplication()) }

    // ================= horario de sueño =================
    /**
     * Modo silencio: si tú duermes (horario de noche) o el móvil está en «No molestar», Nubo no habla en voz alta,
     * no vibra, no comenta nada por su cuenta y no sale a la pantalla. Solo responde si le escribes tú.
     */
    val quiet: Boolean get() {
        if (nightSleep || (sleepOn && inBedWindow(minutesNow()))) return true
        val nm = getApplication<Application>().getSystemService(android.app.NotificationManager::class.java)
        return runCatching { nm.currentInterruptionFilter > android.app.NotificationManager.INTERRUPTION_FILTER_ALL }.getOrDefault(false)
    }

    private fun minutesNow(): Int { val t = LocalTime.now(); return t.hour * 60 + t.minute }

    private fun inBedWindow(m: Int): Boolean = if (bedMin > wakeMin) m >= bedMin || m < wakeMin else m in bedMin until wakeMin

    /** Próxima alarma del reloj del móvil (la que pones tú), si es en las próximas 16 h. */
    private fun nextUserAlarm(now: Long): Long? = runCatching {
        getApplication<Application>().getSystemService(android.app.AlarmManager::class.java).nextAlarmClock?.triggerTime
    }.getOrNull()?.takeIf { it > now && it - now < 16 * 3_600_000L }

    /** Cuándo se despierta: con tu alarma si la hay (y está activado), si no a la hora de siempre. */
    private fun computeWake(now: Long): Long {
        if (useAlarms) nextUserAlarm(now)?.let { return it }
        val z = java.time.ZoneId.systemDefault()
        var d = java.time.LocalDate.now().atTime(wakeMin / 60, wakeMin % 60)
        if (d.atZone(z).toInstant().toEpochMilli() <= now) d = d.plusDays(1)
        return d.atZone(z).toInstant().toEpochMilli()
    }

    private fun hhmm(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }

    private fun updateSleep(announce: Boolean) {
        val now = System.currentTimeMillis()
        if (nightSleep) {
            // si pusiste una alarma después de que se durmiera, se despierta con ella
            if (useAlarms) nextUserAlarm(now)?.let { if (it < sleepUntil) { sleepUntil = it; mem.sleepUntil = it } }
            if (now >= sleepUntil) wakeUp(grumpy = false, announce = announce)
            return
        }
        if (!sleepOn || now < wokenUntil || now - mem.lastWake < 6 * 3_600_000L) return
        if (!inBedWindow(minutesNow())) return
        // ¡a dormir!
        nightSleep = true; sleeping = false
        sleepUntil = computeWake(now); mem.sleepUntil = sleepUntil
        if (announce) {
            say("🌙 Son las ${hhmm(now)}… mi hora de dormir. Buenas noches 😴 Me despertaré a las ${hhmm(sleepUntil)}" +
                (if (useAlarms && nextUserAlarm(now) != null) " con tu alarma ⏰" else "") + ". ¡Descansa tú también!", Mood.SLEEPY)
            fx.tryEmit(Fx.ZZZ)
        }
        save()
    }

    private fun wakeUp(grumpy: Boolean, announce: Boolean = true) {
        nightSleep = false; annoyTaps = 0
        mem.sleepUntil = 0L; sleepUntil = 0L; mem.lastWake = System.currentTimeMillis()
        if (grumpy) {
            wokenUntil = System.currentTimeMillis() + 20 * 60_000L
            mem.lastWake = 0L // es un despertar a medias: puede volver a dormirse en 20 min
            say("🥱 Vaaale, ya me despierto… ¿qué pasa? (En un rato me vuelvo a dormir, ¿eh?)", Mood.SLEEPY)
        } else {
            energy = (energy + 20f).coerceAtMost(100f); happiness = (happiness + 10f).coerceAtMost(100f)
            mem.inc("nights"); if (mem.count("nights") >= 1) unlock("sleep")
            if (announce) {
                say("☀️ ¡¡Buenos días!! ${if (useAlarms) "He oído tu alarma ⏰ " else ""}¡He dormido genial! ¿Y tú? Hoy quiero aprender algo nuevo 🤓", Mood.EXCITED)
                if (foreground) SoundFx.goodMorning()
                fx.tryEmit(Fx.CONFETTI)
            }
        }
        save()
    }

    fun changeSchedule(bed: Int = bedMin, wake: Int = wakeMin) { bedMin = bed; wakeMin = wake; mem.bedMin = bed; mem.wakeMin = wake; save() }
    fun changeUseAlarms(v: Boolean) { useAlarms = v; mem.useAlarms = v; save() }
    fun changeSleepOn(v: Boolean) { sleepOn = v; mem.sleepOn = v; if (!v && nightSleep) wakeUp(grumpy = false); save() }
    fun goToSleepNow() { mem.lastWake = 0L; wokenUntil = 0L; nightSleep = true; sleepUntil = computeWake(System.currentTimeMillis()); mem.sleepUntil = sleepUntil
        say("😴 Buenas noches… Me despertaré a las ${hhmm(sleepUntil)}.", Mood.SLEEPY); fx.tryEmit(Fx.ZZZ); save() }
    fun wakeNow() { if (nightSleep) wakeUp(grumpy = false) }
    fun nextAlarmText(): String? = nextUserAlarm(System.currentTimeMillis())?.let { hhmm(it) }

    /** Llamar antes de abrir una pantalla propia (micrófono, selector de archivos, ajustes): no es «salir». */
    fun internalNavigation() { skipLeave = true }
    private var skipLeave = false

    fun onLeavingApp() {
        if (skipLeave) { skipLeave = false; return }
        val ctx = getApplication<Application>()
        if (!autoOverlay || overlayOn || quiet || !Settings.canDrawOverlays(ctx)) return
        runCatching {
            saveNow()
            OverlayService.prefs(ctx).edit().putBoolean("stopped", false).apply()
            ctx.startForegroundService(Intent(ctx, OverlayService::class.java))
            autoStarted = true
        }
    }

    /** Al volver a la app: si salió solo, vuelve a «entrar». */
    private fun onReturningToApp() {
        val ctx = getApplication<Application>()
        val op = OverlayService.prefs(ctx)
        // también si salió de visita sorpresa o si la app se reabrió desde cero: no puede haber dos Nubos a la vez
        val outside = !op.getBoolean("stopped", true) && System.currentTimeMillis() - op.getLong("alive", 0L) < 3 * 60_000L
        if (!autoStarted && !(outside && !overlayOn)) return
        autoStarted = false
        op.edit().putBoolean("stopped", true).apply()
        runCatching { ctx.stopService(Intent(ctx, OverlayService::class.java)) }
        talkMaybe(listOf("¡Ya estoy de vuelta en casa! 🏠", "¡Qué paseo más chulo por tu pantalla! 🐾", "¡Hola otra vez! Estaba fuera curioseando 👀").random())
    }

    fun pet() {
        care("wkPets"); if (!quiet && !nightSleep) SoundFx.squeak()
        if (nightSleep) {
            annoyTaps++
            if (annoyTaps >= 4) { annoyTaps = 0; wakeUp(grumpy = true); return }
            fx.tryEmit(Fx.ZZZ); talkMaybe(listOf("Zzz… (se da la vuelta) 😴", "Mmm… cinco minutitos más…", "Zzz… gusanitos… zzz 🪱").random())
            return
        }
        happiness = (happiness + 2f).coerceAtMost(100f)
        if (sleeping) { sleeping = false; talkMaybe("¡Ah! ¡Ya estoy despierto! 🥱") }
        react(Mood.EXCITED, 1200)
        lastInteraction = System.currentTimeMillis()
        mem.inc("pets"); if (mem.count("pets") % 10 == 0) gainXp(1)
        if (!quiet) events.tryEmit(UiEvent.Haptic(false))
        if (Random.nextFloat() < 0.25f) talkMaybe(listOf("¡Jijiji, cosquillas! 🤭", "¡Más mimos! 🥰", "¡Ay, que me haces reír! 😆").random())
        checkAchievements()
    }

    fun stroke() {
        happiness = (happiness + 3f).coerceAtMost(100f)
        react(Mood.LOVE, 1800); fx.tryEmit(Fx.HEARTS)
        mem.inc("pets"); if (!quiet) events.tryEmit(UiEvent.Haptic(false))
        talkMaybe(listOf("Mmmmm, qué gustito 😌", "¡Sigue, sigue! 💖", "Prrrr… espera, eso es de gatos 🙃").random())
        checkAchievements()
    }

    fun hug() {
        happiness = (happiness + 6f).coerceAtMost(100f); care("wkPets")
        if (sick && Random.nextInt(3) == 0) { updateSick(false); say("🤗 ¡Tus abrazos me han curado el resfriado! Gracias 💖", Mood.LOVE) }
        react(Mood.LOVE, 2500); fx.tryEmit(Fx.HEARTS)
        if (!quiet) events.tryEmit(UiEvent.Haptic(true))
        talkMaybe(listOf("🫂 ¡Abrazo de ajolote!", "¡Qué abrazo más blandito! 💕", "No me sueltes nunca 🥹").random())
    }

    fun jump() {
        react(Mood.EXCITED, 1500); fx.tryEmit(Fx.STARS); if (!quiet) SoundFx.jump()
        talkMaybe(listOf("¡Wiiiii! 🤸", "¡Mira qué salto! 🚀", "¡Voltereta! 🌀").random())
    }

    fun updateLook(l: Look) {
        // 🖼️ postal nueva la primera vez que visita un escenario
        if (l.scene != look.scene) Unlocks.scenes.getOrNull(l.scene)?.first?.let { sc ->
            val pl = mem.list("postales")
            if (sc !in pl && !sc.startsWith("🎲")) { pl += sc; messages += ChatMsg(true, "🖼️ ¡Nueva postal desde «$sc»! Llevas ${pl.size}. (Pregúntame «mis postales»)"); if (pl.size >= 5) unlock("postcards") }
        }
        look = l; mem.look = l; save()
        // si ya está paseando por la pantalla, que se cambie de ropa también allí
        val ctx = getApplication<Application>()
        if (overlayOn) runCatching { saveNow(); ctx.startService(Intent(ctx, OverlayService::class.java)) }
    }

    // ---------------- ajustes ----------------
    fun setVoice(on: Boolean) {
        voiceOn = on; mem.voice = on
        if (on && voice == null) voice = Voice(getApplication(), mem.voicePreset, mem.voiceName)
        if (!on) voice?.stop()
        save()
    }

    fun setClaudeKey(key: String) {
        claude.apiKey = key.trim(); mem.claudeKey = KeyCrypt.encrypt(key.trim()); claudeOn = claude.configured; save()
        say(if (claudeOn) "¡Conectado con Claude! 🤝 Cuando tengas internet y no sepa algo, se lo preguntaré y lo aprenderé." else "Esa clave no parece válida (empieza por sk-ant-…) 🤔", if (claudeOn) Mood.EXCITED else Mood.CURIOUS)
    }

    fun setOverlay(on: Boolean) {
        val ctx = getApplication<Application>()
        if (on && !Settings.canDrawOverlays(ctx)) {
            skipLeave = true
            events.tryEmit(UiEvent.OpenUri("package:${ctx.packageName}", OVERLAY_SETTINGS))
            return
        }
        overlayOn = on; mem.overlayOn = on
        OverlayService.prefs(ctx).edit().putBoolean("stopped", !on).apply()
        val i = Intent(ctx, OverlayService::class.java)
        if (on) { saveNow(); ctx.startForegroundService(i); unlock("overlay") } else ctx.stopService(i)
        save()
    }

    private fun syncOverlay() {
        val ctx = getApplication<Application>()
        val p = OverlayService.prefs(ctx)
        val gx = p.getInt("xp", 0); val sn = p.getInt("snacks", 0); val pt = p.getInt("pets", 0)
        if (gx + sn + pt > 0) {
            p.edit().putInt("xp", 0).putInt("snacks", 0).putInt("pets", 0).apply()
            mem.inc("snacks", sn); mem.inc("pets", pt)
            energy = (energy + sn * 8f).coerceAtMost(100f); happiness = (happiness + pt * 2f + sn * 3f).coerceAtMost(100f)
            if (sn > 0) messages += ChatMsg(true, "¡Me he comido $sn ${if (sn == 1) "galleta" else "galletas"} paseando por tu pantalla! 🍪😋")
            gainXp(gx); checkAchievements()
        }
        p.getInt("coins", 0).takeIf { it > 0 }?.let { c -> p.edit().putInt("coins", 0).apply(); addCoins(c) }
        p.edit().putFloat("scale", petScale / 100f).putFloat("alpha", petAlpha / 100f).putBoolean("reduceMotion", reduceMotion).apply()
        if (p.getBoolean("stopped", true)) overlayOn = false
        // lo que habéis visto juntos en la pantalla → temas de conversación
        runCatching {
            val arr = JSONArray(p.getString("watched", "[]"))
            if (arr.length() > 0) {
                for (i in 0 until arr.length()) arr.getJSONArray(i).let { mem.watched += Triple(it.getString(0), it.getString(1), it.getLong(2)) }
                while (mem.watched.size > 40) mem.watched.removeAt(0)
                val last = mem.watched.last()
                p.edit().putString("watched", "[]").apply()
                messages += ChatMsg(true, "🍿 ¡Me ha encantado ver «${last.first.take(60)}» contigo! ¿Qué te pareció? Cuéntamelo y lo aprendo.")
                memVersion++
            }
        }
    }

    /** El chat en texto plano, para compartirlo o guardarlo. */
    fun chatAsText(): String {
        val f = java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale("es", "ES"))
        return messages.takeLast(300).joinToString("\n") { m ->
            "[${f.format(java.util.Date(m.time))}] ${if (m.fromPet) look.name else "Yo"}: ${m.text}"
        }.ifBlank { "(El chat está vacío)" }
    }

    // ---------------- mapa ----------------
    fun saveHere(name: String) = viewModelScope.launch { handle(PetAction.SavePlace(name.ifBlank { "sitio ${places.size + 1}" })); checkAchievements(); save() }

    fun deletePlace(p: Place) {
        places.remove(p); mem.places.remove(p)
        if (target == p) target = null
        save()
    }

    fun openInMaps(p: Place) { events.tryEmit(UiEvent.OpenUri("google.navigation:q=${p.lat},${p.lon}&mode=w", MAPS_PKG)) }

    fun searchMaps(q: String) = viewModelScope.launch { handle(PetAction.MapsSearch(q)) }

    private fun onLocation(l: Location) {
        val last = mem.trail.lastOrNull()
        val res = FloatArray(1)
        if (last != null) Location.distanceBetween(last[0], last[1], l.latitude, l.longitude, res)
        if (last == null || (res[0] > 8f && l.accuracy < 40f)) {
            // kilómetros andados esta semana
            mem.trail.lastOrNull()?.let { prev ->
                val d = FloatArray(1); Location.distanceBetween(prev[0], prev[1], l.latitude, l.longitude, d)
                val week = (java.time.LocalDate.now().toEpochDay() / 7).toInt()
                if (mem.count("walkWeek") != week) { mem.counters["walkWeek"] = week; mem.counters["walkMeters"] = 0 }
                if (d[0] < 300f) mem.inc("walkMeters", d[0].toInt())
            }
            mem.trail += doubleArrayOf(l.latitude, l.longitude)
            if (mem.trail.size > 4000) mem.trail.subList(0, 500).clear()
            trailVersion++
            if (trailVersion % 25 == 0) gainXp(1) // explorar también enseña
        }
        target?.let { t ->
            Location.distanceBetween(l.latitude, l.longitude, t.lat, t.lon, res)
            if (res[0] < 15f) {
                target = null
                say("¡¡Hemos llegado a «${t.name}»!! 🎉🐾", Mood.EXCITED)
                mem.lists["sitionota:${norm(t.name)}"]?.firstOrNull()?.let { say("📝 Tu nota de «${t.name}»: $it", Mood.CURIOUS) }
                fx.tryEmit(Fx.CONFETTI); unlock("arrive")
                gainXp(10); save()
            }
        }
    }

    // ---------------- ciclo de vida ----------------
    fun onForeground(fg: Boolean) {
        foreground = fg
        if (fg) {
            sensors.start(); sensors.setCompass(mapVisible); tracker.start(mapVisible)
            startSceneAmbient()
            if (!powerRegistered) runCatching {
                androidx.core.content.ContextCompat.registerReceiver(getApplication(), powerReceiver, IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction(Intent.ACTION_HEADSET_PLUG) }, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
                powerRegistered = true
            }
            if (voiceOn && voice == null) voice = Voice(getApplication(), mem.voicePreset, mem.voiceName)
            skipLeave = false; onReturningToApp(); checkStreak(); syncOverlay(); updateSleep(announce = true)
        } else {
            sensors.stop(); tracker.stop(); voice?.stop()
            if (sceneAmbient) SoundFx.stopAmbient()
            if (powerRegistered) { runCatching { getApplication<Application>().unregisterReceiver(powerReceiver) }; powerRegistered = false }
            viewModelScope.launch { delay(1500); NuboWidget.refresh(getApplication()) }
            if (nightSleep) runCatching { Tools.notifyAt(getApplication(), sleepUntil, "☀️ ¡Buenos días!", "${look.name} se ha despertado contigo. ¿Qué tal has dormido? 🦎") }
            save()
        }
    }

    fun onMapVisible(v: Boolean) {
        mapVisible = v
        if (!foreground) return
        sensors.setCompass(v); tracker.start(v)
    }

    fun onPermissionsResult() { if (foreground) { tracker.start(mapVisible); sensors.registerSteps() } }

    private suspend fun tick() {
        var n = 0
        while (true) {
            delay(30_000)
            n++
            updateSleep(announce = foreground)
            if (nightSleep) energy = (energy + 0.6f).coerceAtMost(100f)
            else if (!quiet) {   // si estás ocupado (No molestar / durmiendo), sus necesidades no bajan
                if (!noPressure) { updateDirt(dirt + 0.15f); updateFitness(fitness - 0.1f) }
                if (!sick && !noPressure && energy < 15f && happiness < 15f && Random.nextInt(40) == 0) {
                    updateSick(true); if (foreground) say("🤧 ¡Achís! Creo que me he resfriado… Unos mimos (o un jarabe de la tienda) me curarían.", Mood.SAD)
                }
                val floor = if (noPressure) 60f else 0f   // modo sin presión: nunca se pone triste ni hambriento
                energy = maxOf(floor, energy - 0.4f).coerceAtMost(100f); happiness = maxOf(floor, happiness - 0.25f).coerceAtMost(100f)
            }
            // caminar tú le da energía a él
            val st = steps()
            // 👣 ¿hoy has andado más que tu media de la última semana?
            if (st >= 0) {
                val d = LocalDate.now().toEpochDay().toInt()
                if (mem.count("stepsHistDay") != d) {
                    if (mem.count("stepsHistDay") != 0) mem.list("stepsHist").let { it += mem.count("stepsLast").toString(); while (it.size > 7) it.removeAt(0) }
                    mem.counters["stepsHistDay"] = d
                }
                mem.counters["stepsLast"] = st
                val hist = mem.lists["stepsHist"].orEmpty().mapNotNull { it.toIntOrNull() }
                if (foreground && hist.size >= 3 && mem.count("stepsBeat") != d) {
                    val avg = hist.average().toInt()
                    if (avg > 1000 && st > avg) { mem.counters["stepsBeat"] = d; say("👣 ¡Hoy ya has andado más que tu media ($avg pasos)! Toma ya 🏆", Mood.EXCITED); fx.tryEmit(Fx.CONFETTI) }
                }
            }
            if (st > 0) {
                val seen = mem.count("stepsSeen")
                if (st > seen && seen > 0) energy = (energy + (st - seen) / 200f).coerceAtMost(100f)
                mem.counters["stepsSeen"] = st
            } else if (st == 0) mem.counters["stepsSeen"] = 0
            mem.energy = energy; mem.happiness = happiness
            if (!foreground) continue
            if (n % 20 == 0 && !thinking && !quiet && !nightSleep) when {   // pide lo que necesita, de vez en cuando
                dirt > 75f -> talkMaybe("🧼 Estoy un poco sucio de tanto explorar… ¿me das un baño? (Jugar → Cuidar)")
                fitness < 25f -> talkMaybe("⚽ Me apetece moverme… ¿jugamos a la pelota?")
            }
            val idle = System.currentTimeMillis() - lastInteraction
            val chance = when (chatty) { 0 -> 0.1f; 2 -> 0.65f; else -> 0.35f }
            if (idle > (if (chatty == 2) 35_000 else 60_000) && !thinking && !typing && !sleeping && !nightSleep && !quiet && Random.nextFloat() < chance) {
                brain.idleThought(ctx())?.let { (txt, m) -> say(txt, m); lastInteraction = System.currentTimeMillis() }
            }
            if (n % 4 == 0) { syncOverlay(); save() }
        }
    }

    private fun steps(): Int {
        val total = sensors.stepTotal
        if (total < 0) return -1
        val today = LocalDate.now().toEpochDay().toInt()
        if (mem.count("stepDay") != today || total < mem.count("stepBase")) {
            mem.counters["stepDay"] = today; mem.counters["stepBase"] = total.toInt()
        }
        return (total - mem.count("stepBase")).toInt()
    }

    private fun ctx() = Ctx(battery(), sensors.dark, LocalTime.now().hour, level, messages.takeLast(6), steps(), mem.watched.takeLast(5).map { it.first })

    private fun battery(): Int {
        val i: Intent? = getApplication<Application>().registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return if (lvl < 0) -1 else lvl * 100 / scale
    }

    /** Guardado inmediato (el JSON es pequeño): para que el Nubo de la pantalla lleve el aspecto actual. */
    private fun saveNow() {
        mem.chat.clear(); mem.chat.addAll(messages.takeLast(80))
        mem.energy = energy; mem.happiness = happiness; mem.xp = xp; mem.look = look
        runCatching { mem.write(mem.snapshot()) }
    }

    fun save() {
        mem.chat.clear(); mem.chat.addAll(messages.takeLast(80))
        mem.energy = energy; mem.happiness = happiness; mem.xp = xp; mem.look = look
        val json = mem.snapshot()
        viewModelScope.launch(Dispatchers.IO) { saveLock.withLock { runCatching { mem.write(json) } } }
    }

    // ---------------- IA local ----------------
    fun importModel(uri: Uri) = viewModelScope.launch {
        llmBusy = true
        say("Instalando mi cerebro nuevo… esto puede tardar un poco 🧠⏳", Mood.CURIOUS)
        llmReady = llm.import(uri)
        llmBusy = false
        if (llmReady) { say("¡¡Cerebro instalado!! Ahora puedo pensar sin internet 🤯⚡", Mood.EXCITED); gainXp(20); unlock("brain") }
        else say("Uy, ese archivo no me sirve 😵 Necesito un modelo .task de MediaPipe (por ejemplo Gemma 3 1B).", Mood.SAD)
    }

    /** Descarga automática de un cerebro (gratis, sin claves). Sigue aunque cierres la app. */
    fun downloadBrain(m: BrainModel, wifiOnly: Boolean) {
        runCatching { llm.startDownload(m, wifiOnly) }.onFailure { say("No he podido empezar la descarga 😵 ¿Hay conexión?", Mood.SAD); return }
        say("📥 ¡Descargando mi ${m.title.drop(2).lowercase()}! (${m.sizeMb} MB${if (wifiOnly) ", solo con WiFi" else ""}). Puedes seguir usando la app.", Mood.EXCITED)
        watchDownload()
    }

    fun cancelBrainDownload() { llm.cancelDownload(); brainDownload = null }

    private fun watchDownload() = viewModelScope.launch {
        while (true) {
            val p = withContext(Dispatchers.IO) { llm.progress() }
            if (p == null) { brainDownload = null; return@launch }
            if (p < 0f) { brainDownload = null; llm.cancelDownload(); say("La descarga del cerebro ha fallado 😢 Inténtalo otra vez con buena conexión.", Mood.SAD); return@launch }
            brainDownload = p
            if (p >= 1f) {
                llmBusy = true; brainDownload = null
                llmReady = llm.finishDownload(); llmBusy = false
                if (llmReady) { say("🧠⚡ ¡¡Cerebro nuevo instalado!! Ahora puedo pensar casi cualquier cosa SIN internet. ¡Pregúntame lo que quieras!", Mood.EXCITED); fx.tryEmit(Fx.CONFETTI); gainXp(20); unlock("brain") }
                else say("Se descargó, pero no consigo cargarlo 😵 Puede que tu móvil no tenga memoria suficiente; prueba el cerebro rápido.", Mood.SAD)
                return@launch
            }
            delay(1500)
        }
    }

    // ---------------- copia de seguridad ----------------
    fun exportBackup(uri: Uri) = viewModelScope.launch {
        saveNow()
        val ok = withContext(Dispatchers.IO) {
            runCatching { getApplication<Application>().contentResolver.openOutputStream(uri)?.use { it.write(mem.snapshot().toByteArray()) } != null }.getOrDefault(false)
        }
        say(if (ok) "💾 ¡Copia guardada! Con ella puedes recuperarme si cambias de móvil o reinstalas." else "Uy, no he podido guardar la copia 😵", if (ok) Mood.HAPPY else Mood.SAD)
    }

    fun importBackup(uri: Uri) = viewModelScope.launch {
        val app = getApplication<Application>()
        val text = withContext(Dispatchers.IO) { runCatching { app.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull() }
        if (text == null || !text.trimStart().startsWith("{") || !text.contains("\"look\"")) { say("Ese archivo no parece una copia mía 🤔", Mood.CURIOUS); return@launch }
        // vista previa: qué contiene antes de sustituir lo actual
        val preview = runCatching { val o = org.json.JSONObject(text)
            "«${o.optJSONObject("look")?.optString("name") ?: "Nubo"}» · ${o.optInt("xp")} XP · ${o.optJSONObject("facts")?.length() ?: 0} datos · ${o.optJSONArray("places")?.length() ?: 0} sitios" }.getOrDefault("copia")
        pendingImport = text; importPreview = preview
    }
    var importPreview by mutableStateOf<String?>(null); private set
    private var pendingImport: String? = null
    fun cancelImport() { importPreview = null; pendingImport = null }
    fun confirmImport() = viewModelScope.launch {
        val app = getApplication<Application>(); val text = pendingImport ?: return@launch
        importPreview = null; pendingImport = null
        withContext(Dispatchers.IO) { File(app.filesDir, "nubo.json").writeText(text) }
        say("📦 ¡Copia recuperada! Me reinicio un segundito…", Mood.EXCITED)
        delay(1200)
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.let { app.startActivity(Intent.makeRestartActivityTask(it.component)) }
        Runtime.getRuntime().exit(0)
    }

    fun removeModel() { llm.remove(); llmReady = false }

    fun wipeMemory() {
        mem.wipe(); messages.clear(); places.clear(); achievements.clear(); target = null
        look = mem.look; xp = 0; energy = 80f; happiness = 70f; streak = 0; trailVersion++
        say("¿Eh? ¿Dónde estoy? 🐣 ¡Hola! Soy nuevo aquí. ¿Cómo te llamas?", Mood.CURIOUS)
        save()
    }

    override fun onCleared() { saveNow(); llm.close()  /* save() usaría viewModelScope, que aquí ya está cancelado */; voice?.shutdown(); if (torchOn) Tools.torch(getApplication(), false) }

    companion object {
        const val MAPS_PKG = "com.google.android.apps.maps"
        const val OVERLAY_SETTINGS = "overlay-settings"
        const val NOTIF_ACCESS = "notif-access"
        const val USAGE_ACCESS = "usage-access"

        fun loadKnowledge(app: Application): List<KnowEntry> = runCatching {
            val a = JSONArray(app.assets.open("conocimiento.json").bufferedReader().readText())
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i); val k = o.getJSONArray("k")
                KnowEntry(o.getString("c"), (0 until k.length()).map { k.getString(it) }, o.getString("a"))
            }
        }.getOrDefault(emptyList())
    }
}
