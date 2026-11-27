package com.nubo.pet

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.random.Random

/**
 * Tanda 4 de mejoras, sin conexión: abreviaturas y sinónimos, personalidad elegible, muletillas,
 * bromas internas, cuentos por capítulos, «¿qué has aprendido esta semana?», mates explicadas,
 * horario semanal, de dónde saca las respuestas, tarjetas de estudio, álbum de recuerdos,
 * recetas, ánimo del mes, diario por fecha, notas con etiqueta y con recordatorio, vuestra historia,
 * recordatorio de beber agua y misiones diarias.
 */
class Extras3(private val mem: Memory, private val rnd: Random) {

    sealed interface G
    class Cards(var q: String = "", var a: String = "", var n: Int = 0, var ok: Int = 0) : G
    var game: G? = null
        private set
    fun stop() { game = null }

    /** De dónde salió la última respuesta (para «¿cómo lo sabes?»). */
    var lastSource: String? = null

    private val es = Locale("es", "ES")
    private fun pick(vararg o: String) = o[rnd.nextInt(o.size)]
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val monthRe = months.joinToString("|") + "|setiembre"
    private fun monthOf(s: String) = months.indexOf(s).let { if (it < 0) 9 else it + 1 }
    private val days = mapOf("lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5, "sabado" to 6, "domingo" to 7)
    private fun withPunct(raw: String, s: String): String {
        val words = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return s
        return Regex(words.joinToString("[\\s,;.:]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE).find(raw)?.value ?: s
    }
    private fun dayName(d: Int) = DayOfWeek.of(d).getDisplayName(TextStyle.FULL, es)

    // ------------------------------------------------------------ preprocesado
    private val abbrev = mapOf(
        "q" to "que", "k" to "que", "ke" to "que", "xq" to "porque", "pq" to "porque", "porq" to "porque", "tb" to "también", "tmb" to "también",
        "x" to "por", "d" to "de", "ola" to "hola", "olaa" to "hola", "grax" to "gracias", "grcs" to "gracias", "porfa" to "por favor", "plis" to "por favor",
        "aki" to "aquí", "dnd" to "dónde", "cdo" to "cuando", "msj" to "mensaje", "finde" to "fin de semana", "tqm" to "te quiero mucho", "tq" to "te quiero",
        "bss" to "besos", "nse" to "no sé", "nose" to "no sé", "toy" to "estoy", "ta" to "está", "vdd" to "verdad", "salu2" to "saludos",
    )

    /** Arregla abreviaturas de chat y aplica tus sinónimos («cuando digo peque me refiero a Lucía»). */
    fun preprocess(raw: String): String {
        var r = raw.split(' ').joinToString(" ") { w ->
            val core = w.trim('?', '¿', '!', '¡', ',', '.')
            val rep = abbrev[core.lowercase(es)]
            if (rep != null && core.isNotEmpty()) w.replace(core, rep) else w
        }
        mem.lists["alias"]?.forEach { e ->
            val (k, v) = e.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            if (k.isNotBlank() && v.isNotBlank()) r = r.replace(Regex("(?i)(?<![\\p{L}])" + Regex.escape(k) + "(?![\\p{L}])"), v)
        }
        return r
    }

    /** Se llama con cada mensaje: contadores del día, bromas internas y personalidad. */
    fun onMessage(t: String, previousPet: String?, today: LocalDate) {
        val d = today.toEpochDay().toInt()
        if (mem.count("dayStamp") != d) { mem.counters["dayStamp"] = d; listOf("dayMsgs", "dayGames0", "dayTaught0", "dayMission").forEach { mem.counters.remove(it) }
            mem.counters["dayGames0"] = mem.count("games"); mem.counters["dayTaught0"] = mem.count("taught") }
        mem.inc("dayMsgs")
        if (mem.count("firstDay") == 0) mem.counters["firstDay"] = d
        if (previousPet != null && Regex("^(?:ja(?:ja)+|je(?:je)+|ji(?:ji)+|xd+|me meo|que risa|me parto|lol|buenisimo)\\b").containsMatchIn(t) && previousPet.length in 10..200)
            mem.list("bromas").let { if (previousPet !in it) it += previousPet }
    }

    /** Saluda como tú le saludas. */
    fun greetBack(t: String): String? = when {
        t.startsWith("holi") -> "¡Holiii"
        t.startsWith("buenas") -> "¡Buenaaas"
        t.startsWith("ey") || t.startsWith("hey") -> "¡Eyyy"
        t.startsWith("que pasa") -> "¡Qué pasa"
        else -> null
    }

    /** Personalidad elegida: 0 normal, 1 payaso, 2 sabio, 3 tímido, 4 aventurero. */
    private val personalities = listOf("normal", "payaso", "sabio", "timido", "aventurero")
    fun flavor(text: String, level: Int): String {
        val p = mem.count("personality")
        if (rnd.nextInt(if (p == 0) 9 else 4) != 0) return text
        val add = when (p) {
            1 -> listOf(" 🤡 ¡Tachán!", " (¡ba-dum-tss! 🥁)", " ¿Pillas el chiste? 😜").random(rnd)
            2 -> listOf(" 🦉 Como dice el sabio ajolote: «poco a poco se nada lejos».", " 📜 Mmm, interesante reflexión.").random(rnd)
            3 -> listOf(" 👉👈", " …si te parece bien 🙈").random(rnd)
            4 -> listOf(" ¡A la aventura! 🧭", " ¿Exploramos algo nuevo hoy? 🗺️").random(rnd)
            else -> when {      // muletillas que cambian con el nivel
                level >= 8 -> " Glu, glu, como dicen los ajolotes veteranos 🫧"
                level >= 4 -> " ¡Branquias al poder! 🦎"
                else -> ""
            }
        }
        return text + add
    }

    // ------------------------------------------------------------ cuentos por capítulos
    private val story = listOf(
        "Capítulo 1 · La burbuja perdida 🫧\nEn el fondo del lago vivía Pipo, un ajolote muy curioso. Una mañana encontró una burbuja que no explotaba nunca y que brillaba como una linterna…",
        "Capítulo 2 · El mapa de algas 🌿\nDentro de la burbuja había un mapa dibujado con algas. Marcaba una «X» al otro lado del lago, justo donde vivía el viejo cangrejo Ramón…",
        "Capítulo 3 · El cangrejo Ramón 🦀\nRamón refunfuñó: «¿La X? Eso es la Cueva del Eco. Nadie vuelve igual de allí». Pero le guiñó un ojo y le regaló una concha que silbaba…",
        "Capítulo 4 · La Cueva del Eco 🕳️\nEn la cueva, cada cosa que Pipo decía volvía multiplicada. Dijo «hola» y le respondieron cien «holas». Dijo «tengo miedo»… y la cueva contestó «yo también»…",
        "Capítulo 5 · El secreto 💎\nAl fondo había otro ajolote, pequeñito y solo, que había llenado la cueva de ecos para sentirse acompañado. La burbuja brillante era suya: la había soltado para pedir ayuda…",
        "Capítulo 6 · Amigos para siempre 💖\nPipo lo llevó a casa. Ahora el lago tiene dos ajolotes curiosos, un cangrejo menos gruñón y una burbuja que solo brilla cuando alguien necesita un amigo. Fin 🌙",
    )

    // ------------------------------------------------------------ entrada principal
    fun skills(t: String, raw: String, orig: (MatchResult, Int) -> String, level: Int, today: LocalDate = LocalDate.now()): Reply? {
        // 🔤 sinónimos
        Regex("^cuando (?:digo|diga|escribo) (.+?) me refiero (?:a la |al |a los |a las |a )(.+)$").find(t)?.let { m ->
            val k = orig(m, 1).trim(); val v = orig(m, 2).trim()
            mem.list("alias").removeAll { it.substringBefore('=').equals(k, true) }
            mem.list("alias") += "$k=$v"
            return Reply("🔤 ¡Entendido! Cuando digas «$k» sabré que hablas de «$v».", Mood.HAPPY, 4)
        }

        // 🎭 personalidad
        Regex("^(?:se|ponte|cambia tu personalidad a|personalidad|quiero que seas|modo|activa el modo) (?:mas )?(normal|payaso|gracioso|sabio|timido|aventurero)$").find(t)?.let { m ->
            val p = when (m.groupValues[1]) { "payaso", "gracioso" -> 1; "sabio" -> 2; "timido" -> 3; "aventurero" -> 4; else -> 0 }
            mem.counters["personality"] = p
            return Reply(when (p) {
                1 -> "🤡 ¡Modo payaso activado! Prepárate para chistes malísimos."
                2 -> "🦉 Modo sabio. Hablaré con calma y profundidad… glu."
                3 -> "👉👈 Vale… intentaré no molestar mucho…"
                4 -> "🧭 ¡Modo aventurero! Todo es una expedición."
                else -> "🙂 Vuelvo a ser yo, sin más."
            }, Mood.EXCITED, 1)
        }

        // 📖 cuentos por capítulos
        if (has(t, "sigue el cuento", "siguiente capitulo", "continua el cuento", "otro capitulo", "cuento por capitulos", "la historia de pipo")) {
            val ch = mem.count("storyCh")
            if (ch >= story.size) { mem.counters["storyCh"] = 0; return Reply("📖 ¡Ya terminamos la historia de Pipo! ¿La empezamos otra vez? Di «sigue el cuento».", Mood.HAPPY, 0) }
            mem.counters["storyCh"] = ch + 1
            return Reply("📖 " + story[ch] + if (ch + 1 < story.size) "\n(Di «sigue el cuento» para el siguiente capítulo)" else "", Mood.LOVE, 2)
        }

        // 🧠 qué has aprendido esta semana / cómo lo sabes
        if (has(t, "que has aprendido esta semana", "que aprendiste esta semana", "resumen de lo aprendido")) {
            val from = today.toEpochDay() - 6
            val l = mem.lists["aprendido"].orEmpty().mapNotNull { e -> e.split('|', limit = 2).takeIf { it.size == 2 }?.let { it[0].toLongOrNull() to it[1] } }
                .filter { (it.first ?: 0) >= from }.map { it.second }.distinct()
            return if (l.isEmpty()) Reply("Esta semana aún no me has enseñado nada… ¡enséñame algo! 🤓", Mood.CURIOUS, 0)
            else Reply("🧠 Esta semana he aprendido (${l.size}):\n" + l.takeLast(12).joinToString("\n") { "• $it" }, Mood.EXCITED, 1)
        }
        if (has(t, "como lo sabes", "de donde lo has sacado", "de donde sacas eso", "quien te lo ha dicho", "cual es tu fuente")) {
            return Reply(when (lastSource) {
                "kn" -> "📚 De mi enciclopedia de bolsillo, que viene conmigo y funciona sin internet."
                "you" -> "🫵 ¡Me lo enseñaste tú! Lo tengo guardado en mi memoria."
                "claude" -> "🧠 Se lo pregunté a Claude (con tu clave y conexión) y me lo guardé."
                "llm" -> "🤖 Lo pensé con el cerebro local que descargaste. Puede equivocarse, ¡compruébalo!"
                else -> "🤔 Lo deduje yo solito… o me lo inventé un poco. Si es importante, compruébalo 😅"
            }, Mood.HAPPY, 0)
        }

        // ➗ mates explicadas
        Regex("(?:explicame|explica|como se hace|paso a paso) (\\d{1,4}) ?(x|por|\\*|mas|\\+|menos|-) ?(\\d{1,4})").find(t)?.let { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[3].toInt()
            return Reply(when (m.groupValues[2]) {
                "x", "por", "*" -> {
                    val tens = b / 10 * 10; val units = b % 10
                    if (tens == 0) "✖️ $a × $b: suma $a, $b veces: " + List(b) { a }.joinToString(" + ") + " = ${a * b}"
                    else "✖️ $a × $b = $a × $tens + $a × $units\n= ${a * tens} + ${a * units}\n= ${a * b} ✅"
                }
                "mas", "+" -> "➕ $a + $b: primero las decenas (${a / 10 * 10} + ${b / 10 * 10} = ${a / 10 * 10 + b / 10 * 10}), luego las unidades (${a % 10} + ${b % 10} = ${a % 10 + b % 10}).\nTotal: ${a + b} ✅"
                else -> "➖ $a − $b: quita primero ${b / 10 * 10} (queda ${a - b / 10 * 10}) y luego ${b % 10}.\nResultado: ${a - b} ✅"
            }, Mood.HAPPY, 2)
        }

        // 🗓️ horario semanal
        Regex("^(?:los|cada) (lunes|martes|miercoles|jueves|viernes|sabado|domingo)s? (?:tengo|hago|voy a|me toca) (.+)$").find(t)?.let { m ->
            val d = days.getValue(m.groupValues[1]); val what = orig(m, 2).trim().take(80)
            if (what.split(' ').size > 10) return@let
            mem.list("horario") += "$d|$what"
            return Reply("🗓️ Apuntado en tu horario: los ${dayName(d)} → $what. Pregúntame «¿qué tengo hoy?».", Mood.HAPPY, 3)
        }
        Regex("^que (?:tengo|me toca|hay) (?:hoy|manana|el (lunes|martes|miercoles|jueves|viernes|sabado|domingo))$").find(t)?.let { m ->
            val d = when { m.groupValues[1].isNotEmpty() -> days.getValue(m.groupValues[1]); t.contains("manana") -> today.plusDays(1).dayOfWeek.value; else -> today.dayOfWeek.value }
            val items = mem.lists["horario"].orEmpty().filter { it.startsWith("$d|") }.map { it.substringAfter('|') }
            val dates = mem.dates.filter { e -> val x = if (t.contains("manana")) today.plusDays(1) else today; m.groupValues[1].isEmpty() && x.monthValue == e.value.first && x.dayOfMonth == e.value.second }.keys
            if (items.isEmpty() && dates.isEmpty()) return Reply("🗓️ No tengo nada apuntado para el ${dayName(d)}. Dime «los ${dayName(d)} tengo…».", Mood.CURIOUS, 0)
            return Reply("🗓️ El ${dayName(d)}:\n" + (items.map { "• $it" } + dates.map { "• 🎂 $it" }).joinToString("\n"), Mood.HAPPY, 1)
        }
        if (has(t, "borra mi horario", "borra el horario")) { mem.lists.remove("horario"); return Reply("🗓️ Horario borrado.", Mood.NEUTRAL, 1) }

        // 🗂️ tarjetas de estudio
        Regex("^\\s*(?:tarjeta|nueva tarjeta|flashcard)\\s*:?\\s*(.+?)\\s*=\\s*(.+)$", RegexOption.IGNORE_CASE).find(raw.trim())?.let { m ->
            val q = m.groupValues[1].trim(); val a = m.groupValues[2].trim()
            mem.list("tarjetas") += "$q=$a"
            return Reply("🗂️ Tarjeta guardada (${mem.list("tarjetas").size}): «$q» → «$a». Di «repasar tarjetas» para estudiar.", Mood.HAPPY, 3)
        }
        if (has(t, "repasar tarjetas", "repasa mis tarjetas", "estudiar tarjetas", "examiname de mis tarjetas")) {
            if (mem.lists["tarjetas"].isNullOrEmpty()) return Reply("🗂️ No tienes tarjetas. Crea una así: «tarjeta: capital de Italia = Roma».", Mood.CURIOUS, 0)
            val g = Cards(); game = g
            return Reply("🗂️ ¡A repasar! Te pregunto 5.\n" + nextCard(g), Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "borra las tarjetas", "borra mis tarjetas")) { mem.lists.remove("tarjetas"); return Reply("🗂️ Tarjetas borradas.", Mood.NEUTRAL, 1) }

        // 📸 álbum de recuerdos
        Regex("^(?:guarda este momento|guarda el recuerdo|guarda como recuerdo|quiero recordar(?: que)?|no quiero olvidar(?: que)?):? (.+)$").find(t)?.let { m ->
            val what = withPunct(raw, orig(m, 1)).take(160)
            mem.list("recuerdos") += "${today.toEpochDay()}|$what"
            return Reply("📸 Guardado en nuestro álbum de recuerdos: «$what» 💖", Mood.LOVE, 4, fx = Fx.HEARTS)
        }
        if (has(t, "mis recuerdos", "album de recuerdos", "nuestros recuerdos")) {
            val l = mem.lists["recuerdos"].orEmpty()
            if (l.isEmpty()) return Reply("📸 El álbum está vacío. Dime «guarda este momento: …».", Mood.CURIOUS, 0)
            return Reply("📸 Nuestro álbum:\n" + l.takeLast(10).joinToString("\n") { e ->
                val d = e.substringBefore('|').toLongOrNull()?.let { LocalDate.ofEpochDay(it) }
                "• ${d?.let { "${it.dayOfMonth} de ${months[it.monthValue - 1]}: " } ?: ""}${e.substringAfter('|')}"
            }, Mood.LOVE, 1)
        }

        // 🍳 recetas
        Regex("^(?:apunta la |guarda la )?receta de (.+?):? (?:se hace |es |lleva )?(.{12,})$").find(t)?.let { m ->
            val name = norm(m.groupValues[1]).take(40); val text = withPunct(raw, orig(m, 2)).take(400)
            mem.lists["receta:$name"] = arrayListOf(text)
            return Reply("🍳 Receta de ${orig(m, 1)} guardada. Pregúntame «¿cómo se hace ${orig(m, 1)}?».", Mood.HAPPY, 3)
        }
        Regex("^(?:como se hace|como hago|como se prepara|dime la receta de|receta de|receta del?) (?:la |el |los |las |un |una )?(.+)$").find(t)?.let { m ->
            val q = norm(m.groupValues[1])
            val e = mem.lists.entries.firstOrNull { it.key.startsWith("receta:") && (it.key.removePrefix("receta:").let { k -> k == q || k.contains(q) || q.contains(k) }) }
                ?: return@let
            return Reply("🍳 ${e.key.removePrefix("receta:").replaceFirstChar { it.uppercase() }}: ${e.value.firstOrNull().orEmpty()}", Mood.HAPPY, 1)
        }
        if (has(t, "mis recetas", "que recetas tienes", "que recetas sabes")) {
            val l = mem.lists.keys.filter { it.startsWith("receta:") }.map { it.removePrefix("receta:") }
            return if (l.isEmpty()) Reply("🍳 No tengo recetas. Dime «receta de tortilla: patatas, huevo, cebolla…».", Mood.CURIOUS, 0)
            else Reply("🍳 Tus recetas: ${l.joinToString(", ")}", Mood.HAPPY, 1)
        }

        // 📔 ánimo del mes y diario por fecha
        if (has(t, "como me he sentido este mes", "mi animo este mes", "resumen del mes", "como ha ido el mes")) {
            val from = today.toEpochDay() - 29
            val moods = mem.moodLog.filter { it.first >= from }
            if (moods.isEmpty()) return Reply("📔 Este mes no me has contado cómo te sentías. Dime «hoy me siento…».", Mood.CURIOUS, 0)
            val good = setOf("feliz", "contento", "contenta", "bien", "genial", "emocionado", "emocionada", "tranquilo", "tranquila")
            val g = moods.count { it.second in good }; val pct = g * 100 / moods.size
            val bar = "🟩".repeat((pct + 9) / 20) + "🟥".repeat(5 - (pct + 9) / 20)
            return Reply("📔 Este mes: ${moods.size} días apuntados · $pct % buenos $bar\nLo más frecuente: ${moods.groupingBy { it.second }.eachCount().maxByOrNull { it.value }?.key}", Mood.HAPPY, 1)
        }
        Regex("(?:que (?:senti|sentia|apunte|paso|hice)|como me sentia|como estaba) el (\\d{1,2}) de ($monthRe)").find(t)?.let { m ->
            val day = runCatching { LocalDate.of(today.year, monthOf(m.groupValues[2]), m.groupValues[1].toInt()) }.getOrNull()?.let { if (it.isAfter(today)) it.minusYears(1) else it }
                ?: return Reply("Esa fecha no existe 🤨", Mood.DIZZY, 0)
            val e = day.toEpochDay()
            val items = mem.moodLog.filter { it.first == e }.map { "😶 te sentías ${it.second}" } +
                mem.gratitude.filter { it.first == e }.map { "🙏 agradeciste ${it.second}" } +
                mem.lists["recuerdos"].orEmpty().filter { it.startsWith("$e|") }.map { "📸 ${it.substringAfter('|')}" }
            return if (items.isEmpty()) Reply("📔 No tengo nada apuntado del ${day.dayOfMonth} de ${months[day.monthValue - 1]}.", Mood.CURIOUS, 0)
            else Reply("📔 El ${day.dayOfMonth} de ${months[day.monthValue - 1]}:\n" + items.joinToString("\n") { "• $it" }, Mood.HAPPY, 1)
        }

        // 🏷️ notas con etiqueta y con recordatorio
        Regex("^(?:nota|apunta|anota) (?:de|en|para) (trabajo|casa|clase|ideas?|estudios|compras):? (.+)$").find(t)?.let { m ->
            val tag = m.groupValues[1].removeSuffix("s").let { if (it == "idea") "ideas" else it }
            val what = orig(m, 2).take(200)
            mem.notes += "[$tag] $what" to System.currentTimeMillis(); mem.inc("notesMade")
            return Reply("🏷️ Nota de $tag guardada: «$what». Di «notas de $tag» para verlas.", Mood.HAPPY, 2)
        }
        Regex("^(?:mis )?notas de (trabajo|casa|clase|ideas?|estudios|compras)$").find(t)?.let { m ->
            val tag = m.groupValues[1].removeSuffix("s").let { if (it == "idea") "ideas" else it }
            val l = mem.notes.filter { it.first.startsWith("[$tag]") }
            return if (l.isEmpty()) Reply("🏷️ No tienes notas de $tag.", Mood.CURIOUS, 0) else Reply("🏷️ Notas de $tag:\n" + l.joinToString("\n") { "• " + it.first.removePrefix("[$tag] ") }, Mood.HAPPY, 1)
        }
        Regex("^(?:apunta|anota)(?: que)? (.+?) y (?:recuerdamelo|avisame) (?:en|dentro de) (\\d+) ?(minutos?|min|horas?)$").find(t)?.let { m ->
            val what = orig(m, 1).take(200); val n = m.groupValues[2].toInt()
            val mins = (if (m.groupValues[3].startsWith("h")) n * 60 else n).coerceIn(1, 24 * 60)
            mem.notes += what to System.currentTimeMillis(); mem.inc("notesMade")
            return Reply("📝⏰ Apuntado «$what» y te lo recuerdo dentro de $mins min.", Mood.HAPPY, 3, PetAction.Remind(mins, what))
        }

        // 💞 vuestra historia
        if (has(t, "nuestra historia", "cuanto tiempo llevamos", "desde cuando nos conocemos", "nuestra amistad")) {
            val first = mem.count("firstDay").takeIf { it > 0 }?.let { LocalDate.ofEpochDay(it.toLong()) } ?: today
            val n = today.toEpochDay() - first.toEpochDay()
            return Reply("💞 Nuestra historia:\n• Nos conocemos desde el ${first.dayOfMonth} de ${months[first.monthValue - 1]} de ${first.year} ($n días)\n" +
                "• Me has enseñado ${mem.count("taught")} cosas y tengo ${mem.facts.size} datos tuyos\n• Hemos jugado ${mem.count("games")} partidas\n" +
                "• Logros: ${mem.achievements.size} · racha: ${mem.streak} días 🔥\n• Recuerdos en el álbum: ${mem.lists["recuerdos"]?.size ?: 0}\n¡Y lo que nos queda! 🦎", Mood.LOVE, 2, fx = Fx.HEARTS)
        }

        // 💧 recordatorio de agua
        if (Regex("(?:recuerdame|avisame)(?: de)? beber agua(?: cada (?:dos|2|pocas) horas)?$|(?:activa|pon) (?:el )?recordatorio de(?:l)? agua").containsMatchIn(t)) {
            mem.counters["water"] = 1
            return Reply("💧 ¡Hecho! Entre las 10 y las 20 h te recordaré beber agua cada 2 horas (nunca mientras duermes). Di «para el recordatorio de agua» para quitarlo.", Mood.HAPPY, 2)
        }
        if (has(t, "para el recordatorio de agua", "quita el recordatorio de agua", "desactiva el recordatorio de agua")) {
            mem.counters["water"] = 0; return Reply("💧 Recordatorio de agua desactivado.", Mood.NEUTRAL, 1)
        }

        // 😂 risas
        if (Regex("^(?:(?:ja|je|ji|ha){2,}|xd+|lol|me meo|que risa|me parto)$").matches(t) || (raw.isNotBlank() && raw.replace("😂", "").replace("🤣", "").isBlank()))
            return Reply(pick("¡Jajaja! 😂 Me encanta hacerte reír", "¡JIJIJI! 🤭 Me apunto esa para repetirla", "😆 ¡Soy un ajolote con gracia!"), Mood.EXCITED, 1)
        // 🎯 misiones diarias
        if (has(t, "misiones", "mision de hoy", "mision del dia", "retos de hoy")) return missions(today)
        return null
    }

    // ------------------------------------------------------------ misiones diarias
    private fun missionState(): List<Triple<String, Boolean, String>> = listOf(
        Triple("💬 Háblame 5 veces", mem.count("dayMsgs") >= 5, "${minOf(5, mem.count("dayMsgs"))}/5"),
        Triple("🎮 Juega 1 partida", mem.count("games") > mem.count("dayGames0"), ""),
        Triple("🧠 Enséñame algo nuevo", mem.count("taught") > mem.count("dayTaught0"), ""),
    )
    private fun missions(today: LocalDate): Reply {
        val st = missionState()
        val done = st.count { it.second }
        val reward = done == st.size && mem.count("dayMission") == 0
        if (reward) mem.counters["dayMission"] = 1
        return Reply("🎯 Misiones de hoy:\n" + st.joinToString("\n") { "${if (it.second) "✅" else "⬜"} ${it.first} ${it.third}".trim() } +
            if (reward) "\n🏆 ¡Todas completadas! +20 XP (y burbujas) 🎉" else if (done == st.size) "\n🏆 ¡Hoy ya lo has completado todo!" else "",
            if (reward) Mood.EXCITED else Mood.CURIOUS, if (reward) 20 else 0, fx = if (reward) Fx.CONFETTI else null)
    }

    // ------------------------------------------------------------ tarjetas
    private fun nextCard(g: Cards): String {
        val e = mem.lists["tarjetas"].orEmpty().random(rnd)
        g.q = e.substringBefore('='); g.a = e.substringAfter('=')
        return "${g.n + 1}/5 · ${g.q}?"
    }

    fun play(t: String): Reply? {
        val g = game as? Cards ?: return null
        if (Regex("^(para|basta|salir|me rindo|dejalo|paso)\\b").containsMatchIn(t)) { game = null; return Reply("🗂️ Vale. Llevabas ${g.ok} de ${g.n}.", Mood.HAPPY, 0) }
        if (t.split(' ').size > 8) return null
        val ans = norm(g.a)
        val right = t == ans || (ans.length > 3 && (t.contains(ans) || ans.contains(t) && t.length >= ans.length / 2))
        if (right) g.ok++; g.n++
        val prefix = if (right) "✅ ¡Bien! " else "❌ Era «${g.a}». "
        if (g.n >= 5) { game = null; mem.inc("games"); if (g.ok >= 4) mem.inc("wins"); return Reply("$prefix\n🏁 ${g.ok}/5. " + if (g.ok == 5) "¡Perfecto! 🌟" else "¡A seguir repasando!", if (g.ok >= 4) Mood.EXCITED else Mood.HAPPY, 2 + g.ok) }
        return Reply(prefix + nextCard(g), Mood.CURIOUS, 0)
    }

    // ------------------------------------------------------------ para los pensamientos espontáneos
    fun idle(today: LocalDate): String? {
        val opts = mutableListOf<String>()
        mem.lists["bromas"]?.takeIf { it.isNotEmpty() }?.let { opts += "¿Te acuerdas de cuando dije «${it.random(rnd).take(80)}»? Jajaja 😂" }
        // aniversarios: hace un mes / hace un año
        val anniversary = listOf(30L to "Hace un mes", 365L to "Hace un año")
        for ((ago, label) in anniversary) {
            val d = today.toEpochDay() - ago
            mem.lists["recuerdos"]?.firstOrNull { it.startsWith("$d|") }?.let { opts += "📸 $label guardamos este recuerdo: «${it.substringAfter('|')}» 💖" }
            mem.gratitude.firstOrNull { it.first == d }?.let { opts += "🙏 $label agradecías ${it.second}. ¡Qué bonito!" }
        }
        val st = missionState()
        if (st.any { !it.second } && rnd.nextInt(3) == 0) opts += "🎯 Hoy aún te quedan misiones. Di «misiones» y las vemos."
        return opts.randomOrNull(rnd)
    }

    /** Recuerda que esto lo aprendió hoy (para «¿qué has aprendido esta semana?»). */
    fun logLearned(label: String, today: LocalDate) { mem.list("aprendido") += "${today.toEpochDay()}|$label" }
}
