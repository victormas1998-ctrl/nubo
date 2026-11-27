package com.nubo.pet

import java.time.LocalDate
import kotlin.random.Random

/**
 * Tanda 7 de mejoras, sin conexión: qué hay en cada sitio, historial de objetos, cosas prestadas,
 * Simón dice, sopa de letras, carrera de ajolotes, tres en raya a dos, lo que habéis visto,
 * recomendaciones, canciones más escuchadas, noche de pelis, capítulos de series, música por ánimo,
 * chiste diario, estiramientos, dormir mejor, objetivo de pasos, modo desconexión, horas de sueño,
 * linterna SOS, abrir apps y ajustes, batería, espacio libre, alarmas puestas, agua bebida y
 * registro de lo que se envía a Claude.
 */
class Extras4(private val mem: Memory, private val rnd: Random) {

    sealed interface G
    class Simon(val seq: MutableList<Int> = mutableListOf(), var round: Int = 0) : G
    class Soup(val words: List<String>, val found: MutableSet<String> = mutableSetOf(), val grid: List<String>) : G
    class Race(val pick: Int = -1) : G
    class Ttt2(val b: CharArray = CharArray(9) { ' ' }, var turn: Char = 'X') : G
    var game: G? = null
        private set
    fun stop() { game = null }

    private fun pick(vararg o: String) = o[rnd.nextInt(o.size)]
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }

    private val colors = listOf("🔴" to "rojo", "🟢" to "verde", "🔵" to "azul", "🟡" to "amarillo")

    fun skills(t: String, raw: String, orig: (MatchResult, Int) -> String, battery: Int, steps: Int, today: LocalDate = LocalDate.now()): Reply? {
        // 📦 qué hay en un sitio (búsqueda inversa) e historial de un objeto
        Regex("^que (?:hay|tengo|guardo|deje|he dejado) (?:en|dentro de|encima de|debajo de) (?:el |la |los |las |mi |mis )?(.+)$").find(t)?.let { m ->
            val q = stripArt(m.groupValues[1])
            val hits = mem.objects.filter { norm(it.value).contains(q) }.keys
            return if (hits.isEmpty()) Reply("📦 No tengo apuntado nada en «${orig(m, 1)}». Dime «he dejado X en ${orig(m, 1)}».", Mood.CURIOUS, 0)
            else Reply("📦 En «${orig(m, 1)}» tienes: ${hits.joinToString(", ")}", Mood.HAPPY, 1)
        }
        Regex("^(?:donde (?:estaba|estaban|estuvo|estuvieron|ha estado|han estado) antes|historial de) (?:el |la |los |las |mis |mi |tus |tu )?(.+)$").find(t)?.let { m ->
            val q = stripArt(m.groupValues[1])
            val h = mem.lists.entries.firstOrNull { it.key == "objhist:$q" || (it.key.startsWith("objhist:") && it.key.contains(q)) }?.value
            return if (h.isNullOrEmpty()) Reply("🗂️ No recuerdo otros sitios para «${orig(m, 1)}».", Mood.CURIOUS, 0)
            else Reply("🗂️ Antes, «${orig(m, 1)}» estuvo: ${h.takeLast(5).reversed().joinToString(" ← ")}", Mood.HAPPY, 1)
        }

        // 🤝 cosas prestadas
        Regex("^(?:le he prestado|le preste|he prestado) (.+?) a (.+)$").find(t)?.let { m ->
            val what = orig(m, 1); val who = orig(m, 2)
            mem.list("prestado") += "$what|$who|${today.toEpochDay()}"
            return Reply("🤝 Apuntado: «$what» lo tiene $who. Ya te lo recordaré si se olvida 😉", Mood.HAPPY, 2)
        }
        Regex("^(?:(.+?) me ha devuelto|me han devuelto|me ha devuelto|ya me devolvio|ya me han devuelto) (.+)$").find(t)?.let { m ->
            val q = norm(m.groupValues[2]).let(::stripArt)
            val l = mem.list("prestado"); val hit = l.firstOrNull { norm(it.substringBefore('|')).contains(q) } ?: return@let
            l.remove(hit)
            return Reply("✅ ¡Genial! «${hit.substringBefore('|')}» ha vuelto a casa 🏠", Mood.EXCITED, 2)
        }
        if (has(t, "que he prestado", "cosas prestadas", "a quien le he prestado", "quien tiene mis cosas")) {
            val l = mem.list("prestado")
            return if (l.isEmpty()) Reply("🤝 No tienes nada prestado.", Mood.HAPPY, 0)
            else Reply("🤝 Prestado:\n" + l.joinToString("\n") { e -> val p = e.split('|'); val days = today.toEpochDay() - (p.getOrNull(2)?.toLongOrNull() ?: today.toEpochDay())
                "• ${p[0]} → ${p.getOrNull(1)} (hace $days días)" }, Mood.HAPPY, 1)
        }

        // 🎬 lo que habéis visto, recomendaciones, canciones y series
        if (has(t, "que hemos visto", "que hemos escuchado", "lo que hemos visto")) {
            if (mem.watched.isEmpty()) return Reply("🍿 Aún no hemos visto nada juntos. ¡Pon un vídeo y salgo a verlo contigo!", Mood.CURIOUS, 0)
            return Reply("🍿 Lo último que vimos o escuchamos:\n" + mem.watched.takeLast(8).reversed().joinToString("\n") { "• ${it.first.take(60)} (${it.second})" }, Mood.HAPPY, 1)
        }
        if (has(t, "canciones mas escuchadas", "lo que mas escucho", "mi top", "lo mas escuchado")) {
            val top = mem.watched.groupingBy { it.first }.eachCount().entries.sortedByDescending { it.value }.take(5)
            return if (top.isEmpty()) Reply("🎧 Aún no sé qué escuchas. ¡Pon música y me entero!", Mood.CURIOUS, 0)
            else Reply("🎧 Tu top:\n" + top.mapIndexed { i, e -> "${i + 1}. ${e.key.take(50)} (${e.value})" }.joinToString("\n"), Mood.EXCITED, 1)
        }
        if (has(t, "recomiendame algo", "que veo", "que me recomiendas", "recomiendame una peli", "que puedo ver")) {
            val opts = mem.lists["pelis"].orEmpty().map { "🎬 Tienes pendiente «$it»" } +
                mem.facts.filterKeys { it.startsWith("opinion ") }.values.map { "Como te gustó ${it.topic.removePrefix("tu opinión sobre ")}, busca algo parecido 😉" } +
                mem.likes.map { "Algo de $it, que te encanta 💖".replace("de el ", "del ") }
            return Reply(if (opts.isEmpty()) "No te conozco lo bastante aún 🤔 Dime «quiero ver…» o «me ha gustado… porque…» y te recomendaré mejor." else "🍿 " + opts.random(rnd), Mood.CURIOUS, 1)
        }
        if (has(t, "noche de pelis", "noche de peli", "vamos a ver una peli")) {
            val next = mem.lists["pelis"]?.randomOrNull(rnd)
            return Reply("🍿🌙 ¡Noche de pelis! Pon el móvil en «No molestar» y yo me quedo calladito." + (next?.let { " ¿Qué tal «$it», que la tenías pendiente?" } ?: ""), Mood.EXCITED, 1)
        }
        Regex("^(?:voy por|estoy en|he visto hasta) el (?:capitulo|episodio) (\\d+)(?: de la temporada (\\d+))? de (.+)$").find(t)?.let { m ->
            val show = orig(m, 3).trim(); val ep = m.groupValues[1]; val season = m.groupValues[2]
            mem.lists["serie:${norm(show)}"] = arrayListOf(if (season.isNotEmpty()) "T$season · capítulo $ep" else "capítulo $ep")
            return Reply("📺 Apuntado: en «$show» vas por el ${if (season.isNotEmpty()) "T$season · " else ""}capítulo $ep.", Mood.HAPPY, 2)
        }
        Regex("^(?:por que|en que) (?:capitulo|episodio) (?:voy|iba|estoy) (?:de|en) (.+)$").find(t)?.let { m ->
            val q = norm(m.groupValues[1]).let(::stripArt)
            val e = mem.lists.entries.firstOrNull { it.key.startsWith("serie:") && it.key.contains(q) }
            return if (e == null) Reply("📺 No tengo apuntado por dónde vas en «${orig(m, 1)}».", Mood.CURIOUS, 0)
            else Reply("📺 En «${orig(m, 1)}» ibas por el ${e.value.firstOrNull()}.", Mood.HAPPY, 1)
        }
        Regex("^(?:pon|ponme|reproduce|quiero escuchar) (?:musica|canciones|algo) (?:para|de) (.+)$|^(?:pon|ponme|reproduce) (?:la cancion |el disco |musica de )?(.+)$").find(t)?.let { m ->
            val mood = m.groupValues[1]
            val q = when {
                mood.isNotEmpty() -> when {
                    has(mood, "feliz", "alegr", "animar", "fiesta", "bailar") -> "música alegre para bailar"
                    has(mood, "relaj", "dormir", "tranquil", "estudiar", "concentr") -> "música relajante"
                    has(mood, "triste", "llorar") -> "canciones tristes"
                    has(mood, "deporte", "correr", "entrenar", "gimnasio") -> "música para entrenar"
                    else -> orig(m, 1)
                }
                else -> orig(m, 2)
            }
            if (q.split(' ').size > 8 || has(t, "linterna", "temporizador", "alarma", "despertador", "cronometro", "recordatorio", "nota", "tarea", "habito", "modo", "la luz", "el mapa")) return@let
            return Reply("🎵 ¡Marchando «$q»! Abro tu app de música 🎧", Mood.EXCITED, 1, PetAction.PlayMusic(q))
        }
        if (has(t, "mandame un chiste cada dia", "chiste diario", "chiste del dia cada dia")) {
            mem.counters["dailyJoke"] = 1
            return Reply("😂 ¡Hecho! Cada día a la hora de comer te mando un chiste (di «quita el chiste diario» para pararlo).", Mood.EXCITED, 1)
        }
        if (has(t, "quita el chiste diario", "no me mandes chistes")) { mem.counters["dailyJoke"] = 0; return Reply("Vale, sin chistes diarios 😢", Mood.SAD, 0) }

        // 🧘 bienestar
        if (has(t, "estiramientos", "estirar", "vamos a estirar")) {
            return Reply("🤸 Estiramientos de 2 minutos (yo te imito):\n1️⃣ Cuello: inclina la cabeza a cada lado, 15 s.\n2️⃣ Hombros: haz círculos hacia atrás, 10 veces.\n" +
                "3️⃣ Brazos: estíralos hacia arriba y crece, 15 s.\n4️⃣ Espalda: gira suavemente el tronco a cada lado.\n5️⃣ Muñecas: círculos en ambos sentidos.\nSin dolor, ¿vale? 💙", Mood.HAPPY, 3, PetAction.Timer(120, "🤸 ¡Fin de los estiramientos!"))
        }
        if (has(t, "ayudame a dormir", "no puedo dormir", "dormir mejor", "me cuesta dormir")) {
            return Reply("🌙 Para dormir mejor:\n• Deja el móvil un rato antes (sí, incluido yo 🥲)\n• Luz tenue y habitación fresquita\n• Respiración 4-7-8 (dímelo y te guío)\n" +
                "• Acostarte y levantarte a la misma hora\n• Si la cabeza no para, apunta lo pendiente: «tengo que…»", Mood.SLEEPY, 2)
        }
        Regex("mi objetivo (?:de pasos )?es (?:de )?(\\d{3,6})(?: pasos)?").find(t)?.let { m ->
            mem.counters["stepGoal"] = m.groupValues[1].toInt()
            return Reply("👣 ¡Objetivo de ${m.groupValues[1]} pasos al día apuntado! Pregúntame «cuántos pasos llevo».", Mood.EXCITED, 2)
        }
        if (has(t, "cuantos pasos", "pasos llevo") && mem.count("stepGoal") > 0 && steps >= 0) {
            val g = mem.count("stepGoal"); val pct = steps * 100 / g
            val bar = "🟩".repeat(minOf(10, pct / 10)) + "⬜".repeat(maxOf(0, 10 - pct / 10))
            return Reply("👣 $steps / $g pasos ($pct %)\n$bar " + if (pct >= 100) "¡¡Objetivo cumplido!! 🏆" else "¡Vamos que tú puedes!", if (pct >= 100) Mood.EXCITED else Mood.HAPPY, if (pct >= 100) 5 else 1,
                fx = if (pct >= 100) Fx.CONFETTI else null)
        }
        Regex("modo desconexion(?: (?:de|durante) (\\d+) ?(?:minutos?|min))?").find(t)?.let { m ->
            val n = (m.groupValues[1].toIntOrNull() ?: 30).coerceIn(5, 240)
            return Reply("📵 Modo desconexión: me voy a dormir $n minutos para que sueltes el móvil. ¡Disfruta del mundo real! 🌳", Mood.SLEEPY, 3,
                PetAction.Timer(n * 60, "📵 Fin de la desconexión. ¿Qué tal ha ido?"))
        }
        if (has(t, "cuanto duermo", "cuantas horas duermo", "horas de sueno")) {
            val mins = ((mem.wakeMin - mem.bedMin) + 1440) % 1440
            return Reply("😴 Según tu horario duermes unas ${mins / 60} h ${mins % 60} min (de %02d:%02d a %02d:%02d). ".format(mem.bedMin / 60, mem.bedMin % 60, mem.wakeMin / 60, mem.wakeMin % 60) +
                if (mins < 7 * 60) "Es poquito… ¿probamos a acostarnos antes? 🌙" else "¡Bien descansado! 💤", Mood.SLEEPY, 1)
        }
        Regex("^(?:me he bebido|he bebido|me he tomado|bebi) (un|una|dos|tres|cuatro|\\d+) (?:vasos?|botellas?|botellin(?:es)?) de agua").find(t)?.let { m ->
            val n = mapOf("un" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4)[m.groupValues[1]] ?: m.groupValues[1].toIntOrNull() ?: 1
            val d = today.toEpochDay().toInt()
            if (mem.count("waterDay") != d) { mem.counters["waterDay"] = d; mem.counters["waterGlasses"] = 0 }
            val total = mem.inc("waterGlasses", n)
            return Reply("💧 ¡Apuntado! Llevas $total vaso${if (total == 1) "" else "s"} hoy. " + if (total >= 8) "¡Hidratación de ajolote conseguida! 🏆" else "Objetivo: 8 🥤", Mood.HAPPY, 2)
        }
        if (has(t, "cuanta agua he bebido", "cuantos vasos de agua")) {
            val total = if (mem.count("waterDay") == today.toEpochDay().toInt()) mem.count("waterGlasses") else 0
            return Reply("💧 Hoy llevas $total vaso${if (total == 1) "" else "s"} de agua.", Mood.HAPPY, 0)
        }

        if (has(t, "cuantos km", "cuantos kilometros", "cuanto he andado esta semana", "cuanto he caminado esta semana")) {
            val week = (today.toEpochDay() / 7).toInt()
            val m = if (mem.count("walkWeek") == week) mem.count("walkMeters") else 0
            return Reply("🥾 Esta semana hemos andado unos ${"%.1f".format(m / 1000f)} km juntos (con la app abierta y el GPS activo).", Mood.HAPPY, 1)
        }
        if (has(t, "como lo he cuidado", "como te he cuidado", "historial de cuidados", "te cuido bien")) {
            val week = (today.toEpochDay() / 7).toInt()
            fun c(k: String) = if (mem.count("wkStamp") == week) mem.count(k) else 0
            val total = c("wkFeeds") + c("wkPets") + c("wkBaths") + c("wkPlays")
            return Reply("🧾 Esta semana: 🍽️ ${c("wkFeeds")} comidas · 🫶 ${c("wkPets")} mimos · 🛁 ${c("wkBaths")} baños · ⚽ ${c("wkPlays")} juegos\n" +
                when { total >= 40 -> "🏅 ¡Diploma de mejor cuidador! Soy el ajolote más feliz del mundo"; total >= 15 -> "¡Me cuidas genial! 💖"; else -> "Un poquito más de cariño no me vendría mal 🥺" },
                Mood.LOVE, 1)
        }
        // 📱 utilidades del móvil
        if (Regex("(?:linterna|luz) (?:en )?(?:modo )?sos|^sos$|senal de socorro").containsMatchIn(t))
            return Reply("🆘 Linterna en modo SOS (··· ––– ···). Si es una emergencia de verdad, llama al 112.", Mood.CURIOUS, 1, PetAction.TorchSos)
        Regex("^(?:abre|abreme|lanza|inicia) (?:la app (?:de )?|la aplicacion (?:de )?)?(.+)$").find(t)?.let { m ->
            val name = m.groupValues[1].trim()
            val settings = mapOf("wifi" to "wifi", "bluetooth" to "bluetooth", "brillo" to "display", "pantalla" to "display", "sonido" to "sound",
                "bateria" to "battery", "ajustes" to "settings", "configuracion" to "settings", "ubicacion" to "location", "datos" to "data")
            settings.entries.firstOrNull { name.endsWith(it.key) && has(name, "ajustes", "configuracion", "opciones") || name == it.key }?.let { e ->
                return Reply("⚙️ Abro los ajustes de ${e.key}.", Mood.HAPPY, 1, PetAction.OpenSettings(e.value))
            }
            if (has(name, "mapa", "brujula", "juegos", "estilo", "linterna", "notas", "lista", "tareas") || name.split(' ').size > 3) return@let
            return Reply("📱 ¡Abriendo «${orig(m, 1)}»!", Mood.EXCITED, 1, PetAction.OpenApp(orig(m, 1)))
        }
        if (has(t, "cuanta bateria", "bateria me queda", "nivel de bateria", "como va la bateria")) {
            return Reply(if (battery < 0) "No consigo leer la batería 🔋🤔" else "🔋 Te queda un $battery %. " + when {
                battery <= 15 -> "¡Enchúfame ya, que me desmayo! 🔌"; battery <= 40 -> "Mejor cargar pronto."; else -> "¡Vamos bien! ⚡" }, Mood.HAPPY, 0)
        }
        if (has(t, "espacio libre", "cuanto espacio", "memoria del movil", "almacenamiento"))
            return Reply("💾 Miro el espacio de tu móvil…", Mood.CURIOUS, 0, PetAction.Storage)
        if (has(t, "que alarmas me has puesto", "mis alarmas", "alarmas que has puesto")) {
            val l = mem.lists["alarmas"].orEmpty()
            return if (l.isEmpty()) Reply("⏰ No te he puesto ninguna alarma todavía.", Mood.CURIOUS, 0)
            else Reply("⏰ Alarmas que te he puesto (en tu app de reloj):\n" + l.takeLast(8).joinToString("\n") { "• $it" }, Mood.HAPPY, 0)
        }
        if (has(t, "que le has enviado a claude", "que le has preguntado a claude", "registro de claude")) {
            val l = mem.lists["claudeLog"].orEmpty()
            return if (l.isEmpty()) Reply("🧠 No le he enviado nada a Claude. Solo lo hago si tienes la clave puesta y me pides algo que no sé.", Mood.HAPPY, 0)
            else Reply("🧠 Lo último que le pregunté a Claude:\n" + l.takeLast(8).joinToString("\n") { "• $it" }, Mood.HAPPY, 0)
        }

        // 🎮 juegos
        if (has(t, "simon dice", "juego de colores", "juego de memoria")) {
            val g = Simon(); g.seq += rnd.nextInt(4); game = g
            return Reply("🎨 ¡Simón dice! Repite los colores en orden (escribe sus nombres):\n" + g.seq.joinToString(" ") { colors[it].first }, Mood.EXCITED, 1)
        }
        if (has(t, "sopa de letras")) return newSoup()
        if (has(t, "carrera de ajolotes", "apostamos", "hagamos una apuesta")) {
            game = Race()
            return Reply("🏁 ¡Carrera de ajolotes! ¿Por quién apuestas?\n1️⃣ Rayo 🦎  2️⃣ Burbuja 🫧  3️⃣ Gusi 🪱  4️⃣ Turbo 💨", Mood.EXCITED, 1)
        }
        if (has(t, "tres en raya a dos", "tres en raya para dos", "tres en raya con un amigo", "tres en raya entre dos")) {
            val g = Ttt2(); game = g
            return Reply("❌⭕ Tres en raya para dos en el mismo móvil. Empieza ❌: di un número del 1 al 9.\n" + board(g.b), Mood.EXCITED, 1)
        }
        return null
    }

    // ------------------------------------------------------------ juegos
    private val keycaps = listOf("1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣", "8️⃣", "9️⃣")
    private fun board(b: CharArray) = (0..2).joinToString("\n") { r -> (0..2).joinToString("") { c -> val i = r * 3 + c; when (b[i]) { 'X' -> "❌"; 'O' -> "⭕"; else -> keycaps[i] } } }
    private val lines = listOf(intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6))

    private val soupWords = listOf("ajolote", "burbuja", "lago", "agua", "pez", "alga", "cola", "nadar", "rana", "concha", "playa", "ola", "sol", "luna", "nube", "rio")
    private fun newSoup(): Reply {
        val size = 7
        val grid = Array(size) { CharArray(size) { ' ' } }
        val words = soupWords.shuffled(rnd).filter { it.length <= size }.take(10)
        val placed = mutableListOf<String>()
        for (w in words) {
            if (placed.size == 4) break
            repeat(30) {
                if (w in placed) return@repeat
                val horiz = rnd.nextBoolean(); val r = rnd.nextInt(if (horiz) size else size - w.length + 1); val c = rnd.nextInt(if (horiz) size - w.length + 1 else size)
                val ok = w.indices.all { k -> val ch = if (horiz) grid[r][c + k] else grid[r + k][c]; ch == ' ' || ch == w[k] }
                if (ok) { w.indices.forEach { k -> if (horiz) grid[r][c + k] = w[k] else grid[r + k][c] = w[k] }; placed += w }
            }
        }
        val abc = "abcdefghijlmnoprstuvz"
        for (r in 0 until size) for (c in 0 until size) if (grid[r][c] == ' ') grid[r][c] = abc[rnd.nextInt(abc.length)]
        val rows = grid.map { it.joinToString(" ").uppercase() }
        game = Soup(placed, grid = rows)
        return Reply("🔍 Sopa de letras: hay ${placed.size} palabras del agua escondidas (en horizontal → o vertical ↓). Dímelas:\n" + rows.joinToString("\n"), Mood.CURIOUS, 1, fx = Fx.QUESTION)
    }

    fun play(t: String): Reply? {
        val g = game ?: return null
        if (Regex("^(para|basta|salir|me rindo|dejalo|paso|ya no)\\b").containsMatchIn(t)) {
            game = null
            return when (g) {
                is Soup -> Reply("🔍 Faltaban: ${(g.words - g.found).joinToString(", ")}", Mood.HAPPY, 0)
                is Simon -> Reply("🎨 Llegaste a la ronda ${g.round}.", Mood.HAPPY, 0)
                is Race -> Reply("🏁 Carrera cancelada.", Mood.HAPPY, 0)
                is Ttt2 -> Reply("🤝 Partida terminada.", Mood.HAPPY, 0)
            }
        }
        if (t.split(' ').size > 8) return null
        return when (g) {
            is Simon -> {
                val said = t.split(' ').mapNotNull { w -> colors.indexOfFirst { it.second == w || it.second.startsWith(w) && w.length >= 3 }.takeIf { it >= 0 } }
                if (said.isEmpty()) return null
                if (said == g.seq) {
                    g.round++; g.seq += rnd.nextInt(4)
                    Reply("✅ ¡Bien! Ronda ${g.round + 1}:\n" + g.seq.joinToString(" ") { colors[it].first }, Mood.EXCITED, 1)
                } else {
                    game = null; mem.inc("games"); if (g.round >= 5) mem.inc("wins")
                    if (g.round > mem.count("bestSimon")) mem.counters["bestSimon"] = g.round
                    Reply("❌ ¡Uy! Era: " + g.seq.joinToString(" ") { colors[it].second } + "\n🏁 Llegaste a ${g.round} rondas (récord: ${mem.count("bestSimon")}).", Mood.CURIOUS, 1 + g.round)
                }
            }
            is Soup -> {
                val hit = g.words.firstOrNull { t.split(' ').contains(it) } ?: return if (t.split(' ').size == 1 && t.length >= 2) Reply("No está 🙈 Sigue buscando.", Mood.CURIOUS, 0) else null
                if (hit in g.found) return Reply("¡Esa ya la encontraste! 😄", Mood.CURIOUS, 0)
                g.found += hit
                if (g.found.size == g.words.size) { game = null; mem.inc("games"); mem.inc("wins"); Reply("🎉 ¡Las has encontrado todas! ${g.words.joinToString(", ")}", Mood.EXCITED, 5, fx = Fx.CONFETTI) }
                else Reply("✅ ¡«$hit»! Te quedan ${g.words.size - g.found.size}.", Mood.EXCITED, 1)
            }
            is Race -> {
                val n = Regex("[1-4]").find(t)?.value?.toInt() ?: listOf("rayo", "burbuja", "gusi", "turbo").indexOfFirst { t.contains(it) }.takeIf { it >= 0 }?.plus(1) ?: return null
                game = null; mem.inc("games")
                val names = listOf("Rayo 🦎", "Burbuja 🫧", "Gusi 🪱", "Turbo 💨")
                val order = (1..4).shuffled(rnd)
                val track = order.mapIndexed { pos, i -> "·".repeat(listOf(8, 6, 4, 2)[pos]) + names[i - 1] + if (pos == 0) " 🏁" else "" }.joinToString("\n")
                if (order.first() == n) { mem.inc("wins"); Reply("$track\n🏆 ¡Ha ganado ${names[n - 1]}! ¡Acertaste!", Mood.EXCITED, 5, fx = Fx.CONFETTI) }
                else Reply("$track\n¡Ha ganado ${names[order.first() - 1]}! Tu ${names[n - 1]} llegó ${order.indexOf(n) + 1}º. ¿Otra? 😅", Mood.CURIOUS, 1)
            }
            is Ttt2 -> {
                val n = Regex("\\b([1-9])\\b").find(t)?.groupValues?.get(1)?.toInt() ?: return null
                if (g.b[n - 1] != ' ') return Reply("¡Ocupada! 👀\n" + board(g.b), Mood.CURIOUS, 0)
                g.b[n - 1] = g.turn
                val win = lines.any { l -> l.all { g.b[it] == g.turn } }
                when {
                    win -> { game = null; mem.inc("games"); Reply(board(g.b) + "\n🏆 ¡Gana ${if (g.turn == 'X') "❌" else "⭕"}!", Mood.EXCITED, 3, fx = Fx.CONFETTI) }
                    g.b.none { it == ' ' } -> { game = null; mem.inc("games"); Reply(board(g.b) + "\n🤝 ¡Empate!", Mood.HAPPY, 2) }
                    else -> { g.turn = if (g.turn == 'X') 'O' else 'X'; Reply(board(g.b) + "\nTurno de ${if (g.turn == 'X') "❌" else "⭕"}", Mood.CURIOUS, 0) }
                }
            }
        }
    }
}
