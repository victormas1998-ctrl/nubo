package com.nubo.pet

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Toda la memoria de Nubo, guardada en un único JSON local (sin internet, sin cuentas).
 * Se modifica solo desde el hilo principal; el guardado en disco se hace en segundo plano.
 */
class Memory(private val file: File) {
    var look = Look()
    var xp = 0
    var energy = 80f
    var happiness = 70f
    var lastSeen = System.currentTimeMillis()
    var userName: String? = null
    val facts = LinkedHashMap<String, Fact>()        // clave normalizada -> dato
    val objects = LinkedHashMap<String, String>()    // objeto -> dónde está
    val places = mutableListOf<Place>()
    val likes = LinkedHashSet<String>()
    val interests = HashMap<String, Int>()           // temas que salen en las charlas
    val asked = HashSet<String>()                    // preguntas de curiosidad ya hechas
    val trail = ArrayList<DoubleArray>()             // mapa propio: puntos por los que habéis pasado
    val chat = ArrayList<ChatMsg>()
    val achievements = LinkedHashSet<String>()
    val counters = HashMap<String, Int>()            // juegos, victorias, comidas, mimos…
    val moodLog = ArrayList<Pair<Long, String>>()     // (día, cómo te sentías)
    var streak = 0
    var lastDay = 0L
    var voice = false
    var claudeKey = ""
    var overlayOn = false
    var autoOverlay = true      // salir a la pantalla al minimizar la app
    var chatty = 1              // 0 poco, 1 normal, 2 mucho
    var theme = 0               // 0 automático, 1 claro, 2 oscuro
    var wander = true
    var bedMin = 23 * 60        // hora de dormir (minutos desde medianoche)
    var wakeMin = 7 * 60 + 30   // hora de despertar por defecto
    var useAlarms = true        // despertarse con la próxima alarma del móvil
    var sleepOn = true          // respetar horario de sueño
    var sleepUntil = 0L         // si está dormido: hasta cuándo
    var lastWake = 0L
    /** Lo que habéis visto o escuchado juntos (título, app, cuándo, ¿es vídeo?). Solo en el móvil. */
    val watched = ArrayList<Triple<String, String, Long>>()
    var reactVideos = true
    /** Cosas que le contaste y por las que te preguntará después: (qué, día en que preguntar). */
    val followUps = ArrayList<Pair<String, Long>>()
    var explorer = false
    val explorerApps = LinkedHashSet<String>()
    var explorerMin = 20
    var voicePreset = 0
    var voiceName = ""           // pasear libremente por su escenario
    /** Notas rápidas (texto, cuándo). */
    val notes = ArrayList<Pair<String, Long>>()
    /** Lista de la compra. */
    val shopping = ArrayList<String>()
    /** Tareas pendientes. */
    val todos = ArrayList<String>()
    /** Diario de gratitud (día, por qué). */
    val gratitude = ArrayList<Pair<Long, String>>()
    /** Listas con nombre: «pelis», «libros», «feliz», «regalos:mama»… */
    val lists = LinkedHashMap<String, ArrayList<String>>()
    /** Gustos de otras personas: «mi madre» -> [«las orquídeas»]. */
    val people = LinkedHashMap<String, ArrayList<String>>()
    /** Fechas importantes de otros: etiqueta -> (mes, día). */
    val dates = LinkedHashMap<String, Pair<Int, Int>>()
    /** Hábitos: nombre -> (racha, último día hecho). */
    val habits = LinkedHashMap<String, Pair<Int, Long>>()
    /** Tipos de cambio aprendidos: «eur>usd» -> 1.08. */
    val rates = LinkedHashMap<String, Double>()
    var stopwatch = 0L
    fun list(k: String) = lists.getOrPut(k) { ArrayList() }

    fun inc(k: String, n: Int = 1): Int { val v = (counters[k] ?: 0) + n; counters[k] = v; return v }
    fun count(k: String) = counters[k] ?: 0

    fun load() {
        if (!file.exists()) return
        val ok = runCatching {
            val o = JSONObject(file.readText())
            o.optJSONObject("look")?.let {
                look = Look(
                    it.optString("name", "Nubo"), it.optLong("color", 0xFFFFA6C9), it.optInt("eyes"), it.optInt("acc"),
                    it.optInt("ears", 5), it.optInt("pattern"), it.optInt("scene"),
                    it.optInt("outfit"), if (it.has("gun")) it.optBoolean("gun") else true, it.optInt("acc2"),
                )
            }
            xp = o.optInt("xp")
            energy = o.optDouble("energy", 80.0).toFloat()
            happiness = o.optDouble("happy", 70.0).toFloat()
            lastSeen = o.optLong("lastSeen", lastSeen)
            userName = o.optString("user").ifBlank { null }
            o.optJSONObject("facts")?.let { f ->
                f.keys().forEach { k ->
                    val a = f.getJSONArray(k); facts[k] = Fact(a.getString(0), a.getString(1), a.optInt(2))
                }
            }
            o.optJSONObject("objects")?.let { f -> f.keys().forEach { k -> objects[k] = f.getString(k) } }
            o.optJSONArray("places")?.let { a ->
                for (i in 0 until a.length()) a.getJSONArray(i).let {
                    places += Place(it.getString(0), it.getDouble(1), it.getDouble(2), it.getLong(3))
                }
            }
            o.optJSONArray("likes")?.let { a -> for (i in 0 until a.length()) likes += a.getString(i) }
            o.optJSONObject("interests")?.let { f -> f.keys().forEach { k -> interests[k] = f.getInt(k) } }
            o.optJSONArray("asked")?.let { a -> for (i in 0 until a.length()) asked += a.getString(i) }
            o.optJSONArray("trail")?.let { a ->
                for (i in 0 until a.length() step 2) trail += doubleArrayOf(a.getDouble(i), a.getDouble(i + 1))
            }
            o.optJSONArray("ach")?.let { a -> for (i in 0 until a.length()) achievements += a.getString(i) }
            o.optJSONObject("counters")?.let { f -> f.keys().forEach { k -> counters[k] = f.getInt(k) } }
            o.optJSONArray("moods")?.let { a ->
                for (i in 0 until a.length()) a.getJSONArray(i).let { moodLog += it.getLong(0) to it.getString(1) }
            }
            streak = o.optInt("streak"); lastDay = o.optLong("lastDay"); voice = o.optBoolean("voice")
            claudeKey = o.optString("ck", ""); overlayOn = o.optBoolean("overlay")
            autoOverlay = if (o.has("autoOverlay")) o.optBoolean("autoOverlay") else true
            chatty = if (o.has("chatty")) o.optInt("chatty") else 1
            theme = o.optInt("theme"); voicePreset = o.optInt("vp");
            if (o.has("bed")) bedMin = o.optInt("bed"); if (o.has("wake")) wakeMin = o.optInt("wake")
            if (o.has("useAlarms")) useAlarms = o.optBoolean("useAlarms"); if (o.has("sleepOn")) sleepOn = o.optBoolean("sleepOn")
            sleepUntil = o.optLong("sleepUntil"); lastWake = o.optLong("lastWake"); voiceName = o.optString("vn", ""); wander = if (o.has("wander")) o.optBoolean("wander") else true
            o.optJSONArray("watched")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { watched += Triple(it.getString(0), it.getString(1), it.getLong(2)) } }
            if (o.has("reactVideos")) reactVideos = o.optBoolean("reactVideos")
            o.optJSONArray("followUps")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { followUps += it.getString(0) to it.getLong(1) } }
            explorer = o.optBoolean("explorer"); if (o.has("explorerMin")) explorerMin = o.optInt("explorerMin")
            o.optJSONArray("explorerApps")?.let { a -> for (i in 0 until a.length()) explorerApps += a.getString(i) }
            o.optJSONArray("notes")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { notes += it.getString(0) to it.getLong(1) } }
            o.optJSONArray("shopping")?.let { a -> for (i in 0 until a.length()) shopping += a.getString(i) }
            o.optJSONArray("todos")?.let { a -> for (i in 0 until a.length()) todos += a.getString(i) }
            o.optJSONObject("x2")?.let { x -> loadX2(x) }
            o.optJSONArray("gratitude")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { gratitude += it.getLong(0) to it.getString(1) } }
            o.optJSONArray("chat")?.let { a ->
                for (i in 0 until a.length()) a.getJSONArray(i).let { chat += ChatMsg(it.getBoolean(0), it.getString(1), it.getLong(2)) }
            }
        }.isSuccess
        // si el archivo estaba dañado, se guarda una copia antes de que el próximo guardado lo sobrescriba
        if (!ok) runCatching { file.copyTo(File(file.path + ".danado-${System.currentTimeMillis()}"), overwrite = true) }
    }

    /** Serializa en el hilo actual (rápido); escribir el texto devuelto con [write]. */
    fun snapshot(): String {
        val o = JSONObject()
        o.put("look", JSONObject().put("name", look.name).put("color", look.color).put("eyes", look.eyes).put("acc", look.accessory)
            .put("ears", look.ears).put("pattern", look.pattern).put("scene", look.scene)
            .put("outfit", look.outfit).put("gun", look.portalGun).put("acc2", look.accessory2))
        o.put("xp", xp).put("energy", energy.toDouble()).put("happy", happiness.toDouble())
        o.put("lastSeen", System.currentTimeMillis()).put("user", userName ?: "")
        o.put("facts", JSONObject().apply { facts.forEach { (k, f) -> put(k, JSONArray().put(f.topic).put(f.pred).put(f.kind)) } })
        o.put("objects", JSONObject().apply { objects.forEach { (k, v) -> put(k, v) } })
        o.put("places", JSONArray().apply { places.forEach { put(JSONArray().put(it.name).put(it.lat).put(it.lon).put(it.time)) } })
        o.put("likes", JSONArray(likes.toList()))
        o.put("interests", JSONObject().apply { interests.forEach { (k, v) -> put(k, v) } })
        o.put("asked", JSONArray(asked.toList()))
        o.put("trail", JSONArray().apply { trail.forEach { put(it[0]); put(it[1]) } })
        o.put("ach", JSONArray(achievements.toList()))
        o.put("counters", JSONObject().apply { counters.forEach { (k, v) -> put(k, v) } })
        o.put("moods", JSONArray().apply { moodLog.takeLast(200).forEach { put(JSONArray().put(it.first).put(it.second)) } })
        o.put("streak", streak).put("lastDay", lastDay).put("voice", voice)
        o.put("ck", claudeKey).put("overlay", overlayOn)
        o.put("autoOverlay", autoOverlay).put("chatty", chatty).put("theme", theme).put("wander", wander)
        o.put("vp", voicePreset).put("vn", voiceName)
        o.put("watched", JSONArray().apply { watched.takeLast(40).forEach { put(JSONArray().put(it.first).put(it.second).put(it.third)) } })
        o.put("reactVideos", reactVideos)
        o.put("followUps", JSONArray().apply { followUps.takeLast(20).forEach { put(JSONArray().put(it.first).put(it.second)) } })
        o.put("explorer", explorer).put("explorerMin", explorerMin).put("explorerApps", JSONArray(explorerApps.toList()))
        o.put("notes", JSONArray().apply { notes.takeLast(100).forEach { put(JSONArray().put(it.first).put(it.second)) } })
        o.put("shopping", JSONArray().apply { shopping.takeLast(60).forEach { put(it) } })
        o.put("todos", JSONArray().apply { todos.takeLast(60).forEach { put(it) } })
        o.put("gratitude", JSONArray().apply { gratitude.takeLast(200).forEach { put(JSONArray().put(it.first).put(it.second)) } })
        o.put("x2", saveX2())
        o.put("bed", bedMin).put("wake", wakeMin).put("useAlarms", useAlarms).put("sleepOn", sleepOn)
        o.put("sleepUntil", sleepUntil).put("lastWake", lastWake)
        o.put("chat", JSONArray().apply { chat.takeLast(80).forEach { put(JSONArray().put(it.fromPet).put(it.text).put(it.time)) } })
        return o.toString()
    }

    private fun saveX2(): JSONObject {
        val x = JSONObject()
        x.put("lists", JSONObject().apply { lists.forEach { (k, v) -> put(k, JSONArray().apply { v.takeLast(100).forEach { put(it) } }) } })
        x.put("people", JSONObject().apply { people.forEach { (k, v) -> put(k, JSONArray().apply { v.takeLast(30).forEach { put(it) } }) } })
        x.put("dates", JSONObject().apply { dates.forEach { (k, v) -> put(k, JSONArray().put(v.first).put(v.second)) } })
        x.put("habits", JSONObject().apply { habits.forEach { (k, v) -> put(k, JSONArray().put(v.first).put(v.second)) } })
        x.put("rates", JSONObject().apply { rates.forEach { (k, v) -> put(k, v) } })
        x.put("sw", stopwatch)
        return x
    }

    private fun loadX2(x: JSONObject) {
        x.optJSONObject("lists")?.let { o -> o.keys().forEach { k -> o.optJSONArray(k)?.let { a -> lists[k] = ArrayList((0 until a.length()).map { a.getString(it) }) } } }
        x.optJSONObject("people")?.let { o -> o.keys().forEach { k -> o.optJSONArray(k)?.let { a -> people[k] = ArrayList((0 until a.length()).map { a.getString(it) }) } } }
        x.optJSONObject("dates")?.let { o -> o.keys().forEach { k -> o.optJSONArray(k)?.let { a -> dates[k] = a.getLong(0).toInt() to a.getLong(1).toInt() } } }
        x.optJSONObject("habits")?.let { o -> o.keys().forEach { k -> o.optJSONArray(k)?.let { a -> habits[k] = a.getLong(0).toInt() to a.getLong(1) } } }
        x.optJSONObject("rates")?.let { o -> o.keys().forEach { k -> o.optDouble(k).takeIf { !it.isNaN() }?.let { rates[k] = it } } }
        stopwatch = x.optLong("sw")
    }

    @Synchronized fun write(json: String) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(file)) { file.writeText(json); tmp.delete() }
    }

    fun wipe() {
        facts.clear(); objects.clear(); places.clear(); likes.clear(); interests.clear()
        asked.clear(); trail.clear(); chat.clear(); achievements.clear(); counters.clear(); watched.clear(); moodLog.clear(); notes.clear(); shopping.clear(); todos.clear(); gratitude.clear(); lists.clear(); people.clear(); dates.clear(); habits.clear(); rates.clear(); stopwatch = 0L; streak = 0; xp = 0; userName = null; look = Look()
        energy = 80f; happiness = 70f
    }
}
