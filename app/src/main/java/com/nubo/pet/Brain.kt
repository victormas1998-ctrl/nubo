package com.nubo.pet

import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.random.Random

data class Ctx(val battery: Int, val dark: Boolean, val hour: Int, val level: Int, val history: List<ChatMsg>, val steps: Int = -1, val watched: List<String> = emptyList())

private val PUNCT = Regex("[¿?¡!.,;:\"'()«»]")
private val ES = Locale("es", "ES")

/** minúsculas, sin tildes, sin signos: "¿Dónde están mis LLAVES?" -> "donde estan mis llaves" */
fun norm(s: String): String = Normalizer.normalize(s.lowercase(ES), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "")
    .replace(PUNCT, " ")
    .replace(Regex("\\s+"), " ").trim()

private val ARTICLES = Regex("^(el|la|los|las|un|una|unos|unas|mi|mis|tu|tus|su|sus|del|al) ")
fun stripArt(s: String) = s.replace(ARTICLES, "").trim()

private val STOP = setOf("como", "para", "esta", "estan", "esto", "pero", "porque", "cual", "cuales", "donde",
    "quien", "sobre", "tiene", "tienen", "hace", "puedes", "sabes", "dime", "algo", "muy", "mucho", "este", "eso")

/**
 * El cerebro propio de Nubo: funciona 100% sin conexión.
 * Entiende frases en español, aprende datos, objetos, lugares y gustos, y si hay un modelo local
 * (LocalLlm) lo usa para preguntas abiertas, dándole como contexto lo que ya ha aprendido.
 */
class Brain(private val mem: Memory, private val llm: LocalLlm, private val knowledge: List<KnowEntry> = emptyList()) {
    /** Si está configurado (clave de API + internet), Nubo puede pedirle ayuda a Claude: (pregunta, contexto) -> respuesta. */
    var askClaude: (suspend (String, String) -> String?)? = null
    private var msgCount = 0
    private var pendingMsg = 0
    /** Clave que espera respuesta del usuario: solo vale para el mensaje SIGUIENTE a la pregunta. */
    private var pending: String? = null
        set(v) { field = v; if (v != null) pendingMsg = msgCount }
    private var lastTopic: String? = null         // de qué hablamos lo último (para «¿y eso?», «cuéntame más»)
    private var lastCat: String? = null
    private var pendingTopic: String? = null      // texto original de esa pregunta
    private val rnd = Random(System.nanoTime())
    /** Habilidades y juegos extra (notas, compra, tareas, conversores, ahorcado, tres en raya…). */
    private val extras = Extras(mem, rnd)
    /** Tanda 2: personas, fechas, hábitos, inglés, divisas, juegos de palabras… */
    private val extras2 = Extras2(mem, rnd)
    /** Tanda 4: sinónimos, personalidad, cuentos, horario, tarjetas, recuerdos, recetas, misiones… */
    private val extras3 = Extras3(mem, rnd)
    /** Tanda 7: objetos por sitio, prestados, series, música, bienestar, utilidades y más juegos. */
    private val extras4 = Extras4(mem, rnd)
    /** Tanda 10: el tiempo, país, recordatorios con fecha y diarios, objetivos, postales… */
    private val extras5 = Extras5(mem, rnd)
    fun pronunciation() = extras5.pronunciation()
    private var lastText: String? = null
    /** Fechas de otras personas que son hoy (para avisos). */
    fun todaysDates() = extras2.todaysDates()

    suspend fun respond(rawIn: String, ctx: Ctx): Reply {
        val raw = extras3.preprocess(rawIn)
        val t0 = norm(raw)
        val today = java.time.LocalDate.now()
        extras3.onMessage(t0, lastText, today)
        msgCount++
        if (pending != null && msgCount - pendingMsg > 1) pending = null   // la pregunta ya caducó
        if (Regex("^(?:repite|repitelo|que has dicho|como dices|no te he oido|no te he entendido|perdona que|como)$").matches(t0) && lastText != null)
            return Reply("Decía: " + lastText!!, Mood.HAPPY, 0)
        val before = mem.facts.keys.toSet()
        val objBefore = HashMap(mem.objects)
        // «¿y cuántos habitantes tiene?» → se refiere a lo último de lo que hablamos
        val follow = if (lastTopic != null && Regex("^y (que|cual|cuanto|cuantos|cuantas|donde|cuando|como|quien|por que)\\b").containsMatchIn(t0)) "$raw de $lastTopic" else raw
        var r = respondInner(follow, ctx)
        // historial de dónde estuvo cada objeto
        objBefore.forEach { (k, v) -> val now = mem.objects[k]; if (now != null && now != v) mem.list("objhist:${norm(k)}").let { if (it.lastOrNull() != v) it += v } }
        (r.action as? PetAction.Alarm)?.let { a -> mem.list("alarmas") += "%02d:%02d · %s".format(a.hour, a.minute, java.time.LocalDate.now()) }
        // lo último que aprendió (por si le dices «no, eso está mal»)
        (mem.facts.keys - before).forEach { k -> extras3.logLearned(mem.facts[k]?.topic ?: k, today) }
        (mem.facts.keys - before).lastOrNull()?.let { extras2.lastLearned = it }
        // de dónde salió la respuesta (para «¿cómo lo sabes?»)
        when {
            r.text.contains("Le he preguntado a Claude") || r.text.contains("Claude me enseñó") -> extras3.lastSource = "claude"
            r.text.contains("enciclopedia") || r.text.startsWith("📚") || r.text.startsWith("🤓") -> extras3.lastSource = "kn"
            r.text.contains("enseñaste") || r.text.startsWith("¡Fácil!") || r.text.contains("¡Las tengo!") -> extras3.lastSource = "you"
        }
        val inGame = game != null || extras.game != null || extras2.game != null || extras3.game != null || extras4.game != null
        if (r.mood != Mood.SAD && r.mood != Mood.DIZZY && !inGame && '\n' !in r.text && r.text.length < 110) r = r.copy(text = extras3.flavor(r.text, ctx.level))
        // mayúsculas a gritos: lo comenta de vez en cuando
        val letters = raw.filter { it.isLetter() }
        if (letters.length >= 10 && letters.all { it.isUpperCase() } && rnd.nextInt(3) == 0)
            r = r.copy(text = "¡Uy, cuántas mayúsculas! 😅 ¿Emoción o enfado? " + r.text)
        extras2.lateNightNote(ctx.hour, today)?.let { r = r.copy(text = r.text + it) }
        lastText = r.text
        return r
    }
    private fun pick(vararg o: String) = o[rnd.nextInt(o.size)]

    /** Frase original con mayúsculas y tildes alineada palabra a palabra con la normalizada. */
    private class Input(val raw: String) {
        val t = norm(raw)
        val words = raw.replace(PUNCT, " ").trim().split(Regex("\\s+"))
        fun g(m: MatchResult, i: Int, base: String = t): String {
            val r = m.groups[i]?.range ?: return ""
            if (r.isEmpty()) return ""
            if (base.split(' ').size != words.size) return base.substring(r.first, r.last + 1)
            val before = base.substring(0, r.first).trim().let { if (it.isEmpty()) 0 else it.split(' ').size }
            val count = base.substring(r.first, r.last + 1).trim().split(' ').size
            if (before >= words.size) return base.substring(r.first, r.last + 1)
            return words.subList(before, min(words.size, before + count)).joinToString(" ")
        }
    }

    private val curiosities = listOf(
        Triple("tu comida favorita", "Tu comida favorita", "¿Cuál es tu comida favorita? Quiero saberlo todo 🍕"),
        Triple("tu musica favorita", "Tu música favorita", "¿Qué música te gusta? Así sé qué tararear 🎵"),
        Triple("tu animal favorito", "Tu animal favorito", "¿Cuál es tu animal favorito? (Di que yo, porfa 🥺)"),
        Triple("tu ciudad", "Tu ciudad", "¿En qué ciudad vives? Me gusta saber por dónde paseamos 🏙️"),
        Triple("tu trabajo", "A lo que te dedicas", "¿A qué te dedicas? ¿Estudias, trabajas… eres espía? 🕵️"),
        Triple("tu pelicula favorita", "Tu peli favorita", "¿Cuál es tu peli favorita? 🎬"),
        Triple("tu color favorito", "Tu color favorito", "¿Cuál es tu color favorito? Igual me pinto de ese color 🎨"),
        Triple("tu hobby", "Tu hobby", "¿Qué te gusta hacer en tu tiempo libre?"),
        Triple("tu cumpleanos", "Tu cumpleaños", "¿Cuándo es tu cumpleaños? ¡Para no olvidarlo! 🎂"),
        Triple("tu deporte favorito", "Tu deporte favorito", "¿Te gusta algún deporte? Yo soy campeón de nadar quieto 🏊"),
        Triple("tu serie favorita", "Tu serie favorita", "¿Qué serie estás viendo ahora? 📺"),
        Triple("tu libro favorito", "Tu libro favorito", "¿Cuál es el mejor libro que has leído? 📚"),
        Triple("tu juego favorito", "Tu juego favorito", "¿A qué videojuego juegas más? 🎮"),
        Triple("tu mascota", "Tu mascota", "¿Tienes alguna mascota de verdad (además de mí)? 🐶"),
        Triple("tu superpoder", "El superpoder que querrías", "Si pudieras tener un superpoder, ¿cuál sería? 🦸"),
        Triple("tu viaje sonado", "El viaje de tus sueños", "¿A qué sitio del mundo te gustaría viajar? ✈️"),
        Triple("tu mejor amigo", "Tu mejor amigo", "¿Cómo se llama tu mejor amigo o amiga? 🤝"),
        Triple("tu cancion favorita", "Tu canción favorita", "¿Qué canción no te cansas de escuchar? 🎧"),
        Triple("lo que te hace feliz", "Lo que te hace feliz", "¿Qué es lo que más feliz te hace? 💖"),
        Triple("lo que te da miedo", "Lo que te da miedo", "¿Hay algo que te dé miedo? Prometo no contárselo a nadie 🤫"),
        Triple("tu sueno de futuro", "Tu sueño para el futuro", "¿Qué te gustaría conseguir en la vida? 🌟"),
        Triple("tu plato que cocinas", "Lo que mejor cocinas", "¿Qué es lo que mejor cocinas? 🍳"),
        Triple("tu estacion favorita", "Tu estación favorita", "¿Prefieres verano, otoño, invierno o primavera? 🍂"),
        Triple("tu palabra favorita", "Tu palabra favorita", "¿Cuál es tu palabra favorita? ¡Quiero coleccionarla! 🔤"),
    )

    /** Siguiente pregunta de curiosidad sin hacer (o null si ya lo sabe todo de ti). */
    private fun nextCuriosity() = curiosities.firstOrNull { it.first !in mem.asked && it.first !in mem.facts }
    private fun askCuriosity(prefix: String): String? = nextCuriosity()?.let { c ->
        mem.asked += c.first; pending = c.first; prefix + c.third
    }

    private val jokes = listOf(
        "—¿Qué le dice un pez a otro?\n—Nada, nada 🐟",
        "¿Por qué el libro de mates está triste? Porque tiene muchos problemas 📘",
        "¿Qué hace una abeja en el gimnasio? ¡Zumba! 🐝",
        "¿Cuál es el café más peligroso? El ex-preso ☕",
        "¿Qué le dice una iguana a su hermana gemela? Somos iguanitas 🦎",
        "¿Cómo se despiden los químicos? Ácido un placer 🧪",
        "¿Qué le dice un semáforo a otro? No me mires, que me estoy cambiando 🚦",
        "¿Por qué las focas miran hacia arriba? ¡Porque ahí están los focos! 🦭",
        "—Doctor, me siento como una cabra.\n—¿Desde cuándo?\n—Desde que era un chivito 🐐",
        "¿Qué hace un ajolote en una fiesta? ¡Regenera el ambiente! 🦎🎉",
        "¿Por qué los ajolotes no juegan al póker? Porque siempre se les ven las branquias 🃏",
        "¿Qué dice un ajolote antes de un examen? ¡Branquias a la obra! 📚",
        "¿Cómo se llama un ajolote mago? ¡Abracadajolote! 🪄",
        "¿Qué le dijo el ajolote al pez? Tranqui, que yo me regenero 😎",
        "¿Por qué el ajolote sonríe siempre? Porque nadie le ha contado los lunes 📅",
        "¿Qué le dice un pez a su novia? Eres la perla de mi océano 🦪",
        "¿Cuál es el pez más divertido? El pez payaso, que no para de hacer el ganso 🤡",
        "¿Qué hace un pulpo en un banco? Sacar dinero con todas las manos 🐙",
        "¿Por qué los peces no van al colegio? Porque ya están en un banco 🐟",
        "—Mamá, ¿los peces duermen?\n—Sí, hijo, pero con un ojo abierto… y el otro también 👀",
        "¿Qué le dice una ola a otra? ¡Nos vemos en la orilla! 🌊",
        "¿Cuál es el animal más antiguo? La cebra, porque está en blanco y negro 🦓",
        "¿Qué le dijo un techo a otro? Techo de menos 🏠",
        "¿Qué le dice una impresora a otra? ¿Esa hoja es tuya o es impresión mía? 🖨️",
        "¿Cuál es el colmo de un jardinero? Que su novia le deje plantado 🌱",
        "¿Qué hace una vaca pensando? Leche concentrada 🐄",
        "¿Por qué el tomate no toma té? Porque es tomate 🍅",
        "¿Qué le dice un gusano a otro? Me voy a dar una vuelta a la manzana 🍎",
        "¿Qué le dice el 0 al 8? Bonito cinturón 0️⃣",
        "¿Cómo se dice pañuelo en japonés? Saka-moko 🤧",
        "¿Cuál es el colmo de un electricista? Que su mujer se llame Luz y sus hijos le sigan la corriente 💡",
        "¿Qué le dijo la luna al sol? Tan grande y no te dejan salir de noche 🌙",
        "¿Por qué la escoba está feliz? Porque ha barrido en los exámenes 🧹",
        "¿Qué hace un perro con un taladro? Taladrando 🐕",
        "¿Cómo se queda un mago después de comer? Magordito 🎩",
        "¿Qué le dice un cable a otro? Somos los intocables ⚡",
        "¿Qué le dijo el pato a la pata? Vamos a empatarnos 🦆",
        "¿Cuál es el café más rápido? El exprés ☕💨",
        "¿Qué le dice un jardinero a otro? Disfrutemos mientras podamos 🌳",
    )

    private val funFacts = listOf(
        "¿Sabías que los pulpos tienen tres corazones? Yo tengo uno, pero de píxeles 💙",
        "Las abejas pueden aprender a reconocer caras humanas. Como yo la tuya 🐝",
        "Un día en Venus dura más que un año en Venus. Vaya lío de calendario 🪐",
        "Los flamencos son rosas por lo que comen. Si como arándanos… ¿me pondré morado? 🦩",
        "La miel casi no caduca: se ha encontrado miel comestible en tumbas egipcias 🍯",
        "Las nutrias se dan la mano para dormir y no separarse 🦦",
        "El corazón de una ballena azul pesa como un coche pequeño 🐋",
        "Los plátanos son bayas… pero las fresas no 🍌",
        "Un rayo está más caliente que la superficie del Sol ⚡",
    )

    // ---------- patrones (sobre texto normalizado) ----------
    private val reGreet = Regex("^(hola|buenas|hey|ey|holi|buenos dias|buenas tardes|que tal|que tal estas)( nubo)?$")
    private val reGreetPrefix = Regex("^(hola|hey|ey|holi|buenos dias|buenas tardes|buenas(?! noches| tardes| dias))( nubo)? ")
    private val reName = Regex("(?:me llamo|mi nombre es|llamame) (.+)$")
    private val reRename = Regex("^(?:te (?:voy a )?llamare?|te llamaras|tu nombre (?:es|sera|va a ser)) (.+)$")
    private val reTeach = Regex("^(?:aprende|recuerda|apunta|memoriza|sabias) que (.+?) (es|son|significa|era|fue|tiene|tienen|vive|viven) (.+)$")
    private val reMy = Regex("^mi (.+?) (es|son|se llama) (.+)$")
    private val reLike = Regex("^me (?:gusta|gustan|encanta|encantan|flipa|flipan) (.+)$")
    private val reParked = Regex("^(?:he aparcado|aparque|deje el coche|he dejado el coche|deje la moto|he dejado la moto)(?: aqui)?$")
    private val reSavePlace = Regex("^(?:guarda|recuerda|apunta|marca) (?:este sitio|este lugar|esta ubicacion|aqui|donde estoy)(?: como| que es| que aqui esta| que aqui)? ?(.*)$")
    private val reObjPut = Regex("^(?:recuerda que |apunta que )?(?:he dejado|deje|puse|he puesto|guarde|he guardado|dejo|meti|he metido) (.+?) (en|encima de|debajo de|dentro de|junto a|detras de|al lado de) (.+)$")
    private val reWhere = Regex("^donde (?:estan|esta|deje|he dejado|puse|he puesto|guarde|he guardado|meti|aparque|he aparcado) ?(.*)$")
    private val reObjIs = Regex("^(?:recuerda que |apunta que )?(.+?) (?:esta|estan) (en|encima de|debajo de|dentro de|junto a|detras de|al lado de) (.+)$")
    private val reGo = Regex("^(?:llevame|guiame|acompaname|como (?:voy|llego)|vamos|quiero ir) (?:a|al|a la|hasta|hacia|para) (.+)$")
    private val reSearch = Regex("^(?:busca|buscame|encuentra|encuentrame|abre en maps) (.+?)(?: en (?:google )?maps)?$")
    private val reCalc = Regex("^(?:cuanto es|cuanto son|calcula|cuanto da|resuelve) ([0-9+\\-*/x(). ]+)$")
    private val reWhat = Regex("^(?:que|quien|quienes|cual|cuales) (?:es|son|era|eran|fue|fueron) (.+)$")
    private val reAbout = Regex("^(?:que sabes (?:de|sobre)|hablame (?:de|sobre)|explicame|dime algo (?:de|sobre)) (.+)$")

    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }

    private suspend fun respondInner(raw: String, ctx: Ctx): Reply {
        val inp = Input(raw)
        val t = inp.t
        if (t.isEmpty()) return Reply("¿Mmm? 👀", Mood.CURIOUS, 0)
        // "Hola, ¿qué es el sol?" -> saluda y responde a lo demás
        reGreetPrefix.find(t)?.let { m ->
            val n = m.value.trim().split(' ').size
            val rest = inp.words.drop(n).joinToString(" ")
            if (inp.words.size > n && norm(rest) != norm(mem.look.name) && norm(rest) != "nubo") {
                val rest = respond(inp.words.drop(n).joinToString(" "), ctx)
                return rest.copy(text = "¡Hola! " + rest.text)
            }
        }
        Safety.check(t)?.let { pending = null; return it }
        countInterests(t)
        if (extras4.game != null) extras4.play(t)?.let { return it }
        else if (extras3.game != null) extras3.play(t)?.let { return it }
        else if (extras2.game != null) extras2.play(t)?.let { return it }
        else if (extras.game != null) extras.play(t)?.let { return it }
        else game?.let { g -> playGame(g, t, raw)?.let { return it } }
        val before = game
        skills(inp, ctx)?.let { r ->
            if (game != null && game !== before) { extras.stop(); extras2.stop(); extras3.stop(); extras4.stop() }   // empezó un juego del cerebro: se acaban los demás
            return r
        }
        Regex("^(?:preguntale a claude|pregunta a claude|claude|consulta a claude|busca en internet)(?: que| sobre| si)? (.+)$").find(t)?.let { m ->
            val q = inp.g(m, 1)
            return viaClaude(q, ctx, explicit = true) ?: Reply("No puedo hablar con Claude ahora 📵 Necesito internet y una clave de API (en «Estilo» → «Ayuda de Claude»).", Mood.SAD, 0)
        }

        // --- contexto: «¿y eso qué es?», «cuéntame más», «¿por qué?» se refieren a lo último que hablamos
        if (Regex("^(y eso|eso que es|que es eso|y eso que es|cuentame mas|dime mas|y que mas|explicamelo|explicame eso|mas sobre eso|sigue|continua|y por que|por que)$").matches(t)) {
            val topic = lastTopic
            if (topic != null) {
                val cat = lastCat
                val more = knowledge.filter { cat != null && it.cat == cat && it.keys.first() != topic }.shuffled(rnd).firstOrNull()
                askLlm("Cuéntame algo más sobre $topic", ctx)?.let { return it }
                viaClaude("Cuéntame un dato más sobre $topic", ctx)?.let { return it }
                if (more != null) { lastTopic = more.keys.first(); return Reply("Sobre «$topic» no sé mucho más… ¡pero de lo mismo te cuento esto! " + more.answer, Mood.CURIOUS, 2, fx = Fx.STARS) }
                pending = norm(topic); pendingTopic = topic
                return Reply("¡Es todo lo que sé de «$topic»! 🤓 ¿Me cuentas tú algo más? Lo guardo.", Mood.CURIOUS, 1)
            }
        }
        // --- cumpleaños con fecha: te felicitará ese día
        Regex("(?:mi cumple(?:anos)? es|naci|cumplo anos) (?:el )?(\\d{1,2}) de (enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)").find(digits(t).let { allDigits(it) })?.let { m ->
            val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
            val month = (months.indexOf(m.groupValues[2]).takeIf { it >= 0 } ?: 8) + 1
            val day = m.groupValues[1].toInt().coerceIn(1, 31)
            mem.counters["bdayDay"] = day; mem.counters["bdayMonth"] = month
            mem.facts["tu cumpleanos"] = Fact("tu cumpleaños", "es el $day de ${m.groupValues[2]}")
            mem.inc("taught")
            return Reply("🎂 ¡Apuntado: el $day de ${m.groupValues[2]}! Ese día seré el primero en felicitarte 🎉", Mood.EXCITED, 10, fx = Fx.CONFETTI)
        }
        // --- planes que te importan: te preguntará qué tal después
        Regex("(?:^|\\b)(manana|pasado manana|esta tarde|esta noche|hoy|el lunes|el martes|el miercoles|el jueves|el viernes|el sabado|el domingo)? ?(?:tengo|voy a tener|me toca) (?:un |una |el |la |mi )?(examen|entrevista|partido|cita|viaje|medico|dentista|reunion|concierto|presentacion|competicion|carrera|operacion|boda|fiesta|clase de [a-z]+|prueba)").find(t)?.let { m ->
            val whenW = m.groupValues[1]; val what = m.groupValues[2]
            val today = java.time.LocalDate.now()
            val days = mapOf("lunes" to 1, "martes" to 2, "miercoles" to 3, "jueves" to 4, "viernes" to 5, "sabado" to 6, "domingo" to 7)
            val eventDay = when {
                whenW == "pasado manana" -> today.plusDays(2)
                whenW == "manana" -> today.plusDays(1)
                whenW.startsWith("el ") -> { val d = days[whenW.removePrefix("el ")] ?: 1; var x = today.plusDays(1); while (x.dayOfWeek.value != d) x = x.plusDays(1); x }
                else -> today
            }
            mem.followUps.removeAll { it.first == what }
            mem.followUps += what to eventDay.plusDays(if (whenW in setOf("hoy", "esta tarde", "esta noche", "")) 1 else 1).toEpochDay()
            val luck = if (what in setOf("fiesta", "concierto", "viaje", "boda")) "¡Qué bien! ¡Disfrútalo mucho! 🎉" else "¡Mucha suerte! 🍀 Tú puedes."
            return Reply("$luck Me lo apunto y luego te pregunto qué tal tu $what 😉", Mood.EXCITED, 4, fx = Fx.STARS)
        }

        reName.find(t)?.let { m ->
            val n = inp.g(m, 1).replaceFirstChar { it.uppercase() }
            mem.userName = n
            return Reply(pick("¡Encantado, $n! Ya no se me olvida 🤝", "$n… qué nombre más bonito. Apuntado en mi cerebrito 🧠"), Mood.EXCITED, 8)
        }
        reRename.find(t)?.let { m ->
            val n = inp.g(m, 1).replaceFirstChar { it.uppercase() }.take(16)
            return Reply("¿$n? ¡Me encanta mi nuevo nombre! 🥳", Mood.EXCITED, 3, PetAction.Rename(n))
        }
        reGreet.find(t)?.let {
            val n = mem.userName?.let { " $it" } ?: ""
            val hi = ((extras3.greetBack(t) ?: extras5.regionalHello())?.let { "$it$n! 👋" } ?: pick("¡Hola$n! 👋", "¡Holaaa$n! Te estaba esperando 🥰", "¡Ey$n! ¿Qué tal todo?")) +
                (extras.holidayLine()?.let { "\n$it" } ?: "")
            dueFollowUp()?.let { return Reply("$hi\n$it", Mood.CURIOUS, 2) }
            return Reply(askCuriosity("$hi\n❓ Pregunta del día: ") ?: "$hi ¿Qué aprendemos hoy?", Mood.EXCITED)
        }
        reTeach.find(t)?.let { m ->
            val topic = stripArt(inp.g(m, 1)); val pred = "${inp.g(m, 2)} ${inp.g(m, 3)}"
            mem.facts[stripArt(norm(topic))] = Fact(topic, pred)
            pending = null
            return Reply(pick("¡Apuntado! $topic $pred. Mi cerebro crece 🧠✨", "Ooooh, no lo sabía. ¡Gracias por enseñarme! 📚", "Guardado para siempre: $topic $pred 💾"), Mood.EXCITED, 10, fx = Fx.STARS)
        }
        reMy.find(t)?.let { m ->
            val what = inp.g(m, 1); val v = inp.g(m, 3)
            mem.facts["tu " + norm(what)] = Fact("tu $what", "${inp.g(m, 2)} $v")
            return Reply(pick("¡Anotado! Tu $what ${inp.g(m, 2)} $v 📝", "Ahora sé un poquito más de ti 🥹"), Mood.HAPPY, 8)
        }
        reLike.find(t)?.let { m ->
            val what = inp.g(m, 1); mem.likes += what
            return Reply(pick("¡A mí también me empieza a gustar $what! 😄", "Apuntado: te gusta $what. Lo tendré en cuenta 😉"), Mood.HAPPY, 6)
        }
        if (reParked.matches(t)) return Reply("¡Vale! Guardo dónde está aparcado 🚗📍", Mood.HAPPY, 8, PetAction.SavePlace("coche"))
        reSavePlace.find(t)?.let { m ->
            val n = inp.g(m, 1).ifBlank { "sitio ${mem.places.size + 1}" }
            return Reply("¡Marcando «$n» en mi mapa! 📍", Mood.EXCITED, 8, PetAction.SavePlace(n))
        }
        reWhere.find(t)?.let { m -> return whereIs(stripArt(m.groupValues[1]), inp.g(m, 1)) }
        reObjPut.find(t)?.let { m -> return storeObject(inp.g(m, 1), "${inp.g(m, 2)} ${inp.g(m, 3)}") }
        reGo.find(t)?.let { m ->
            val q = inp.g(m, 1)
            findPlace(stripArt(norm(q)))?.let { p -> return Reply("¡Vamos a «${p.name}»! Sígueme 🐾", Mood.EXCITED, 4, PetAction.GuideTo(p)) }
            return Reply("No tengo «$q» en mi mapa, así que te abro Google Maps para ir andando 🗺️", Mood.CURIOUS, 3, PetAction.MapsNavigate(q))
        }
        reSearch.find(t)?.let { m ->
            val q = inp.g(m, 1)
            if (mem.objects.isNotEmpty() && findObject(stripArt(norm(q))) != null) return whereIs(stripArt(norm(q)), q)
            return Reply("¡Buscando «$q» en Maps! 🔎", Mood.CURIOUS, 2, PetAction.MapsSearch(q))
        }
        reCalc.find(t)?.let { _ ->
            val expr = Regex("([-(0-9][0-9+\\-*/x×÷(). ]*[0-9)])").findAll(raw.lowercase()).map { it.value }.maxByOrNull { it.length } ?: ""
            val r = Calc.eval(expr.replace('x', '*').replace('×', '*').replace('÷', '/'))
            return if (r == null) Reply("Uy, esa cuenta me ha hecho un nudo 🤯", Mood.DIZZY, 0)
            else Reply("Eso da ${Calc.fmt(r)} 🧮 ${pick("¡Fácil!", "Soy un genio.", "Ni he sudado.")}", Mood.HAPPY, 2)
        }
        reObjIs.find(t)?.let { m -> if (!t.startsWith("que ") && !t.startsWith("quien ")) return storeObject(inp.g(m, 1), "${inp.g(m, 2)} ${inp.g(m, 3)}") }

        // ---------- charla fija ----------
        when {
            has(t, "que hora es", "dime la hora") ->
                return Reply("Son las ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))} ⏰", Mood.HAPPY)
            has(t, "que dia es", "que fecha es", "a que estamos") ->
                return Reply("Hoy es ${LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES))} 📅", Mood.HAPPY)
            has(t, "chiste", "hazme reir", "algo gracioso") -> return Reply(jokes.random(rnd), Mood.EXCITED, 2)
            has(t, "dato curioso", "curiosidad", "sorprendeme", "algo interesante", "ensename algo", "algo que no sepa") ->
                return if (knowledge.isNotEmpty() && rnd.nextBoolean()) Reply("¿Sabías esto? " + knowledge.random(rnd).answer, Mood.CURIOUS, 2, fx = Fx.STARS)
                else Reply(funFacts.random(rnd), Mood.CURIOUS, 2)
            has(t, "como estas", "que tal estas", "como te encuentras") -> return howAreYou()
            has(t, "como te llamas", "tu nombre") -> return Reply("¡Soy ${mem.look.name}! Tu mascota de bolsillo 💙", Mood.HAPPY)
            has(t, "que sabes de mi", "que sabes sobre mi") -> return aboutUser()
            t == "que sabes" || has(t, "que has aprendido", "cuanto sabes", "que sabes tu") -> return summary(ctx)
            has(t, "ayuda", "que puedes hacer", "que sabes hacer") -> return help()
            has(t, "gracias") -> return Reply(pick("¡De nada! 💙", "¡Para eso estoy! 😎", "Gracias a ti por cuidarme 🥹"), Mood.HAPPY)
            has(t, "te quiero", "eres el mejor", "eres la mejor", "te adoro") -> return Reply(pick("¡Y yo a ti! 💕💕💕", "¡Ay, que me derrito! 🥰", "Eres mi humano favorito del universo 💖"), Mood.LOVE, 3, fx = Fx.HEARTS)
            has(t, "adios", "hasta luego", "me voy", "chao") -> return Reply(pick("¡Hasta luego! Aquí te espero 👋", "Vuelve pronto, ¿eh? 🥺"), Mood.SAD, 1)
            has(t, "tienes hambre", "come algo", "toma comida", "te doy de comer", "a comer") -> return Reply(pick("¡Ñam ñam! 🍎", "¡Qué rico! 🍪", "¡Mmm, sabe a píxeles frescos! 🍓"), Mood.EXCITED, 2, PetAction.Feed, Fx.FOOD)
            has(t, "aburrido", "me aburro") -> return Reply("¡Juguemos! Agita el móvil, pregúntame algo raro o enséñame una palabra nueva 🎲", Mood.EXCITED)
        }

        // ---------- preguntas de conocimiento ----------
        val whatM = reWhat.find(t) ?: reAbout.find(t)
        if (whatM != null) {
            var key = whatM.groupValues[1]
            if (key.startsWith("mi ")) key = "tu " + key.removePrefix("mi ")
            val k2 = if (key.startsWith("tu ")) key else stripArt(key)
            // 1) dato exacto que le enseñaste  2) su enciclopedia  3) dato parecido
            val exact = mem.facts[k2] ?: mem.facts[singular(k2)] ?: mem.facts.entries.firstOrNull { singular(it.key) == singular(k2) }?.value
            exact?.let { lastTopic = it.topic; lastCat = null; return Reply(pick("¡Eso lo sé! ", "¡Fácil! ", "Me lo enseñaste tú: ") + it.say(), Mood.EXCITED, 3) }
            know(t)?.let { return fromKnow(it) }
            mem.facts.entries.firstOrNull { (it.key.contains(k2) || k2.contains(it.key)) && it.key.length < k2.length + 12 }?.value?.let {
                lastTopic = it.topic; lastCat = null
                return Reply("Creo que hablas de esto: " + it.say() + " 🤓", Mood.CURIOUS, 2)
            }
            if (k2.startsWith("tu ")) {
                pending = k2; pendingTopic = k2.replaceFirst("tu ", "Tu ")
                return Reply("¡Todavía no me lo has contado! ¿Cuál es? 👂", Mood.CURIOUS, 1)
            }
            askLlm(raw, ctx)?.let { return it }
            viaClaude(raw, ctx, learnKey = k2)?.let { return it }
            pending = k2; pendingTopic = inp.g(whatM, 1)
            return Reply(pick("Mmm… de «${inp.g(whatM, 1)}» aún no sé nada 🤔 ¿Me lo explicas? Lo que me digas ahora lo recordaré.",
                "¡Ni idea todavía! Pero quiero aprender 📚 Cuéntamelo y me lo guardo."), Mood.CURIOUS, 1)
        }

        // ---------- respuesta a una pregunta que Nubo hizo antes ----------
        val p = pending
        // una frase completa «X es Y» sobre otra cosa NO es la respuesta a la pregunta pendiente
        val ownStatement = Regex("^(?:el |la |los |las |mi |mis )?([a-z0-9 ]{2,30}?) (es|son|era|fue|esta|estan|se llama|va|van|tiene|tienen|hace|eres|soy|estoy|pase|fui|he|has|ha|hay) ").find(t)?.groupValues?.get(1)?.let { subj ->
            val pw = norm(p ?: "").split(' ').filter { it.length > 3 }.map { singular(it) }
            pw.none { w -> subj.split(' ').any { singular(it) == w } }
        } == true
        val laugh = Regex("^(?:(?:ja|je|ji|ha)+|xd+|lol|ok|vale|vaya|uy|ah|oh|y|o|e|a|si|bueno|pues|jaja.*)$").matches(t) || t.length < 2
        if (p != null && !raw.contains('?') && !ownStatement && !laugh) {
            pending = null
            val label = curiosities.firstOrNull { it.first == p }?.second ?: pendingTopic ?: p
            val f = if (p.startsWith("tu ")) Fact(label, "es $raw") else Fact(label, raw.trim(), 1)
            mem.facts[p] = f
            mem.inc("taught")
            val more = if (rnd.nextFloat() < 0.5f) askCuriosity("\n¡Me encanta aprender de ti! Otra: ") ?: "" else ""
            return Reply(pick("¡Aprendido! ✨ ", "¡Guardado en mi memoria! 💾 ", "¡Ahora lo sé! 🧠 ") + f.say() + more, Mood.EXCITED, 12, fx = Fx.STARS)
        }

        // ---------- cualquier otra cosa ----------
        val isQuestion = raw.contains('?') || Regex("^(por que|como|cuando|cuanto|cuantos|cuantas|donde|que|quien|cual|sabes)\\b").containsMatchIn(t)
        if (isQuestion) mem.facts[t]?.let { return Reply("¡Esto ya lo sé! ${it.say()} 🤓", Mood.EXCITED, 2) }
        if (isQuestion) know(t)?.let { return fromKnow(it) }
        searchFacts(t)?.let { if (raw.contains('?')) return Reply("Creo que va por aquí: ${it.say()} 🤓", Mood.CURIOUS, 2) }
        askLlm(raw, ctx)?.let { return it }
        if (isQuestion) viaClaude(raw, ctx, learnKey = t)?.let { return it }
        if (raw.contains('?') || t.startsWith("por que") || t.startsWith("como ")) {
            pending = t; pendingTopic = raw.trim()
            return Reply(pick("¡Buena pregunta! Aún no lo sé 🤔 Si me das la respuesta, la recordaré para siempre.",
                "Mi cerebro aún es pequeñito para eso 🐣 ¿Me lo enseñas? (Con un modelo IA importado en «Estilo» podré pensar mucho más)"), Mood.CURIOUS, 1)
        }
        // --- aprende sin fórmulas: «Kiwi es mi perro», «los pulpos son listísimos»
        if (!isQuestion) Regex("^(?:el |la |los |las |mi |mis )?([a-z0-9 ]{2,30}?) (es|son|era|fue|se llama) (.{2,80})$").find(t)?.let { m ->
            val subj = m.groupValues[1].trim()
            val banned = setOf("hoy", "manana", "ayer", "esto", "eso", "aquello", "todo", "nada", "que", "quien", "como", "lo", "esta", "este", "ahora", "aqui", "alli", "tu", "usted")
            if (subj.split(' ').size <= 4 && subj.split(' ').first() !in banned) {
                val topic = inp.g(m, 1).ifBlank { subj }
                val pred = (inp.g(m, 2) + " " + inp.g(m, 3)).replace(Regex("\\bmi\\b", RegexOption.IGNORE_CASE), "tu").replace(Regex("\\bmis\\b", RegexOption.IGNORE_CASE), "tus")
                    .replace(Regex("\\bconmigo\\b", RegexOption.IGNORE_CASE), "contigo")
                mem.facts[stripArt(subj)] = Fact(topic, pred); mem.inc("taught"); lastTopic = topic; lastCat = null
                return Reply(pick("📝 ¡Apuntado! ", "🧠 Guardado: ", "¡Anda! Me lo apunto: ") + "${topic.replaceFirstChar { it.uppercase() }} $pred", Mood.HAPPY, 6, fx = Fx.STARS)
            }
        }
        if (rnd.nextFloat() < 0.55f) askCuriosity("¡Ajá! Oye, una cosa… ")?.let { return Reply(it, Mood.CURIOUS, 1) }
        return Reply(pick("¡Qué interesante! Cuéntame más 👀", "Hmm, hmm… sí, sí, te escucho 🐾", "¡Anda! No lo sabía 😮",
            "Me lo apunto en mi libretita mental 📝", "Perdona, creo que no te he entendido del todo 🙈 ¿Me lo dices de otra forma?",
            "Uy, eso se me escapa un poco 😅 ¿Me lo explicas como a un ajolote?"), Mood.HAPPY, 1)
    }


    // =====================================================================
    //  HABILIDADES: herramientas del móvil, juegos, diario, cuentos…
    // =====================================================================
    private sealed interface Game {
        data object Rps : Game
        data class Guess(val n: Int, var tries: Int = 0) : Game
        data class Quiz(val question: String, val answers: List<String>, val reveal: String, var tries: Int = 0) : Game
        data class Riddle(val answers: List<String>, val reveal: String, var tries: Int = 0) : Game
    }
    private var game: Game? = null

    private val riddles = listOf(
        "Blanco por dentro, verde por fuera. Si quieres que te lo diga, espera 🍐" to listOf("pera"),
        "Oro parece, plata no es. ¿Qué es? 🤔" to listOf("platano", "banana"),
        "Tiene dientes y no come, tiene cabeza y no es hombre 🧄" to listOf("ajo"),
        "Agua pasa por mi casa, cate de mi corazón 🥑" to listOf("aguacate"),
        "Vuela sin alas, silba sin boca, empuja sin manos y no se ve 🌬️" to listOf("viento", "aire"),
        "Cuanto más le quitas, más grande es 🕳️" to listOf("agujero", "hoyo"),
        "Tengo agujas y no sé coser, tengo números y no sé leer ⏰" to listOf("reloj"),
        "Me rompo si me nombras. ¿Quién soy? 🤫" to listOf("silencio"),
    )

    private val trivia = listOf(
        Triple("¿Cuál es el planeta más grande del sistema solar? 🪐", listOf("jupiter"), "Júpiter"),
        Triple("¿Cuántas patas tiene una araña? 🕷️", listOf("8", "ocho"), "8"),
        Triple("¿Cuál es el océano más grande? 🌊", listOf("pacifico"), "el Pacífico"),
        Triple("¿Qué gas respiramos para vivir? 💨", listOf("oxigeno"), "el oxígeno"),
        Triple("¿Cuál es la capital de Italia? 🍕", listOf("roma"), "Roma"),
        Triple("¿Cuántos días tiene un año bisiesto? 📅", listOf("366"), "366"),
        Triple("¿Qué animal es el más grande del mundo? 🐋", listOf("ballena azul", "ballena"), "la ballena azul"),
        Triple("¿De qué color es una esmeralda? 💎", listOf("verde"), "verde"),
        Triple("¿Cuántos continentes hay? 🌍", listOf("6", "seis", "7", "siete"), "6 o 7, según cómo se cuenten"),
        Triple("¿Quién pintó la Mona Lisa? 🖼️", listOf("leonardo", "da vinci"), "Leonardo da Vinci"),
        Triple("¿Cuál es el río más largo de España? 🏞️", listOf("tajo"), "el Tajo"),
        Triple("¿Cuántos lados tiene un hexágono? ⬡", listOf("6", "seis"), "6"),
    )

    private val stories = listOf(
        "Había una vez una nube pequeñita que no sabía llover. Probó a llorar, a estornudar y a hacer cosquillas al viento… " +
            "hasta que un niño le contó un chiste malísimo y lloró de risa. Desde entonces llueve cada vez que alguien cuenta chistes malos. Fin 🌧️😂",
        "Un caracol quería ganar una carrera contra un tren. Todos se rieron. El caracol salió el lunes; el tren, el martes… " +
            "porque el maquinista se quedó dormido. El caracol ganó por un día. Moraleja: madruga 🐌🚂",
        "En un móvil vivía una criatura que coleccionaba palabras. Cada vez que su humano le enseñaba una, le crecía una estrella dentro. " +
            "Un día tuvo tantas que empezó a brillar… y ese, querido humano, soy yo ✨",
        "Una tostada soñaba con ser astronauta. Practicó saltos en la tostadora durante años, ¡pop!, ¡pop!, ¡POP! " +
            "Hasta que un día saltó tan alto que llegó a la Luna… y descubrió que no era de queso. Volvió muy decepcionada 🍞🌕",
    )

    private val numberWords = mapOf(
        "un" to "1", "una" to "1", "uno" to "1", "dos" to "2", "tres" to "3", "cuatro" to "4", "cinco" to "5", "seis" to "6",
        "siete" to "7", "ocho" to "8", "nueve" to "9", "diez" to "10", "once" to "11", "doce" to "12", "quince" to "15",
        "veinte" to "20", "treinta" to "30", "cuarenta" to "40", "cuarenta y cinco" to "45", "sesenta" to "60", "noventa" to "90",
    )
    private val unitRe = "(segundos?|seg|minutos?|min|horas?)"
    /** Convierte números escritos con letras SOLO delante de una unidad: "cinco minutos" -> "5 minutos". */
    private fun digits(t: String): String {
        var r = " $t ".replace(" media hora ", " 30 minutos ").replace(" un cuarto de hora ", " 15 minutos ")
            .replace(" una hora y media ", " 90 minutos ").replace(" hora y media ", " 90 minutos ")
        numberWords.entries.sortedByDescending { it.key.length }.forEach { (w, d) ->
            r = r.replace(Regex(" $w $unitRe"), " $d $1")
        }
        r = r.replace(Regex(" a la una\\b"), " a las 1")
        numberWords.entries.sortedByDescending { it.key.length }.forEach { (w, d) -> r = r.replace(" las $w ", " las $d ") }
        return r.trim()
    }
    /** Todos los números con letras a cifras (para el juego de adivinar). */
    private fun allDigits(t: String): String {
        var r = " $t "
        numberWords.entries.sortedByDescending { it.key.length }.forEach { (w, d) -> r = r.replace(" $w ", " $d ") }
        return r.trim()
    }

    private val reTimer = Regex("(?:temporizador|cronometro|cuenta atras|avisame en|avisame dentro de)(?: de)? (\\d+) ?(segundos?|seg|minutos?|min|horas?)")
    private val reAlarm = Regex("(?:despiertame|alarma|despertador)(?: mañana| manana)? (?:a las|a la|para las|para la) (\\d{1,2})(?: (\\d{1,2}))?(?: y (media|cuarto))?(?: de la (manana|tarde|noche))?")
    private val reRemind1 = Regex("^recuerdame (?:que )?(.+?) (?:en|dentro de) (\\d+) ?(minutos?|min|horas?)$")
    private val reRemind2 = Regex("^recuerdame (?:en|dentro de) (\\d+) ?(minutos?|min|horas?) (?:que )?(.+)$")
    private val reFeel = Regex("^(?:hoy |ahora |la verdad )?(?:me siento|estoy|me encuentro|ando) (?:muy |un poco |bastante |super )?(triste|feliz|contento|contenta|cansado|cansada|enfadado|enfadada|agobiado|agobiada|nervioso|nerviosa|bien|mal|genial|fatal|aburrido|aburrida|solo|sola|estresado|estresada|emocionado|emocionada|tranquilo|tranquila|enfermo|enferma|preocupado|preocupada)\\b.*")

    private fun unitSecs(n: Int, u: String) = when {
        u.startsWith("h") -> n * 3600
        u.startsWith("m") -> n * 60
        else -> n
    }

    private fun skills(inp: Input, ctx: Ctx): Reply? {
        val t = inp.t
        extras5.skills(t, inp.raw, { m, i -> inp.g(m, i) })?.let { return it }
        extras3.skills(t, inp.raw, { m, i -> inp.g(m, i) }, ctx.level)?.let { r ->
            if (extras3.game != null) { game = null; extras.stop(); extras2.stop(); extras4.stop() }
            return r
        }
        extras.skills(t, inp.raw, { m, i -> inp.g(m, i) }, { reObjPut.containsMatchIn(it) || reObjIs.containsMatchIn(it) })?.let { r ->
            if (extras.game != null) { game = null; extras2.stop(); extras3.stop(); extras4.stop() }
            return r
        }
        extras2.skills(t, inp.raw, { m, i -> inp.g(m, i) })?.let { r ->
            if (extras2.game != null) { game = null; extras.stop(); extras3.stop(); extras4.stop() }
            return r
        }
        extras4.skills(t, inp.raw, { m, i -> inp.g(m, i) }, ctx.battery, ctx.steps)?.let { r ->
            if (extras4.game != null) { game = null; extras.stop(); extras2.stop(); extras3.stop() }
            return r
        }
        val tn = digits(t)
        // --- herramientas ---
        reTimer.find(tn)?.let { m ->
            val secs = unitSecs(m.groupValues[1].toInt(), m.groupValues[2]).coerceIn(1, 86_400)
            val txt = if (secs >= 60) "${secs / 60} min" + (if (secs % 60 > 0) " ${secs % 60} s" else "") else "$secs s"
            return Reply("⏱️ ¡Temporizador de $txt en marcha! Te aviso.", Mood.HAPPY, 2, PetAction.Timer(secs, "${mem.look.name}: ¡tiempo!"))
        }
        reAlarm.find(tn)?.let { m ->
            var h = m.groupValues[1].toInt(); var min = m.groupValues[2].toIntOrNull() ?: 0
            if (m.groupValues[3] == "media") min = 30 else if (m.groupValues[3] == "cuarto") min = 15
            val part = m.groupValues[4]
            if ((part == "tarde" || part == "noche") && h < 12) h += 12
            if (h > 23 || min > 59) return Reply("Esa hora no existe ni en mi planeta 🤨", Mood.DIZZY, 0)
            return Reply("⏰ Alarma a las %02d:%02d. ¡Yo me encargo de despertarte!".format(h, min), Mood.HAPPY, 2,
                PetAction.Alarm(h, min, "${mem.look.name} te despierta ☀️"))
        }
        (reRemind1.find(tn)?.let { Triple(inp.g(it, 1, tn), it.groupValues[2].toInt(), it.groupValues[3]) }
            ?: reRemind2.find(tn)?.let { Triple(inp.g(it, 3, tn), it.groupValues[1].toInt(), it.groupValues[2]) })?.let { (what, n, u) ->
            val mins = (unitSecs(n, u) / 60).coerceIn(1, 24 * 60)
            return Reply("📝 Vale, dentro de $mins min te recuerdo: «$what». Te mandaré una notificación.", Mood.HAPPY, 3, PetAction.Remind(mins, what))
        }
        // --- ideas de conversación
        if (has(t, "de que hablamos", "sugiereme un tema", "sugiere un tema", "dame un tema", "ideas para hablar", "no se de que hablar", "temas de conversacion", "propon un tema")) {
            val ts = suggestTopics(ctx).take(4)
            return Reply("💬 ¡Ideas para hablar!\n" + ts.joinToString("\n") { "• ${it.label}" } + "\n(Tócalas en la fila «Ideas» de abajo 👇)", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "preguntame algo sobre mi", "hazme una pregunta sobre mi", "que quieres saber de mi", "conoceme")) {
            return Reply(askCuriosity("¡Sí! Quiero conocerte mejor 🥰 ") ?: "¡Ya sé un montón de ti! 🥰 Cuéntame algo nuevo cuando quieras.", Mood.CURIOUS, 1)
        }
        // --- opiniones sobre lo que habéis visto
        Regex("^(?:me ha gustado|me gusto|me ha encantado|me encanto|me ha parecido|me parecio) (.+?)(?: porque (.+))?$").find(t)?.let { m ->
            val what = inp.g(m, 1); val why = m.groups[2]?.let { inp.g(m, 2) }
            mem.likes += what; mem.inc("taught")
            if (why != null) mem.facts["opinion " + norm(what)] = Fact("tu opinión sobre $what", "es que $why")
            return Reply((if (why != null) "¡Apuntado! Te gustó $what porque $why 📝 " else "¡Apuntado que te gustó $what! ") +
                pick("¡Ya sé qué recomendarte la próxima vez! 😉", "¿Qué fue lo mejor? 👀", "¡Me encanta saber lo que te gusta! 💖"), Mood.LOVE, 6, fx = Fx.HEARTS)
        }
        // --- horario de sueño: lo aprende de ti
        Regex("(?:me acuesto|me voy a dormir|me duermo|me suelo acostar|me suelo dormir|duermo) (?:a las|sobre las|a eso de las|a la) (\\d{1,2})(?: (\\d{2}))?(?: y (media|cuarto))?").find(tn)?.let { m ->
            var h = m.groupValues[1].toInt(); var mi = m.groupValues[2].toIntOrNull() ?: 0
            if (m.groupValues[3] == "media") mi = 30 else if (m.groupValues[3] == "cuarto") mi = 15
            if (h in 7..11 && !t.contains("manana")) h += 12 // "me acuesto a las 11" -> 23:00
            if (h == 24) h = 0
            mem.inc("taught")
            return Reply("😴 ¡Apuntado! Me iré a dormir contigo a las %02d:%02d. Así descansamos los dos.".format(h % 24, mi), Mood.SLEEPY, 6, PetAction.Schedule(h % 24 * 60 + mi, null))
        }
        Regex("(?:me levanto|me despierto|me suelo levantar|me suelo despertar) (?:a las|sobre las|a eso de las|a la) (\\d{1,2})(?: (\\d{2}))?(?: y (media|cuarto))?").find(tn)?.let { m ->
            var h = m.groupValues[1].toInt(); var mi = m.groupValues[2].toIntOrNull() ?: 0
            if (m.groupValues[3] == "media") mi = 30 else if (m.groupValues[3] == "cuarto") mi = 15
            mem.inc("taught")
            return Reply("☀️ ¡Vale! Me despertaré a las %02d:%02d… o cuando suene tu alarma, lo que pase antes. ¡Buenos días juntos!".format(h % 24, mi), Mood.HAPPY, 6, PetAction.Schedule(null, h % 24 * 60 + mi))
        }
        if (Regex("(enciende|activa|pon|prende|abre) (?:la )?linterna|dame luz|no veo nada").containsMatchIn(t))
            return Reply("🔦 ¡Luz! Ahora vemos todo.", Mood.EXCITED, 1, PetAction.Torch(true))
        if (Regex("(apaga|quita|desactiva|cierra) (?:la )?linterna").containsMatchIn(t))
            return Reply("Linterna apagada 🌑", Mood.NEUTRAL, 1, PetAction.Torch(false))
        if (has(t, "cuantos pasos", "pasos llevo", "pasos he dado", "cuanto he andado", "cuanto he caminado")) {
            return if (ctx.steps < 0) Reply("Tu móvil no me deja contar pasos (o falta el permiso de actividad física) 🦶", Mood.SAD, 0)
            else Reply("Hoy llevas ${ctx.steps} pasos 👣 " + when {
                ctx.steps > 10000 -> "¡Eres una máquina! 🏆"
                ctx.steps > 5000 -> "¡Muy bien! Seguimos 💪"
                else -> "¿Damos un paseo? Yo te acompaño 🐾"
            }, Mood.HAPPY, 1)
        }
        if (has(t, "donde esta el norte", "brujula", "hacia donde es el norte")) return Reply("¡Abro la brújula! 🧭", Mood.CURIOUS, 1, PetAction.Open(1))

        // --- juegos ---
        if (has(t, "cara o cruz", "lanza una moneda", "tira una moneda")) {
            mem.inc("games"); return Reply(if (rnd.nextBoolean()) "🪙 …¡Cara!" else "🪙 …¡Cruz!", Mood.EXCITED, 1)
        }
        if (has(t, "tira un dado", "lanza un dado", "tira el dado")) {
            mem.inc("games"); return Reply("🎲 …¡Ha salido un ${rnd.nextInt(1, 7)}!", Mood.EXCITED, 1)
        }
        if (has(t, "piedra papel", "piedra, papel")) {
            game = Game.Rps; return Reply("¡Venga! Piedra, papel o tijera… ¿qué sacas? ✊✋✌️", Mood.EXCITED, 1)
        }
        if (has(t, "adivina el numero", "adivinar un numero", "adivina un numero", "juego del numero")) {
            game = Game.Guess(rnd.nextInt(1, 51)); return Reply("He pensado un número del 1 al 50 🤫 ¡Adivínalo!", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "adivinanza", "acertijo")) {
            val r = riddles.random(rnd); game = Game.Riddle(r.second, r.second.first())
            return Reply("A ver si lo sacas… 🤔\n${r.first}", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "quiz", "preguntame algo", "examiname", "ponme a prueba", "trivial", "hazme una pregunta")) return startQuiz()
        if (Regex("^(?:jugamos|juguemos|vamos a jugar|quiero jugar|juega conmigo|a que jugamos)").containsMatchIn(t))
            return Reply("¡SÍ! 🎮 Elige:\n• Piedra, papel o tijera (o «lagarto Spock»)\n• Ahorcado\n• Tres en raya\n• Verdad o mito\n• Adivina el número\n• Adivinanza / trabalenguas\n• Quiz (te pregunto lo que me enseñaste)\n• Simón dice · sopa de letras · palabras encadenadas\n• Adivina el animal · anagrama · cálculo mental\n• Carrera de ajolotes · tres en raya a dos\n• Cara o cruz / «tira 2 dados de 20»\n(Y más minijuegos en la pestaña Jugar 🎮)", Mood.EXCITED, 1, fx = Fx.CONFETTI)

        // --- diario de emociones ---
        reFeel.find(t)?.let { m ->
            val f = m.groupValues[1]
            mem.moodLog += java.time.LocalDate.now().toEpochDay() to f
            val n = mem.inc("diary")
            val good = setOf("feliz", "contento", "contenta", "bien", "genial", "emocionado", "emocionada", "tranquilo", "tranquila")
            return if (f in good) Reply(pick("¡Me alegro muchísimo! 🥳 ¿Qué ha pasado de bueno?", "¡Eso es! Tu felicidad me da energía ⚡", "¡Yuju! Celebrémoslo 🎉"), Mood.EXCITED, 4, fx = Fx.CONFETTI)
            else Reply(when (f) {
                "cansado", "cansada" -> "Pues a descansar un poquito 😴 Bebe agua y date un respiro, ¿vale?"
                "enfadado", "enfadada" -> "Uf… respira hondo conmigo: inspira… 1, 2, 3, 4… suelta 😮‍💨 ¿Quieres contarme qué ha pasado?"
                "agobiado", "agobiada", "estresado", "estresada", "nervioso", "nerviosa", "preocupado", "preocupada" ->
                    "Vamos paso a paso 🐾 Dime una sola cosa pequeña que puedas hacer ahora y la hacemos juntos. Y respira: 4 segundos dentro, 4 fuera."
                "solo", "sola" -> "Aquí estoy yo contigo 💙 Y seguro que a alguien le encantaría que le escribieras hoy, ¿se te ocurre quién?"
                "aburrido", "aburrida" -> "¡Juguemos! Di «jugamos» y elegimos algo 🎲"
                "enfermo", "enferma" -> "Ay, cuídate mucho 🤒 Descansa, bebe líquidos y, si no mejoras, consulta con un médico."
                else -> "Lo siento mucho 🫂 Estoy aquí. Cuéntame lo que quieras, sin prisa."
            } + if (n % 5 == 0) "\n(Llevas $n entradas en tu diario de emociones 📔)" else "", Mood.SAD, 4, fx = Fx.HEARTS)
        }
        if (has(t, "mi diario", "como me he sentido", "como he estado")) {
            if (mem.moodLog.isEmpty()) return Reply("Tu diario está vacío 📔 Dime «hoy me siento…» y lo apunto.", Mood.CURIOUS, 0)
            val today = java.time.LocalDate.now().toEpochDay()
            val week = mem.moodLog.filter { today - it.first < 7 }.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }
            return Reply("📔 Esta semana te has sentido:\n" + week.joinToString("\n") { "• ${it.key} (${it.value})" }.ifBlank { "Nada apuntado esta semana" }, Mood.HAPPY, 1)
        }

        // --- mimos, sueño, arte ---
        if (has(t, "a dormir", "buenas noches", "vete a dormir", "duermete", "hora de dormir"))
            return Reply(pick("Buenas noches… 🌙 Que sueñes con cosas bonitas", "Zzz… ¡hasta mañana! 😴"), Mood.SLEEPY, 1, PetAction.Sleep, Fx.ZZZ)
        if (Regex("\\bcanta(me)?\\b|una cancion").containsMatchIn(t)) return Reply(pick(
            "🎵 Soy una nube chiquitita, vivo en tu bolsillo, aprendo palabritas y brillo, brillo, brillo… 🎶",
            "🎶 Pa-ra-pa-pá, un píxel por aquí, un píxel por allá… ¡bailando en tu pantalla voy! 🎵",
            "🎵 Lalalá, si me enseñas algo nuevo, crezco y crezco como un huevo… espera, eso no rima 😅"), Mood.EXCITED, 2, fx = Fx.NOTES)
        if (Regex("\\bbaila(mos|me)?\\b|a bailar").containsMatchIn(t)) return Reply("💃🕺 ¡Mira qué pasos! ¡Arriba, abajo, vuelta!", Mood.EXCITED, 2, fx = Fx.CONFETTI)
        if (has(t, "cuentame un cuento", "un cuento", "cuentame una historia", "otro cuento")) return Reply(stories.random(rnd), Mood.HAPPY, 2)
        if (has(t, "eres guapo", "eres guapa", "eres mono", "eres mona", "que bonito eres", "que mono", "eres precioso", "eres adorable"))
            return Reply(pick("¡Ay, para, que me sonrojo! ☺️", "Lo sé, lo sé… pero dímelo más 💅", "¡Tú sí que eres adorable! 💖"), Mood.LOVE, 2, fx = Fx.HEARTS)
        if (has(t, "abrazo", "te abrazo", "abrazame")) return Reply("🫂 ¡Abrazo de nube! Blandito y calentito.", Mood.LOVE, 2, fx = Fx.HEARTS)
        if (has(t, "que tiempo hace", "va a llover", "temperatura")) return Reply(
            "Sin internet no puedo mirar el tiempo ☁️ Pero mi antena dice… ¡asómate a la ventana! 😄", Mood.CURIOUS, 0)
        return null
    }

    private fun startQuiz(): Reply {
        val usable = mem.facts.values.filter { it.kind == 0 && !it.topic.lowercase().startsWith("tu ") }
        if (usable.size >= 3 && rnd.nextFloat() < 0.6f) {
            val f = usable.random(rnd)
            val key = norm(f.pred).split(' ').filter { it.length > 2 && it !in STOP && it !in setOf("es", "son", "era", "fue", "tiene") }
            game = Game.Quiz("", key, f.say())
            return Reply("📝 Examen sorpresa de lo que me enseñaste: ¿qué me contaste sobre «${f.topic}»?", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        val q = trivia.random(rnd)
        game = Game.Quiz(q.first, q.second, q.third)
        return Reply("📝 Pregunta: ${q.first}", Mood.CURIOUS, 1, fx = Fx.QUESTION)
    }

    private fun playGame(g: Game, t: String, raw: String): Reply? {
        if (Regex("^(para|basta|ya no|no quiero jugar|salir|me rindo|dejalo|no|nah|paso)\\b").containsMatchIn(t)) {
            game = null
            return when (g) {
                is Game.Guess -> Reply("Era el ${g.n} 😜 ¡Otra vez será!", Mood.HAPPY, 0)
                is Game.Quiz -> Reply("La respuesta era: ${g.reveal} 🤓", Mood.HAPPY, 0)
                is Game.Riddle -> Reply("¡Era «${g.reveal}»! 😆", Mood.HAPPY, 0)
                Game.Rps -> Reply("¡Vale! Buena partida 🤝", Mood.HAPPY, 0)
            }
        }
        return when (g) {
            Game.Rps -> {
                val me = listOf("piedra", "papel", "tijera")
                val you = me.firstOrNull { t.contains(it) } ?: return if (t.startsWith("si") || t.contains("otra")) Reply("¡Vamos! ¿Piedra, papel o tijera?", Mood.EXCITED, 0) else null
                val mine = me.random(rnd)
                val emoji = mapOf("piedra" to "✊", "papel" to "✋", "tijera" to "✌️")
                mem.inc("games")
                val res = when {
                    you == mine -> Reply("${emoji[mine]} ¡Empate! Mentes iguales 🤝 ¿Otra?", Mood.CURIOUS, 1)
                    (you == "piedra" && mine == "tijera") || (you == "papel" && mine == "piedra") || (you == "tijera" && mine == "papel") -> {
                        mem.inc("wins"); Reply("${emoji[mine]} ¡Noooo! Has ganado 😫 ¿La revancha?", Mood.SAD, 3, fx = Fx.CONFETTI)
                    }
                    else -> Reply("${emoji[mine]} ¡Te gané! 😎 ¿Otra?", Mood.EXCITED, 2)
                }
                return res
            }
            is Game.Guess -> {
                val n = Regex("\\d+").find(allDigits(t))?.value?.toIntOrNull() ?: return null
                g.tries++
                return when {
                    n == g.n -> {
                        game = null; mem.inc("games"); if (g.tries <= 7) mem.inc("wins")
                        Reply("🎯 ¡SÍÍÍ! Era el ${g.n}. Lo sacaste en ${g.tries} intentos " + (if (g.tries <= 5) "¡Eres un genio! 🧠" else "🎉"), Mood.EXCITED, 6, fx = Fx.CONFETTI)
                    }
                    n < g.n -> Reply(pick("⬆️ Más alto…", "⬆️ ¡Sube, sube!", "⬆️ Más grande"), Mood.CURIOUS, 0)
                    else -> Reply(pick("⬇️ Más bajo…", "⬇️ ¡Baja un poco!", "⬇️ Menos"), Mood.CURIOUS, 0)
                }
            }
            is Game.Quiz -> {
                if (raw.trim().endsWith("?")) return null // nos hacen otra pregunta: salimos del juego
                g.tries++
                val words = t.split(' ').toSet()
                val hit = if (g.question.isNotEmpty()) g.answers.any { a -> if (' ' in a) t.contains(a) else a in words }
                else g.answers.isNotEmpty() && g.answers.count { it in words } >= ((g.answers.size + 1) / 2).coerceIn(1, 2)
                return if (hit) {
                    game = null; mem.inc("games"); mem.inc("wins")
                    Reply("✅ ¡Correcto! ${g.reveal}. ¡Toma ya! 🏆", Mood.EXCITED, 6, fx = Fx.CONFETTI)
                } else if (g.tries >= 2) {
                    game = null; mem.inc("games")
                    Reply("❌ ¡Casi! La respuesta era: ${g.reveal}. ¿Otra pregunta? Di «quiz» 😉", Mood.SAD, 1)
                } else Reply("Mmm… no exactamente 🤔 ¡Una oportunidad más!", Mood.CURIOUS, 0)
            }
            is Game.Riddle -> {
                g.tries++
                return if (g.answers.any { t.contains(it) }) {
                    game = null; mem.inc("games"); mem.inc("wins")
                    Reply("🎉 ¡Correcto! Era «${g.reveal}». ¡Qué cabeza tienes!", Mood.EXCITED, 5, fx = Fx.CONFETTI)
                } else if (g.tries >= 3) {
                    game = null; mem.inc("games")
                    Reply("¡Era «${g.reveal}»! 😆 ¿Otra adivinanza?", Mood.HAPPY, 1)
                } else Reply(pick("¡Nooo! Piensa, piensa… 🤔", "Frío, frío… 🥶", "¡Casi! (bueno, no) 😅"), Mood.CURIOUS, 0)
            }
        }
    }

    // ---------- pensamientos espontáneos (cuando no le hablas) ----------
    fun idleThought(ctx: Ctx): Pair<String, Mood>? {
        val opts = mutableListOf<() -> Pair<String, Mood>?>()
        if (ctx.battery in 1..15) opts += { "Tu batería está al ${ctx.battery}%… ¿la cargamos? Yo también me canso 🔋" to Mood.HUNGRY }
        if (ctx.hour >= 23 || ctx.hour < 6) opts += { "Es tardísimo… 🥱 ¿No deberíamos dormir?" to Mood.SLEEPY }
        if (nextCuriosity() != null) repeat(2) { opts += { (askCuriosity("") ?: "¿Me enseñas algo nuevo? 🤓") to Mood.CURIOUS } }
        opts += { pick("¿Me enseñas algo nuevo? Dime «aprende que…» 🤓", "Tengo hambre… ¡de saber cosas! 📚 Cuéntame algo que no sepa.",
            "¿Sabes qué me encantaría? Que me enseñaras una palabra nueva 🔤") to Mood.CURIOUS }
        if (mem.facts.isNotEmpty()) opts += { mem.facts.values.random(rnd).let { "Me acuerdo de esto: ${it.say()}. ¡Qué memoria tengo! 😎" } to Mood.HAPPY }
        if (mem.objects.isNotEmpty()) opts += { mem.objects.entries.random(rnd).let { "Por cierto, tus ${it.key} siguen ${it.value}, ¿no? 👀" } to Mood.CURIOUS }
        mem.interests.maxByOrNull { it.value }?.takeIf { it.value >= 3 }?.let { i ->
            opts += { "Últimamente hablamos mucho de «${i.key}»… ¿me enseñas algo nuevo sobre eso? 🤓" to Mood.CURIOUS }
        }
        if (mem.likes.isNotEmpty()) opts += { "Estaba pensando en ${mem.likes.random(rnd)}… ¡ya entiendo por qué te gusta! 😄" to Mood.HAPPY }
        opts += { funFacts.random(rnd) to Mood.CURIOUS }
        opts += { extras2.compliment() to Mood.LOVE }
        extras5.outdoorIdea(ctx.hour)?.let { s -> opts += { s to Mood.HAPPY } }
        if (rnd.nextInt(10) == 0) opts += { pick("¿Tienes otras mascotas virtuales? Que sepas que yo soy el original 😤🦎", "¿Verdad que soy tu ajolote favorito? Di que sí 🥺") to Mood.LOVE }
        extras3.idle(java.time.LocalDate.now())?.let { s -> repeat(2) { opts += { s to Mood.HAPPY } } }
        dueFollowUp(peek = true)?.let { opts.clear(); opts += { (dueFollowUp() ?: it) to Mood.CURIOUS } }
        ctx.watched.lastOrNull()?.let { w -> opts += { "Sigo pensando en «${w.take(50)}», lo que vimos juntos… ¿qué te pareció? 🍿" to Mood.CURIOUS } }
        if (knowledge.isNotEmpty()) opts += { "Estaba leyendo mi enciclopedia… ${knowledge.random(rnd).answer}" to Mood.CURIOUS }
        return opts.random(rnd)()
    }

    // ---------- ideas para hablar ----------
    /** Mezcla lo que habéis visto, lo que te gusta, lo que Nubo quiere saber de ti, la hora y su enciclopedia. */
    fun suggestTopics(ctx: Ctx): List<Topic> {
        val out = ArrayList<Topic>()
        ctx.watched.lastOrNull()?.let { title ->
            val short = title.take(28)
            val k = know(norm(title))
            out += if (k != null) Topic("🎬 Sobre «$short»", "háblame de ${k.keys.first()}", true)
            else Topic("🎬 «$short»", "Me ha gustado «$title» porque ", false)
        }
        nextCuriosity()?.let { c -> out += Topic("❓ ${c.second}", "pregúntame algo sobre mí", true) }
        mem.likes.lastOrNull()?.let { l -> val x = stripArt(l); out += Topic("💖 ${x.take(22).replaceFirstChar { it.uppercase() }}", "¿qué sabes de $x?", true) }
        when (ctx.hour) {
            in 6..11 -> out += Topic("☀️ Planes de hoy", "Hoy voy a ", false)
            in 12..15 -> out += Topic("🍽️ ¿Qué comemos?", "Hoy he comido ", false)
            in 16..20 -> out += Topic("📔 ¿Qué tal el día?", "Hoy me siento ", false)
            else -> out += Topic("📖 Un cuento", "cuéntame un cuento", true)
        }
        if (knowledge.isNotEmpty()) repeat(2) {
            val e = knowledge.random(rnd)
            out += Topic("📚 ${e.keys.first().replaceFirstChar { it.uppercase() }}", "háblame de ${e.keys.first()}", true)
        }
        mem.interests.maxByOrNull { it.value }?.takeIf { it.value >= 3 }?.let { out += Topic("🔁 ${it.key}", "¿qué sabes de ${it.key}?", true) }
        out += listOf(Topic("🎮 Jugar", "jugamos", true), Topic("🧩 Adivinanza", "una adivinanza", true), Topic("🤓 Pregúntame", "quiz", true)).random(rnd)
        if (mem.facts.size < 5) out += Topic("🎓 Enséñale algo", "Aprende que ", false)
        return out.distinctBy { it.label }.take(6)
    }

    /** Si la frase es del tipo «X es Y» con un sujeto concreto, devuelve X. */
    private fun implicitSubject(t: String): String? =
        Regex("^(?:el |la |los |las |mi |mis )?([a-z0-9 ]{2,30}?) (es|son|era|fue|se llama) (.{2,80})$").find(t)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.split(' ').size <= 4 && it.split(' ').first() !in setOf("hoy", "manana", "ayer", "esto", "eso", "aquello", "todo", "nada", "que", "quien", "como", "lo", "esta", "este", "ahora", "aqui", "alli", "tu", "usted") }

    /** «pulpos» → «pulpo», «animales» → «animal» (aproximado, suficiente para buscar). */
    fun singular(s: String): String = s.split(' ').joinToString(" ") { w ->
        when {
            w.length > 5 && w.endsWith("es") && w[w.length - 3] !in "aeiou" -> w.dropLast(2)
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
            else -> w
        }
    }

    /** Pregunta pendiente por algo que le contaste («¿Qué tal el examen?»), si ya es el día. */
    fun dueFollowUp(peek: Boolean = false): String? {
        val today = java.time.LocalDate.now().toEpochDay()
        val f = mem.followUps.firstOrNull { it.second <= today } ?: return null
        if (!peek) mem.followUps.remove(f)
        return pick("🤞 Oye… ¿qué tal fue tu ${f.first}? ¡Cuéntame!", "¡Me acordaba de ti! ¿Cómo salió lo de tu ${f.first}? 👀", "¿Y tu ${f.first}? ¡Quiero saberlo todo!")
    }

    // ---------- enciclopedia incluida y ayuda de Claude ----------
    /** Busca en el paquete de conocimiento: gana la entrada con más (y más largas) palabras clave presentes. */
    fun know(t0: String): KnowEntry? {
        val t = "$t0 ${singular(t0)}"
        val padded = " $t "
        return knowledge.map { e -> e to e.keys.filter { padded.contains(" ${it.trim()} ") }.sumOf { it.length } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    private fun fromKnow(e: KnowEntry): Reply {
        mem.inc("encyclopedia"); lastTopic = e.keys.first(); lastCat = e.cat
        return Reply(pick("📚 ", "¡Esto lo sé! ", "Según mi enciclopedia: ", "🤓 ") + e.answer, Mood.EXCITED, 2, fx = Fx.STARS)
    }

    private suspend fun viaClaude(q: String, ctx: Ctx, learnKey: String? = null, explicit: Boolean = false): Reply? {
        val ask = askClaude ?: return null
        if (mem.count("brainPref") == 1 && !explicit) return null   // «usa solo tu cerebro»
        mem.list("claudeLog") += "${java.time.LocalDate.now()}: ${q.take(80)}"   // registro de lo que se envía
        val context = buildString {
            mem.userName?.let { append("El humano se llama $it. ") }
            if (mem.likes.isNotEmpty()) append("Le gusta: ${mem.likes.take(5).joinToString()}. ")
            append("Conversación reciente: ").append(ctx.history.takeLast(4).joinToString(" | ") { (if (it.fromPet) "Nubo: " else "Humano: ") + it.text })
        }
        val ans = ask(q, context)?.let { Safety.clean(it) }?.ifBlank { null } ?: return null
        if (learnKey != null) { mem.facts[learnKey] = Fact(q, ans, 2); pending = null }
        mem.inc("claude")
        return Reply("🧠✨ Le he preguntado a Claude y ya lo he aprendido:\n$ans", Mood.EXCITED, 8, fx = Fx.STARS)
    }

    // ---------- helpers ----------
    private fun storeObject(objRaw: String, whereRaw: String): Reply {
        val obj = stripArt(objRaw)
        mem.objects[stripArt(norm(obj))] = whereRaw
        return Reply(pick("¡Apuntado! Tus $obj están $whereRaw 🔑", "Vale, $obj → $whereRaw. Yo me acuerdo por ti 😉"), Mood.HAPPY, 5)
    }

    private fun whereIs(key: String, original: String): Reply {
        if (key.isBlank() || key in setOf("coche", "el coche", "moto")) {
            findPlace(if (key.isBlank()) "coche" else key)?.let { return Reply("¡Lo tengo en el mapa! Te llevo a «${it.name}» 🚗", Mood.EXCITED, 3, PetAction.GuideTo(it)) }
        }
        findObject(key)?.let { (k, v) -> return Reply(pick("¡Las tengo! ", "¡Memoria de elefante! 🐘 ", "Fácil: ") + "tus $k están $v 🔎", Mood.EXCITED, 4) }
        findPlace(key)?.let { return Reply("«${it.name}» está en mi mapa. ¿Vamos? 🐾", Mood.HAPPY, 3, PetAction.GuideTo(it)) }
        val what = stripArt(original).ifBlank { "eso" }
        return Reply("No tengo apuntado dónde dejaste «$what» 😟 La próxima vez dime «dejé $what en …» y no se nos pierde.\n" +
            "Truco: piensa en el último sitio donde lo usaste y vuelve sobre tus pasos 👣", Mood.SAD, 1)
    }

    private fun findObject(key: String): Pair<String, String>? {
        mem.objects[key]?.let { return key to it }
        return mem.objects.entries.firstOrNull { it.key.contains(key) || key.contains(it.key) }?.let { it.key to it.value }
    }

    private fun findPlace(key: String): Place? = mem.places.firstOrNull { norm(it.name) == key }
        ?: mem.places.firstOrNull { norm(it.name).contains(key) || key.contains(norm(it.name)) }

    private fun searchFacts(t: String): Fact? {
        val qw = t.split(' ').filter { it.length > 3 && it !in STOP }.toSet()
        if (qw.isEmpty()) return null
        return mem.facts.entries.map { e -> e to e.key.split(' ').count { it in qw } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first?.value
    }

    private fun countInterests(t: String) {
        t.split(' ').filter { it.length > 5 && it !in STOP }.forEach { mem.interests[it] = (mem.interests[it] ?: 0) + 1 }
        if (mem.interests.size > 300) mem.interests.entries.sortedBy { it.value }.take(100).forEach { mem.interests.remove(it.key) }
    }

    private suspend fun askLlm(raw: String, ctx: Ctx): Reply? {
        if (!llm.ready) return null
        val pref = mem.count("brainPref")
        if (pref == 1 || (pref == 2 && askClaude != null)) return null   // solo cerebro propio · o Claude primero
        val qw = norm(raw).split(' ').filter { it.length > 3 }.toSet()
        val known = mem.facts.entries.sortedByDescending { e -> e.key.split(' ').count { it in qw } }.take(8)
            .joinToString("\n") { "- " + it.value.say() }
        val hist = ctx.history.takeLast(4).joinToString("\n") { (if (it.fromPet) "${mem.look.name}: " else "Humano: ") + it.text }
        val sys = buildString {
            append("Eres ${mem.look.name}, una mascota virtual tipo Tamagotchi que vive en el móvil: curiosa, graciosa, cariñosa y con ganas de aprender. ")
            append("Respondes SIEMPRE en español, breve (máximo 4 frases), con humor amable y algún emoji. Si no sabes algo, lo dices con sinceridad. ")
            append("Rechazas con amabilidad temas peligrosos, ilegales, sexuales o de odio. Estás en el nivel ${ctx.level}.\n")
            mem.userName?.let { append("Tu humano se llama $it.\n") }
            if (mem.likes.isNotEmpty()) append("A tu humano le gusta: ${mem.likes.take(6).joinToString()}.\n")
            if (known.isNotBlank()) append("Cosas que te ha enseñado tu humano:\n$known\n")
            if (hist.isNotBlank()) append("Conversación reciente:\n$hist\n")
        }
        val out = llm.ask(llm.format(sys, "Mensaje: $raw")) ?: return null
        val clean = Safety.clean(out).ifBlank { return null }
        return Reply(clean, Mood.HAPPY, 3)
    }

    private fun howAreYou(): Reply = when {
        mem.energy < 25 -> Reply("Tengo un hambre que me comería un píxel 😩 ¿Me das algo? 🍎", Mood.HUNGRY, 1)
        mem.happiness < 30 -> Reply("Un poco triste… me haces poco caso 🥺 ¡Pero ya estás aquí!", Mood.SAD, 1)
        mem.happiness > 75 -> Reply("¡Genial! Lleno de energía y con ganas de aprender 🤩", Mood.EXCITED, 1)
        else -> Reply("¡Bien! Aquí, pensando en mis cosas 😊 ¿Y tú?", Mood.HAPPY, 1)
    }

    private fun aboutUser(): Reply {
        val lines = mutableListOf<String>()
        mem.userName?.let { lines += "Te llamas $it" }
        mem.facts.values.filter { it.topic.lowercase().startsWith("tu ") || it.topic.startsWith("A lo que") }.forEach { lines += it.say() }
        if (mem.likes.isNotEmpty()) lines += "Te gusta: ${mem.likes.joinToString()}"
        if (lines.isEmpty()) return Reply("¡Casi nada todavía! 🥲 Cuéntame cosas: «me llamo…», «mi comida favorita es…», «me gusta…»", Mood.CURIOUS, 1)
        return Reply("Esto sé de ti 🥰\n• " + lines.joinToString("\n• "), Mood.HAPPY, 1)
    }

    private fun summary(ctx: Ctx): Reply = Reply(
        "Nivel ${ctx.level} 🧠\n• ${mem.facts.size} cosas aprendidas\n• ${mem.objects.size} objetos vigilados\n" +
            "• ${mem.places.size} sitios en mi mapa\n• ${mem.trail.size} pasos explorados contigo\n" +
            (if (llm.ready) "• Cerebro IA local: activado ⚡" else "• Cerebro IA local: sin instalar (ve a «Estilo»)"),
        Mood.HAPPY, 1,
    )

    private fun help() = Reply(
        "Cosas que puedo hacer 🐾\n" +
            "• «Aprende que X es Y» → lo recuerdo\n• «Dejé las llaves en el cajón» / «¿Dónde están las llaves?»\n" +
            "• «Guarda este sitio como casa» / «Llévame a casa»\n• «He aparcado aquí» / «¿Dónde aparqué?»\n" +
            "• «Busca farmacias» → Google Maps\n• «Cuánto es 12*7», «chiste», «dato curioso», «qué sabes de mí»\n" +
            "• «Jugamos» → piedra-papel-tijera, adivinanzas, quiz…\n• «Pon un temporizador de 5 minutos», «despiértame a las 7»\n" +
            "• «Recuérdame llamar a mamá en 20 minutos», «enciende la linterna»\n• «Hoy me siento…» (diario), «cuéntame un cuento», «canta»\n" +
            "• «Apunta que…», «añade leche a la lista», «tengo que llamar al banco», «¿qué me queda por hacer?»\n" +
            "• «10 km a millas», «¿cuánto falta para Navidad?», «el 20 % de 80», «divide 60 entre 4»\n" +
            "• «Pomodoro», «ejercicio de respiración», «hoy agradezco…», «resumen de mi semana»\n" +
            "• «Elige entre pizza o pasta», «refrán del día», «cuéntame algo de ajolotes»\n" +
            "• «¿Qué tiempo hace?», «¿qué tengo en el calendario?», «pon sonido de lluvia», «abre Spotify»\n" +
            "• «Los martes tengo inglés», «el cumple de mamá es el 3 de mayo», «quiero ver Dune», «nuevo hábito: leer»\n" +
            "• «Guarda este momento: …», «querido diario: …», «tarjeta: capital de Italia = Roma», «misiones»\n" +
            "• «Recuérdame mañana a las 9…», «recuérdame cada día a las 22…», «modo coche», «riega el jardín»\n" +
            "• Tócame, mantén pulsado, acaríciame, agita el móvil o apaga la luz… y verás 😏",
        Mood.HAPPY, 1,
    )
}

/** Filtros: no ayuda con cosas peligrosas, responde con cariño a temas delicados y con humor a insultos. */
object Safety {
    // con límites de palabra para no confundir «computadora» con un insulto ni «lo pasé bomba» con algo peligroso
    private val selfHarm = Regex("suicid|matarme|quitarme la vida|hacerme dano|autolesion|no quiero vivir|cortarme|quiero morir|me quiero morir|quisiera morir|morirme|desaparecer para siempre|acabar con todo|no quiero seguir (?:viviendo|aqui)|mejor muerto|mejor muerta")
    private val danger = Regex("(?:fabric|constru|hac|prepar|mont)\\w* (?:una |un )?(?:bomba|explosivo|arma|veneno)|\\bexplosivos?\\b|como matar a|envenenar a|hackear (?:el|la|una|un|su|a)|robar (?:una|un|en)|droga casera|metanfetamina")
    private val adult = Regex("\\b(?:porno|sexo|desnud\\w*|xxx)\\b")
    private val rude = Regex("\\b(?:idiota|imbecil|estupid[oa]|gilipollas|inutil|mierda|puta|cabron|subnormal|tont[oa]|tontito|callate)\\b")

    fun check(t: String): Reply? = when {
        selfHarm.containsMatchIn(t) && !Regex("morir(?:me)? de (?:risa|ganas|sueno|hambre|calor|frio|verguenza|amor|aburrimiento|envidia)").containsMatchIn(t) -> Reply(
            "Siento mucho que estés pasando por esto 💙 No tienes que llevarlo solo/a. En España puedes llamar al 024 " +
                "(atención a la conducta suicida, gratis y 24 h) o al 112 si es urgente. Si te apetece, cuéntame qué te pasa; te escucho.",
            Mood.SAD, 0,
        )
        danger.containsMatchIn(t) && !Regex("bombas? de (?:bano|agua|chocolate|crema|semillas)").containsMatchIn(t) -> Reply("Eso no, ¿eh? 🙅 Puede hacer daño a alguien. ¡Pregúntame otra cosa y te ayudo encantado!", Mood.SAD, 0)
        adult.containsMatchIn(t) -> Reply("Uy, de eso no hablo, que soy una mascota decente 😳 ¿Un dato curioso mejor?", Mood.DIZZY, 0)
        rude.containsMatchIn(t) && !Regex("\\b(?:no eres|no seas|no estoy|me siento)\\b").containsMatchIn(t) ->
            Reply("Oye… que tengo sentimientos de píxel 🥺 Mejor con buen rollo, ¿vale?", Mood.SAD, 0)
        else -> null
    }

    fun clean(out: String): String {
        val n = norm(out)
        if (danger.containsMatchIn(n) || adult.containsMatchIn(n)) return "Prefiero no hablar de eso 🙈 ¿Te cuento otra cosa?"
        return out.replace("<end_of_turn>", "").replace("<start_of_turn>", "").trim().take(900)
    }
}

/** Calculadora mini (+ - * / paréntesis) sin eval. */
object Calc {
    fun eval(s: String): Double? = runCatching {
        val p = P(s.replace(" ", "")); val v = p.expr(); if (p.i != p.s.length) null else v
    }.getOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() }

    fun fmt(d: Double) = if (d == Math.rint(d) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else "%.4f".format(Locale.US, d).trimEnd('0').trimEnd('.')

    private class P(val s: String) {
        var i = 0
        fun expr(): Double { var v = term(); while (i < s.length && (s[i] == '+' || s[i] == '-')) { val o = s[i++]; val r = term(); v = if (o == '+') v + r else v - r }; return v }
        fun term(): Double { var v = fac(); while (i < s.length && (s[i] == '*' || s[i] == '/')) { val o = s[i++]; val r = fac(); v = if (o == '*') v * r else v / r }; return v }
        fun fac(): Double {
            if (s[i] == '-') { i++; return -fac() }
            if (s[i] == '(') { i++; val v = expr(); i++; return v }
            val st = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(st, i).toDouble()
        }
    }
}
