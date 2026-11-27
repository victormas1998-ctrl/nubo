package com.nubo.pet

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random

/**
 * Tanda 10: el tiempo (con internet), tu país, recordatorios con fecha («el jueves a las 5…»),
 * recordatorios diarios, objetivo de la semana, exportar recuerdos, pegar del portapapeles,
 * vestirse al azar, postales de escenarios, diario de viajes y pronunciación de tu nombre.
 */
class Extras5(private val mem: Memory, private val rnd: Random) {
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }
    private fun pick(vararg o: String) = o[rnd.nextInt(o.size)]
    private val days = mapOf("lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5, "sabado" to 6, "domingo" to 7)
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    /** Saludo según tu país (0 España, 1 México, 2 Argentina, 3 Colombia). */
    fun regionalHello(): String? = when (mem.count("region")) { 1 -> "¡Qué onda"; 2 -> "¡Che, hola"; 3 -> "¡Quiubo"; else -> null }

    fun skills(t: String, raw: String, orig: (MatchResult, Int) -> String, now: LocalDateTime = LocalDateTime.now()): Reply? {
        val today = now.toLocalDate()

        // ☀️ el tiempo (necesita internet y ubicación)
        if (Regex("(?:que tiempo hace|que tiempo va a hacer|va a llover|hace frio|hace calor|el tiempo de hoy|previsión del tiempo|prevision del tiempo|temperatura (?:de|que hace) (?:hoy|fuera|ahora))").containsMatchIn(t))
            return Reply("🌤️ Miro el cielo por la ventana de internet…", Mood.CURIOUS, 0, PetAction.Weather)

        // 🎧 sonidos relajantes generados por Nubo
        Regex("(?:pon|ponme|quiero|reproduce)? ?(?:el )?(?:sonido|ruido) (?:de (?:la )?(lluvia|olas|mar|playa)|blanco|relajante|suave|para dormir)(?: (?:durante|de) (\\d+) ?(?:minutos?|min))?").find(t)?.let { m ->
            val kind = when (m.groupValues[1]) { "lluvia" -> "lluvia"; "olas", "mar", "playa" -> "olas"; else -> "suave" }
            val mins = (m.groupValues[2].toIntOrNull() ?: 30).coerceIn(1, 180)
            return Reply("🎧 Pongo sonido ${when (kind) { "lluvia" -> "de lluvia 🌧️"; "olas" -> "de olas 🌊"; else -> "suave 🌙" }} durante $mins minutos. Di «para el sonido» para quitarlo.", Mood.LOVE, 1, PetAction.Ambient(kind, mins))
        }
        if (has(t, "para el sonido", "quita el sonido", "apaga el sonido", "silencio el sonido")) return Reply("🔇 Sonido apagado.", Mood.NEUTRAL, 0, PetAction.Ambient("stop"))
        // 📅 calendario del móvil
        Regex("(?:que tengo|que hay|mis eventos|mi agenda) (?:en (?:el|mi) calendario|en la agenda|agendado)?(?: para)? ?(hoy|manana)?|calendario (?:de )?(hoy|manana)").find(t)?.let { m ->
            if (!has(t, "calendario", "agenda", "eventos")) return@let
            val off = if (t.contains("manana")) 1 else 0
            return Reply("📅 Miro tu calendario…", Mood.CURIOUS, 0, PetAction.Calendar(off))
        }
        // 📝 notas en un sitio del mapa (te las dice al llegar)
        Regex("^(?:nota (?:del sitio|de|para) |apunta en (?:el sitio )?)(.+?):? (?:que )?(.{4,})$").find(t)?.let { m ->
            val place = mem.places.firstOrNull { norm(it.name) == stripArt(m.groupValues[1]) } ?: return@let
            mem.lists["sitionota:${norm(place.name)}"] = arrayListOf(orig(m, 2))
            return Reply("📍📝 Nota para «${place.name}»: «${orig(m, 2)}». Te la diré cuando lleguemos.", Mood.HAPPY, 2)
        }
        // 📰 resumir un texto (sin cerebro grande: las frases más importantes)
        Regex("^(?:resume|resumeme|hazme un resumen de|resumen de)(?: esto| este texto)?:? (.{60,})$").find(t)?.let { _ ->
            val text = raw.substringAfter(':', raw).let { if (it.length < 60) raw else it }.trim()
            val sentences = text.split(Regex("(?<=[.!?])\\s+")).filter { it.length > 20 }
            if (sentences.size <= 2) return Reply("📰 Es tan corto que el resumen es él mismo 😄", Mood.HAPPY, 0)
            val words = norm(text).split(' ').filter { it.length > 4 }.groupingBy { it }.eachCount()
            val best = sentences.withIndex().sortedByDescending { (_, s) -> norm(s).split(' ').sumOf { words[it] ?: 0 } / (1 + s.length / 80) }.take(2).sortedBy { it.index }
            return Reply("📰 En resumen:\n" + best.joinToString("\n") { "• " + it.value.trim() }, Mood.HAPPY, 2)
        }
        // 🎧 resumen de música del mes
        if (has(t, "resumen de musica", "musica del mes", "que he escuchado este mes")) {
            val from = System.currentTimeMillis() - 30L * 86_400_000
            val l = mem.watched.filter { it.third >= from }
            if (l.isEmpty()) return Reply("🎧 Este mes no hemos escuchado nada juntos (o no tengo acceso a lo que suena).", Mood.CURIOUS, 0)
            val top = l.groupingBy { it.first }.eachCount().entries.sortedByDescending { it.value }.take(3)
            val apps = l.groupingBy { it.second }.eachCount().maxByOrNull { it.value }?.key
            return Reply("🎧 Tu mes: ${l.size} cosas vistas o escuchadas, sobre todo en $apps.\nTop: " + top.joinToString(" · ") { "${it.key.take(40)} (${it.value})" }, Mood.EXCITED, 1)
        }
        // 📱 tiempo de pantalla
        if (has(t, "tiempo de pantalla", "cuanto he usado el movil", "cuanto tiempo llevo con el movil", "cuanto uso el movil"))
            return Reply("📱 Miro cuánto has usado el móvil hoy…", Mood.CURIOUS, 0, PetAction.ScreenTime)
        // 🚗 modo coche: todo por voz, frases cortas
        if (has(t, "sal del modo coche", "quita el modo coche", "ya he llegado")) return Reply("🅿️ ¡Hemos llegado! Modo coche apagado.", Mood.HAPPY, 0, PetAction.CarMode(false))
        if (has(t, "modo coche", "voy conduciendo", "estoy conduciendo")) {
            return Reply("🚗 Modo coche: te hablo en voz alta con frases cortas y te escucho seguido. ¡Ojos en la carretera! (Di «sal del modo coche» al llegar)", Mood.HAPPY, 1, PetAction.CarMode(true))
        }
        // 👤 ¿cómo me llamo?
        if (Regex("^(?:como me llamo|sabes como me llamo|cual es mi nombre|quien soy yo|quien soy)$").matches(t))
            return Reply(mem.userName?.let { "¡Te llamas $it! ¿Cómo iba a olvidarlo? 🥰" } ?: "Aún no me has dicho tu nombre 🥺 Dime «me llamo …».", Mood.HAPPY, 0)
        // 🔦 «linterna» a secas
        if (t == "linterna" || t == "luz") return Reply("🔦 ¡Luz! (Di «apaga la linterna» para apagarla)", Mood.EXCITED, 1, PetAction.Torch(true))
        // 🧠 qué cerebro usar
        Regex("^(?:usa solo tu cerebro|no uses claude|solo tu cerebro|cerebro propio)$").find(t)?.let { mem.counters["brainPref"] = 1
            return Reply("🧠 Vale: solo usaré mi cerebro propio (nada sale del móvil salvo que me digas «pregúntale a Claude»).", Mood.HAPPY, 1) }
        Regex("^(?:usa claude primero|prefiero claude|pregunta primero a claude)$").find(t)?.let { mem.counters["brainPref"] = 2
            return Reply("🧠 Entendido: si no sé algo, preguntaré primero a Claude (si hay clave e internet).", Mood.HAPPY, 1) }
        Regex("^(?:cerebro automatico|modo automatico de cerebro|usa cualquier cerebro)$").find(t)?.let { mem.counters["brainPref"] = 0
            return Reply("🧠 Modo automático: mi cerebro, luego el cerebro local y luego Claude.", Mood.HAPPY, 1) }
        // 📶 contraseña del wifi (solo en tu móvil)
        Regex("^(?:la )?(?:contrasena|clave) del (?:wifi|wi fi) (?:de casa )?es (.+)$").find(t)?.let { m ->
            mem.lists["wifi"] = arrayListOf(raw.substringAfterLast(" es ").trim())
            return Reply("📶 Guardada (solo en tu móvil). Pregúntame «¿cuál es la clave del wifi?» cuando venga visita.", Mood.HAPPY, 1)
        }
        if (Regex("(?:cual es|dime) la (?:contrasena|clave) del (?:wifi|wi fi)").containsMatchIn(t))
            return Reply(mem.lists["wifi"]?.firstOrNull()?.let { "📶 La clave del wifi es: $it" } ?: "No me has dicho la clave del wifi 🤔", Mood.HAPPY, 0)
        // 📔 diario escrito (o dictado con el micro)
        Regex("^(?:querido diario|escribe en mi diario|apunta en mi diario):? (.{3,})$").find(t)?.let { m ->
            mem.list("diarioTexto") += "${today.toEpochDay()}|${raw.substringAfter(':', "").ifBlank { orig(m, 1) }.trim().take(800)}"
            return Reply("📔 Guardado en tu diario. Puedes dictármelo con el 🎤 cuando quieras. Di «lee mi diario» para releerlo.", Mood.LOVE, 3)
        }
        if (has(t, "lee mi diario", "leer mi diario", "que escribi en mi diario")) {
            val l = mem.lists["diarioTexto"].orEmpty()
            return if (l.isEmpty()) Reply("📔 Tu diario está vacío. Empieza con «querido diario: …».", Mood.CURIOUS, 0)
            else Reply("📔 Tu diario:\n" + l.takeLast(5).joinToString("\n\n") { e -> "${LocalDate.ofEpochDay(e.substringBefore('|').toLong())}: ${e.substringAfter('|')}" }, Mood.LOVE, 0)
        }
        // 🌱 jardín de Nubo: riégalo cada día y crecen flores en el prado
        if (has(t, "riega el jardin", "regar el jardin", "riego el jardin", "vamos a regar")) {
            val d = today.toEpochDay().toInt()
            if (mem.count("gardenDay") == d) return Reply("🌱 ¡Hoy ya lo hemos regado! Mañana más 💧", Mood.HAPPY, 0)
            mem.counters["gardenDay"] = d; val n = mem.inc("garden")
            return Reply("💧 ¡Jardín regado! Ya tiene ${n} flor${if (n == 1) "" else "es"} 🌸 (las verás en el escenario «Prado»)", Mood.EXCITED, 3, fx = Fx.HEARTS)
        }
        // 🌎 tu país
        Regex("^(?:soy|vivo en|soy de) (espana|mexico|argentina|colombia)$").find(t)?.let { m ->
            val r = listOf("espana", "mexico", "argentina", "colombia").indexOf(m.groupValues[1])
            mem.counters["region"] = r
            return Reply(when (r) { 1 -> "🇲🇽 ¡Órale! Yo también soy mexicano: los ajolotes venimos de Xochimilco 🦎"; 2 -> "🇦🇷 ¡Qué copado! Te saludaré a lo argentino, che."
                3 -> "🇨🇴 ¡Qué chévere! Te saludaré a lo colombiano."; else -> "🇪🇸 ¡Genial! Hablamos como en España, entonces." }, Mood.EXCITED, 3)
        }

        // 🔁 recordatorios diarios
        Regex("^recuerdame (?:todos los dias|cada dia|a diario) a las (\\d{1,2})(?: (\\d{2}))?(?: y (media|cuarto))?(?: de la (manana|tarde|noche))? (?:que )?(.+)$").find(t)?.let { m ->
            var h = m.groupValues[1].toInt(); var mi = m.groupValues[2].toIntOrNull() ?: 0
            if (m.groupValues[3] == "media") mi = 30 else if (m.groupValues[3] == "cuarto") mi = 15
            if ((m.groupValues[4] == "tarde" || m.groupValues[4] == "noche") && h < 12) h += 12
            if (h > 23 || mi > 59) return Reply("Esa hora no existe 🤨", Mood.DIZZY, 0)
            val what = orig(m, 5)
            mem.list("diario") += "%02d:%02d|%s".format(h, mi, what)
            return Reply("🔁 Hecho: todos los días a las %02d:%02d te recordaré «%s». Di «mis recordatorios diarios» para verlos.".format(h, mi, what), Mood.HAPPY, 3)
        }
        if (has(t, "mis recordatorios diarios", "recordatorios diarios")) {
            val l = mem.lists["diario"].orEmpty()
            return if (l.isEmpty()) Reply("🔁 No tienes recordatorios diarios. Ejemplo: «recuérdame cada día a las 9 tomar la pastilla».", Mood.CURIOUS, 0)
            else Reply("🔁 Recordatorios diarios:\n" + l.mapIndexed { i, e -> "${i + 1}. ${e.substringBefore('|')} → ${e.substringAfter('|')}" }.joinToString("\n") + "\n(Di «borra el recordatorio diario 1» para quitar uno)", Mood.HAPPY, 0)
        }
        Regex("^(?:borra|quita|elimina) el recordatorio diario (\\d+)$").find(t)?.let { m ->
            val l = mem.list("diario"); val i = m.groupValues[1].toInt() - 1
            if (i !in l.indices) return Reply("No tengo ese recordatorio 🤔", Mood.CURIOUS, 0)
            val e = l.removeAt(i); return Reply("🗑️ Quitado: ${e.substringAfter('|')}", Mood.HAPPY, 1)
        }

        // 📅 recordatorio con fecha natural: «recuérdame mañana a las 9 llamar al médico», «…el jueves que viene…»
        Regex("^recuerdame (manana|pasado manana|hoy|esta tarde|esta noche|el (lunes|martes|miercoles|jueves|viernes|sabado|domingo)(?: que viene)?|el (\\d{1,2}) de ([a-z]+))(?: a las (\\d{1,2})(?: (\\d{2}))?(?: y (media|cuarto))?(?: de la (manana|tarde|noche))?)? (?:que )?(.+)$").find(t)?.let { m ->
            val w = m.groupValues[1]
            var date: LocalDate = when {
                w == "manana" -> today.plusDays(1)
                w == "pasado manana" -> today.plusDays(2)
                w.startsWith("el ") && m.groupValues[2].isNotEmpty() -> { var d = today.plusDays(1); val target = days.getValue(m.groupValues[2]); while (d.dayOfWeek.value != target) d = d.plusDays(1); d }
                m.groupValues[3].isNotEmpty() -> {
                    val mo = months.indexOf(m.groupValues[4]); if (mo < 0) return@let
                    runCatching { LocalDate.of(today.year, mo + 1, m.groupValues[3].toInt()) }.getOrNull()?.let { if (it.isBefore(today)) it.plusYears(1) else it } ?: return@let
                }
                else -> today
            }
            var h = m.groupValues[5].toIntOrNull() ?: when (w) { "esta tarde" -> 17; "esta noche" -> 21; else -> 10 }
            var mi = m.groupValues[6].toIntOrNull() ?: 0
            if (m.groupValues[7] == "media") mi = 30 else if (m.groupValues[7] == "cuarto") mi = 15
            if ((m.groupValues[8] == "tarde" || m.groupValues[8] == "noche" || w == "esta tarde" || w == "esta noche") && h < 12) h += 12
            if (h > 23 || mi > 59) return Reply("Esa hora no existe 🤨", Mood.DIZZY, 0)
            val at = date.atTime(h, mi)
            val mins = ChronoUnit.MINUTES.between(now, at)
            if (mins <= 0) return Reply("¡Esa hora ya ha pasado! ⏰ Dime otra.", Mood.DIZZY, 0)
            if (mins > 60L * 24 * 60) return Reply("Eso es dentro de más de dos meses… apúntalo mejor en tu calendario 📅", Mood.CURIOUS, 0)
            val what = orig(m, 9)
            val whenTxt = when (date) { today -> "hoy"; today.plusDays(1) -> "mañana"; else -> "el ${date.dayOfMonth} de ${months[date.monthValue - 1]}" }
            return Reply("📝 Te lo recuerdo $whenTxt a las %02d:%02d: «%s».".format(h, mi, what), Mood.HAPPY, 3, PetAction.Remind(mins.toInt(), what))
        }

        // 🎯 objetivo de la semana
        Regex("^(?:mi )?objetivo (?:de la semana|semanal|para esta semana)(?: es)?:? (.+)$").find(t)?.let { m ->
            mem.lists["objetivoSemana"] = arrayListOf("${today.toEpochDay() / 7}|${orig(m, 1)}")
            return Reply("🎯 Objetivo de la semana: «${orig(m, 1)}». ¡Te lo recordaré! Cuando lo consigas, dime «objetivo cumplido».", Mood.EXCITED, 3)
        }
        if (has(t, "objetivo cumplido", "he cumplido mi objetivo", "consegui mi objetivo")) {
            val g = mem.lists["objetivoSemana"]?.firstOrNull() ?: return Reply("No tenías objetivo esta semana 🤔 Dime «objetivo de la semana: …».", Mood.CURIOUS, 0)
            mem.lists.remove("objetivoSemana"); mem.inc("goalsDone")
            return Reply("🏆 ¡¡OBJETIVO CUMPLIDO!! «${g.substringAfter('|')}». Ya llevas ${mem.count("goalsDone")}. ¡Eres imparable! 💪", Mood.EXCITED, 15, fx = Fx.CONFETTI)
        }
        if (has(t, "mi objetivo semanal", "mi objetivo de la semana", "cual es mi objetivo")) {
            val g = mem.lists["objetivoSemana"]?.firstOrNull()
            return Reply(if (g == null) "No tienes objetivo esta semana. ¿Ponemos uno? 🎯" else "🎯 Tu objetivo: «${g.substringAfter('|')}». ¡A por ello!", Mood.HAPPY, 0)
        }

        // 📤 exportar y 📋 pegar
        if (has(t, "exporta mis recuerdos", "comparte mis recuerdos", "exportar recuerdos", "exporta mi diario", "comparte mi diario")) {
            val sb = StringBuilder("📸 Recuerdos con ${mem.look.name}\n\n")
            mem.lists["recuerdos"].orEmpty().forEach { e -> val d = e.substringBefore('|').toLongOrNull()?.let { LocalDate.ofEpochDay(it) }; sb.append("• ${d ?: ""}: ${e.substringAfter('|')}\n") }
            if (mem.gratitude.isNotEmpty()) { sb.append("\n🙏 Gratitud\n"); mem.gratitude.forEach { sb.append("• ${LocalDate.ofEpochDay(it.first)}: ${it.second}\n") } }
            if (mem.moodLog.isNotEmpty()) { sb.append("\n📔 Ánimo\n"); mem.moodLog.forEach { sb.append("• ${LocalDate.ofEpochDay(it.first)}: ${it.second}\n") } }
            return Reply("📤 ¡Preparado! Elige dónde guardarlo o enviarlo.", Mood.HAPPY, 1, PetAction.ShareText(sb.toString()))
        }
        if (has(t, "apunta lo del portapapeles", "pega lo que he copiado", "guarda lo que he copiado", "lo del portapapeles", "pega el portapapeles"))
            return Reply("📋 Miro lo que has copiado…", Mood.CURIOUS, 0, PetAction.PasteNote)

        // 👗 vestirse al azar
        if (has(t, "vísteme al azar", "visteme al azar", "vistete al azar", "ponte algo al azar", "disfrazate de algo", "cambia de look", "sorprendeme con un look"))
            return Reply("🎲 ¡Tachán! A ver qué me pongo hoy…", Mood.EXCITED, 1, PetAction.RandomLook)

        // 🖼️ postales y 🧳 viajes
        if (has(t, "mis postales", "coleccion de postales")) {
            val l = mem.lists["postales"].orEmpty()
            return Reply(if (l.isEmpty()) "🖼️ Aún no tienes postales. ¡Cambia de escenario en Estilo y te mando una de cada sitio!" else "🖼️ Postales coleccionadas (${l.size}/10): ${l.joinToString(", ")}", Mood.HAPPY, 0)
        }
        if (has(t, "diario de viajes", "donde hemos estado", "sitios que hemos visitado", "mis sitios")) {
            if (mem.places.isEmpty()) return Reply("🧳 Aún no hemos guardado sitios. Dime «guarda este sitio como …».", Mood.CURIOUS, 0)
            return Reply("🧳 Nuestro diario de viajes:\n" + mem.places.sortedBy { it.time }.joinToString("\n") { p ->
                val d = java.time.Instant.ofEpochMilli(p.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                "• ${d.dayOfMonth} de ${months[d.monthValue - 1]} ${d.year}: ${p.name}" }, Mood.HAPPY, 1)
        }

        // 🗣️ cómo se pronuncia tu nombre
        Regex("^(?:mi nombre se pronuncia|se pronuncia|pronuncia mi nombre como|dilo como) (.+)$").find(t)?.let { m ->
            mem.lists["pron"] = arrayListOf(orig(m, 1))
            return Reply("🗣️ ¡Apuntado! Diré tu nombre como «${orig(m, 1)}».", Mood.HAPPY, 2)
        }
        return null
    }

    /** Cómo pronunciar el nombre del usuario en voz alta (o null). */
    fun pronunciation(): String? = mem.lists["pron"]?.firstOrNull()

    /** Sugerencia de salir al aire libre (de día). */
    fun outdoorIdea(hour: Int): String? = if (hour in 10..18 && rnd.nextInt(4) == 0)
        pick("☀️ ¿Y si sales cinco minutos a que te dé el aire? Yo te espero aquí 🦎", "🌳 Un paseíto corto y vuelves con energía. ¡Venga!", "🌞 Un poco de luz del sol te vendría genial") else null
}
