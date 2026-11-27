package com.nubo.pet

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.random.Random

/**
 * Tanda 2 de mejoras, sin conexión: personas y fechas importantes, pelis y libros, regalos, hábitos,
 * cosas que te hacen feliz, ánimo, retos, meditación, regla 20-20-20, divisas, días entre fechas,
 * cronómetro, inglés (palabra del día y traductor), tablas de multiplicar, corregir y olvidar datos,
 * «¿qué preferirías?», poemas, opiniones de comida, logros, días malos y cuatro juegos nuevos.
 */
class Extras2(private val mem: Memory, private val rnd: Random) {

    sealed interface G
    class Animal(val idx: Int, var clue: Int = 0) : G
    class Mental(var n: Int = 0, var ok: Int = 0, var a: Int = 0, val start: Long = System.currentTimeMillis()) : G
    class Anagram(val word: String, var tries: Int = 0) : G
    class Chain(var last: String, val used: MutableSet<String> = mutableSetOf(), var turns: Int = 0) : G
    class Times(val table: Int, var n: Int = 0, var ok: Int = 0, var a: Int = 0) : G

    var game: G? = null
        private set
    fun stop() { game = null }

    /** Último dato aprendido (para «no, eso está mal»). */
    var lastLearned: String? = null

    private fun pick(vararg o: String) = o[rnd.nextInt(o.size)]
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val monthRe = months.joinToString("|") + "|setiembre"
    private fun monthOf(s: String) = months.indexOf(s).let { if (it < 0) 9 else it + 1 }
    private fun withPunct(raw: String, s: String): String {
        val words = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return s
        return Regex(words.joinToString("[\\s,;.]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE).find(raw)?.value ?: s
    }
    private fun nextOcc(m: Int, d: Int, today: LocalDate): LocalDate? {
        for (y in today.year..today.year + 8) { val x = runCatching { LocalDate.of(y, m, d) }.getOrNull() ?: continue; if (!x.isBefore(today)) return x }
        return null
    }
    /** «mi madre», «mama», «la abuela» -> «mi madre» / «mama» / «abuela» (clave estable). */
    private fun personKey(s: String) = norm(s).replace(Regex("^(?:a |de )?(?:mi|mis|tu|el|la|los|las) "), "").trim()
    private fun personLabel(s: String) = s.trim().replace(Regex("^(?i)(?:a |de )"), "")

    // ------------------------------------------------------------ contenidos
    private val wouldYouRather = listOf(
        "¿Preferirías poder volar o ser invisible?", "¿Preferirías vivir en la playa o en la montaña?",
        "¿Preferirías hablar con los animales o hablar todos los idiomas?", "¿Preferirías no volver a comer pizza o no volver a comer chocolate?",
        "¿Preferirías viajar al pasado o al futuro?", "¿Preferirías tener un dragón o ser un dragón?",
        "¿Preferirías ser siempre 10 minutos tarde o 20 minutos pronto?", "¿Preferirías un verano eterno o un invierno eterno?",
        "¿Preferirías leer mentes o ver el futuro?", "¿Preferirías vivir sin música o sin series?",
        "¿Preferirías tener branquias como yo o alas de mariposa?", "¿Preferirías una casa en un árbol o una casa bajo el mar?",
        "¿Preferirías saber cocinar de todo o saber tocar cualquier instrumento?", "¿Preferirías explorar el espacio o el fondo del océano?",
        "¿Preferirías tener un botón de pausa o uno de rebobinar en tu vida?", "¿Preferirías ser el mejor jugador de un equipo malo o el peor de un equipo campeón?",
        "¿Preferirías no tener que dormir nunca o no tener que comer nunca?", "¿Preferirías teletransportarte o detener el tiempo?",
        "¿Preferirías un gato que habla o un perro que vuela?", "¿Preferirías saber todas las respuestas o hacer siempre las mejores preguntas?",
    )

    private val foodOpinions = mapOf(
        "pizza" to "La pizza me encanta… aunque la pizza con piña me tiene confundido 🍍🤔",
        "chocolate" to "¡El chocolate es mi debilidad! Aunque a los ajolotes no nos dejan comerlo 😢🍫",
        "paella" to "¡La paella es arte! Eso sí, sin ajolotes dentro, por favor 🥘",
        "tortilla" to "Tortilla de patatas… ¿con cebolla o sin cebolla? Yo digo CON 🧅 (no me odies)",
        "sushi" to "El sushi me pone nervioso: demasiado pescado mirándome 🍣😅",
        "helado" to "¡Helado! Frío, como me gusta el agua 🍦🧊",
        "brocoli" to "El brócoli parece un arbolito. Me da pena comerme un bosque 🥦",
        "verdura" to "Las verduras son geniales. Dímelo otra vez y quizá me lo crea 🥕😜",
        "hamburguesa" to "Una hamburguesa bien hecha es una obra de ingeniería 🍔",
        "patatas" to "Patatas fritas: el mejor invento humano después de los acuarios 🍟",
        "fruta" to "La fruta es como caramelos que da la naturaleza 🍓🍌",
        "gusanos" to "¡GUSANITOS! Mi plato favorito del universo 🪱😋",
        "cafe" to "El café me pondría a dar vueltas por la pecera a mil por hora ☕🌀",
        "pasta" to "Pasta: larga, corta, en espiral… ¡como mis volteretas! 🍝",
        "tacos" to "¡Tacos! Soy mexicano de corazón, así que obvio que sí 🌮🇲🇽",
    )

    private val poemLines1 = listOf("Por la mañana, al despertar,", "Entre burbujas y algún que otro gusano,", "Si el mundo se pone gris,", "Cuando la luna sale a nadar,", "Aunque sea pequeño y rosa,")
    private val poemLines2 = listOf("pienso en %s sin parar,", "tengo un amigo cercano: %s,", "llamo a %s y soy feliz,", "le cuento a %s algo al azar,", "por %s haría cualquier cosa,")
    private val poemLines3 = listOf("porque tiene un corazón enorme", "porque me enseña cada día", "porque sonríe aunque llueva", "porque me cuida con paciencia", "porque nunca se rinde")
    private val poemLines4 = listOf("y conmigo, nadie se aburre ni se duerme. 🦎", "y llena mi pecera de alegría. 🫧", "y hasta las nubes se lo aprueban. ☁️", "y eso, para un ajolote, es pura ciencia. 🔬", "¡y yo con mis branquias le aplaudo siempre! 👏")

    private val affirmations = listOf(
        "Eres más fuerte de lo que crees. Y lo digo yo, que me regenero 💪🦎",
        "No tienes que hacerlo todo hoy. Un pasito pequeño también cuenta 🐾",
        "Lo estás haciendo mejor de lo que piensas 💖",
        "Tus días malos no te definen; tu forma de seguir adelante, sí 🌱",
        "Me alegra muchísimo que existas. En serio 🥹",
        "Respira. Ya has superado el 100 % de tus días difíciles hasta ahora 🌈",
        "Mereces descanso, cariño y cosas bonitas. Empieza por un vaso de agua 🥤",
        "Si hoy cuesta, mañana es otra oportunidad. Y yo estaré aquí ✨",
    )

    private val kindness = listOf(
        "Escribe a alguien a quien hace tiempo que no le dices nada 💌", "Da las gracias a alguien por algo pequeño 🙏",
        "Hazle un cumplido sincero a alguien hoy 🌟", "Deja una nota bonita a alguien de casa 📝",
        "Recoge algo que no sea tuyo y que esté fuera de su sitio 🧹", "Pregúntale a alguien cómo está… y escucha la respuesta 👂",
        "Sonríe a la primera persona que veas 😊", "Comparte una canción que te guste con un amigo 🎵",
        "Riega una planta (o cuídate a ti, que también cuentas) 🪴", "Llama a un familiar solo para saludar 📞",
        "Ayuda a alguien con algo sin que te lo pida 🤝", "Escribe tres cosas buenas de ti mismo ✍️",
    )

    /** Diccionario pequeño español -> inglés (sin conexión). */
    private val dict = mapOf(
        "hola" to "hello", "adios" to "goodbye", "gracias" to "thank you", "por favor" to "please", "si" to "yes", "no" to "no",
        "perro" to "dog", "gato" to "cat", "pez" to "fish", "pajaro" to "bird", "caballo" to "horse", "vaca" to "cow", "cerdo" to "pig",
        "raton" to "mouse", "conejo" to "rabbit", "tortuga" to "turtle", "ajolote" to "axolotl", "rana" to "frog", "mariposa" to "butterfly",
        "abeja" to "bee", "leon" to "lion", "tigre" to "tiger", "elefante" to "elephant", "mono" to "monkey", "oso" to "bear", "lobo" to "wolf",
        "casa" to "house", "coche" to "car", "bicicleta" to "bike", "libro" to "book", "mesa" to "table", "silla" to "chair", "cama" to "bed",
        "puerta" to "door", "ventana" to "window", "llave" to "key", "llaves" to "keys", "telefono" to "phone", "movil" to "mobile phone",
        "agua" to "water", "pan" to "bread", "leche" to "milk", "huevo" to "egg", "manzana" to "apple", "platano" to "banana", "naranja" to "orange",
        "fresa" to "strawberry", "queso" to "cheese", "pollo" to "chicken", "arroz" to "rice", "sopa" to "soup", "helado" to "ice cream",
        "rojo" to "red", "azul" to "blue", "verde" to "green", "amarillo" to "yellow", "negro" to "black", "blanco" to "white", "rosa" to "pink",
        "morado" to "purple", "gris" to "grey", "marron" to "brown", "uno" to "one", "dos" to "two", "tres" to "three", "cuatro" to "four",
        "cinco" to "five", "seis" to "six", "siete" to "seven", "ocho" to "eight", "nueve" to "nine", "diez" to "ten",
        "lunes" to "Monday", "martes" to "Tuesday", "miercoles" to "Wednesday", "jueves" to "Thursday", "viernes" to "Friday", "sabado" to "Saturday", "domingo" to "Sunday",
        "sol" to "sun", "luna" to "moon", "estrella" to "star", "cielo" to "sky", "lluvia" to "rain", "nieve" to "snow", "viento" to "wind", "nube" to "cloud",
        "mar" to "sea", "rio" to "river", "lago" to "lake", "montana" to "mountain", "arbol" to "tree", "flor" to "flower", "playa" to "beach",
        "madre" to "mother", "padre" to "father", "hermano" to "brother", "hermana" to "sister", "abuelo" to "grandfather", "abuela" to "grandmother",
        "amigo" to "friend", "amiga" to "friend", "nino" to "child", "familia" to "family", "profesor" to "teacher", "medico" to "doctor",
        "feliz" to "happy", "triste" to "sad", "cansado" to "tired", "hambre" to "hunger", "sed" to "thirst", "grande" to "big", "pequeno" to "small",
        "rapido" to "fast", "lento" to "slow", "bonito" to "pretty", "feo" to "ugly", "caliente" to "hot", "frio" to "cold", "nuevo" to "new", "viejo" to "old",
        "comer" to "to eat", "beber" to "to drink", "dormir" to "to sleep", "jugar" to "to play", "correr" to "to run", "nadar" to "to swim",
        "leer" to "to read", "escribir" to "to write", "cantar" to "to sing", "bailar" to "to dance", "hablar" to "to speak", "aprender" to "to learn",
        "colegio" to "school", "trabajo" to "work", "dinero" to "money", "tiempo" to "time", "hoy" to "today", "manana" to "tomorrow", "ayer" to "yesterday",
        "corazon" to "heart", "mano" to "hand", "cabeza" to "head", "ojo" to "eye", "boca" to "mouth", "pie" to "foot", "burbuja" to "bubble",
        "te quiero" to "I love you", "buenos dias" to "good morning", "buenas noches" to "good night", "cumpleanos" to "birthday",
    )
    private val wordOfDay = listOf("bubble" to "burbuja", "friendship" to "amistad", "sunshine" to "luz del sol", "brave" to "valiente",
        "curious" to "curioso", "rainbow" to "arcoíris", "whisper" to "susurro", "journey" to "viaje", "kind" to "amable", "dream" to "sueño",
        "giggle" to "risita", "cozy" to "acogedor", "wonder" to "maravilla", "breeze" to "brisa", "sparkle" to "destello", "puzzle" to "rompecabezas",
        "pond" to "estanque", "gills" to "branquias", "snack" to "tentempié", "nap" to "siesta", "hug" to "abrazo", "starfish" to "estrella de mar",
        "lighthouse" to "faro", "thunder" to "trueno", "pillow" to "almohada", "treasure" to "tesoro", "brainstorm" to "lluvia de ideas", "shell" to "concha")

    private fun withArticle(a: String) = (if (a in setOf("jirafa", "tortuga", "abeja")) "la " else "el ") + a
    private val animals = listOf(
        "elefante" to listOf("Soy muy grande y gris.", "Tengo orejas enormes.", "Tengo trompa."),
        "jirafa" to listOf("Vivo en la sabana africana.", "Tengo manchas.", "Mi cuello es larguísimo."),
        "pinguino" to listOf("Me encanta el frío.", "Soy un ave, pero no vuelo.", "Voy vestido de esmoquin."),
        "pulpo" to listOf("Vivo en el mar.", "Tengo tres corazones.", "Tengo ocho brazos."),
        "canguro" to listOf("Vivo en Australia.", "Me muevo dando saltos.", "Llevo a mi cría en una bolsa."),
        "murcielago" to listOf("Salgo de noche.", "Duermo boca abajo.", "Soy un mamífero que vuela."),
        "camaleon" to listOf("Soy un reptil.", "Mis ojos miran en direcciones distintas.", "Cambio de color."),
        "tortuga" to listOf("Soy muy lenta.", "Puedo vivir muchísimos años.", "Llevo mi casa a cuestas."),
        "abeja" to listOf("Soy pequeña y trabajadora.", "Vivo con miles de compañeras.", "Hago miel."),
        "delfin" to listOf("Soy muy listo y juguetón.", "Vivo en el mar pero respiro aire.", "Me comunico con chasquidos y silbidos."),
        "buho" to listOf("Soy un ave nocturna.", "Puedo girar mucho la cabeza.", "Digo «uh, uh»."),
        "ajolote" to listOf("Soy de México.", "Me regenero.", "Tengo branquias como plumitas y estás hablando con uno 😏"),
    )

    private val anagramWords = listOf("burbuja", "ajolote", "estrella", "planeta", "galleta", "tortuga", "mariposa", "chocolate", "ventana", "guitarra",
        "dinosaurio", "biblioteca", "elefante", "arcoiris", "pizarra", "naranja", "linterna", "sombrero", "pelota", "cohete")

    private val chainWords: List<String> by lazy {
        (dict.keys.filter { ' ' !in it } + anagramWords + animals.map { it.first } + listOf(
            "mesa", "sapo", "pozo", "zorro", "rosa", "sala", "lata", "taza", "zapato", "tomate", "techo", "chocolate", "teatro", "rojo", "joya",
            "yate", "tela", "lago", "gota", "tapa", "pato", "torre", "rema", "maleta", "tacon", "concha", "chaqueta", "tarta", "taco", "cometa",
            "tambor", "oreja", "jarra", "rana", "nata", "tabla", "lapiz", "piano", "nota", "taxi", "silla", "llama", "mapa", "papel", "elote",
            "teclado", "dorado", "dragon", "onda", "dama", "mano", "nopal", "almendra", "rayo", "yoyo", "yogur", "urna", "nave", "verano", "nombre",
            "brazo", "zumo", "momia", "iglu", "luna", "nariz", "isla", "lazo", "zona", "nadar", "arena", "naipe", "pera", "raton", "nido", "dedo",
        )).map { norm(it) }.distinct()
    }

    // ------------------------------------------------------------ utilidades
    private fun fmt(x: Double): String {
        val r = Math.round(x * 100) / 100.0
        return if (r == Math.floor(r)) r.toLong().toString() else String.format(Locale("es", "ES"), "%.2f", r).trimEnd('0').trimEnd(',')
    }
    private fun normNum(raw: String) = norm(raw.replace(Regex("(\\d)[.,](\\d)"), "$1p$2"))
    private fun num(s: String) = s.replace('p', '.').toDoubleOrNull()
    private val currencies = mapOf("euro" to "eur", "euros" to "eur", "dolar" to "usd", "dolares" to "usd", "peso" to "mxn", "pesos" to "mxn",
        "libra" to "gbp", "libras" to "gbp", "yen" to "jpy", "yenes" to "jpy", "franco" to "chf", "francos" to "chf")
    private val curName = mapOf("eur" to "euros", "usd" to "dólares", "mxn" to "pesos", "gbp" to "libras", "jpy" to "yenes", "chf" to "francos")
    private val curRe = currencies.keys.sortedByDescending { it.length }.joinToString("|")

    // ------------------------------------------------------------ entrada principal
    fun skills(t: String, raw: String, orig: (MatchResult, Int) -> String, today: LocalDate = LocalDate.now()): Reply? {
        val tt = normNum(raw)

        // ✏️ corregir y olvidar
        if (Regex("^(?:no )?(?:eso (?:esta mal|no es (?:verdad|asi|cierto))|te equivocas|eso es mentira|lo has entendido mal|no era eso)$").containsMatchIn(t)) {
            val k = lastLearned
            if (k != null && mem.facts.remove(k) != null) { lastLearned = null; return Reply("¡Uy! Lo he borrado de mi memoria 🧽 ¿Me lo explicas bien?", Mood.DIZZY, 1) }
            return Reply("¡Perdona! 🙈 ¿Qué es lo que he entendido mal? Dime «olvida que…» y lo borro.", Mood.DIZZY, 0)
        }
        Regex("^(?:olvida|olvidate de|borra de tu memoria|borra)(?: que| lo del| lo de la| lo de los| lo de las| lo de| lo que sabes de| lo que sabes del)? (.+)$").find(t)?.let { m ->
            val q = stripArt(m.groupValues[1]).removePrefix("mi ").removePrefix("tu ").trim()
            if (q.length < 3 || has(q, "nota", "lista", "tarea", "habito", "todo")) return@let
            val keys = mem.facts.keys.filter { it.contains(q) || q.contains(it) && it.length > 3 }
            val objs = mem.objects.keys.filter { norm(it).contains(q) }
            val ppl = mem.people.keys.filter { it.contains(q) }
            if (keys.isEmpty() && objs.isEmpty() && ppl.isEmpty()) return Reply("No tenía nada guardado sobre «${m.groupValues[1]}» 🤔", Mood.CURIOUS, 0)
            keys.forEach { mem.facts.remove(it) }; objs.forEach { mem.objects.remove(it) }; ppl.forEach { mem.people.remove(it) }
            return Reply("🧽 Olvidado: ${(keys + objs + ppl).joinToString(", ")}. Como si nunca lo hubiera sabido.", Mood.NEUTRAL, 1)
        }

        // 👥 gustos de otras personas
        Regex("^a (mi|mis|tu|el|la) ([a-z ]{2,25}?) le(?:s)? (?:gusta|gustan|encanta|encantan|chifla|chiflan) (.+)$").find(t)?.let { m ->
            val who = orig(m, 1) + " " + orig(m, 2); val what = orig(m, 3).take(80)
            mem.people.getOrPut(personKey(who)) { ArrayList() }.let { if (it.none { x -> norm(x) == norm(what) }) it += what }
            mem.inc("taught")
            return Reply("👥 ¡Apuntado! A ${who.lowercase()} le gusta $what. Ideal para regalos 🎁", Mood.HAPPY, 5)
        }
        Regex("^que (?:le gusta|le gustan|cosas le gustan) a (.+)$").find(t)?.let { m ->
            val k = personKey(m.groupValues[1]); val likes = mem.people[k]
            return if (likes.isNullOrEmpty()) Reply("Aún no sé qué le gusta a ${personLabel(orig(m, 1))} 🤔 Dime «a mi ${k} le gusta…».", Mood.CURIOUS, 0)
            else Reply("👥 A ${personLabel(orig(m, 1))} le gusta: ${likes.joinToString(", ")}", Mood.HAPPY, 1)
        }

        // 🎁 regalos
        Regex("^(?:apunta |anota )?(?:idea de )?regalo para (?:mi |el |la )?([a-z]+)(?: es)?:? (.+)$").find(t)?.let { m ->
            val k = personKey(m.groupValues[1]); val what = orig(m, 2).take(80)
            mem.list("regalos:$k") += what
            return Reply("🎁 Idea de regalo para ${orig(m, 1)}: «$what». ¡Guardado en secreto! 🤫", Mood.HAPPY, 2)
        }
        Regex("(?:ideas? de regalo|que le regalo|que regalarle|regalos?) (?:para|a) (?:mi |el |la )?([a-z]+)").find(t)?.let { m ->
            val k = personKey(m.groupValues[1])
            val ideas = mem.lists["regalos:$k"].orEmpty(); val likes = mem.people.entries.firstOrNull { it.key == k || it.key.endsWith(" $k") || it.key == "mi $k" }?.value.orEmpty()
            if (ideas.isEmpty() && likes.isEmpty()) return Reply("No tengo ideas aún para ${orig(m, 1)} 🎁 Dime «regalo para ${orig(m, 1)}: …» o «a mi ${orig(m, 1)} le gusta…».", Mood.CURIOUS, 0)
            return Reply("🎁 Para ${orig(m, 1)}:\n" + (if (ideas.isNotEmpty()) "• Ideas guardadas: ${ideas.joinToString(", ")}\n" else "") +
                (if (likes.isNotEmpty()) "• Le gusta: ${likes.joinToString(", ")} (¡pistas!)" else ""), Mood.HAPPY, 1)
        }

        // 🎂 fechas importantes de otras personas
        Regex("^el (?:cumple|cumpleanos|santo|aniversario) de (.+?) es (?:el )?(\\d{1,2}) de ($monthRe)").find(t)?.let { m ->
            val who = orig(m, 1).trim(); val d = m.groupValues[2].toInt(); val mo = monthOf(m.groupValues[3])
            if (runCatching { LocalDate.of(2024, mo, d) }.isFailure) return Reply("Esa fecha no existe ni en mi calendario de ajolote 🤨", Mood.DIZZY, 0)
            val kind = if (t.contains("aniversario")) "aniversario" else if (t.contains("santo")) "santo" else "cumple"
            mem.dates["$kind de $who"] = mo to d
            return Reply("🎂 ¡Apuntado! El $kind de $who es el $d de ${months[mo - 1]}. Te avisaré ese día 🔔", Mood.EXCITED, 5, fx = Fx.CONFETTI)
        }
        Regex("(?:cuando es|cuanto falta para|cuantos dias faltan para) el (cumple|cumpleanos|santo|aniversario) de (.+)$").find(t)?.let { m ->
            val kind = if (m.groupValues[1].startsWith("cumple")) "cumple" else m.groupValues[1]
            val q = norm(m.groupValues[2])
            val e = mem.dates.entries.firstOrNull { norm(it.key).startsWith("$kind de") && (norm(it.key).endsWith(q) || norm(it.key).contains(q)) }
                ?: return Reply("No sé cuándo es el $kind de ${orig(m, 2)} 🤔 Dime «el $kind de ${orig(m, 2)} es el 3 de mayo».", Mood.CURIOUS, 0)
            val d = nextOcc(e.value.first, e.value.second, today) ?: return null
            val n = ChronoUnit.DAYS.between(today, d)
            return Reply("📅 El ${e.key} es el ${e.value.second} de ${months[e.value.first - 1]}: " + when (n) { 0L -> "¡es HOY! 🎉"; 1L -> "¡mañana!"; else -> "faltan $n días." }, Mood.HAPPY, 1)
        }
        if (has(t, "fechas importantes", "cumples que sabes", "que cumples sabes", "cumpleanos que sabes")) {
            if (mem.dates.isEmpty()) return Reply("Aún no me has dicho fechas importantes 📅 Ejemplo: «el cumple de mamá es el 3 de mayo».", Mood.CURIOUS, 0)
            val list = mem.dates.entries.sortedBy { e -> nextOcc(e.value.first, e.value.second, today)?.toEpochDay() ?: Long.MAX_VALUE }
            return Reply("📅 Fechas importantes (las más cercanas primero):\n" + list.joinToString("\n") { "• ${it.key}: ${it.value.second} de ${months[it.value.first - 1]}" }, Mood.HAPPY, 1)
        }

        // 🎬 pelis y series pendientes
        Regex("^(?:quiero ver|tengo que ver|me apetece ver|apunta la peli|apunta la serie|pendiente de ver) (.+)$").find(t)?.let { m ->
            val what = orig(m, 1).trim().take(80)
            if (mem.list("pelis").none { norm(it) == norm(what) }) mem.list("pelis") += what
            return Reply("🎬 Apuntado en tus pendientes: «$what» (${mem.list("pelis").size}). ¡Palomitas preparadas! 🍿", Mood.HAPPY, 2)
        }
        Regex("^ya (?:he visto|vi) (.+)$").find(t)?.let { m ->
            val q = norm(m.groupValues[1]); val l = mem.list("pelis")
            val hit = l.firstOrNull { norm(it) == q || norm(it).contains(q) || q.contains(norm(it)) } ?: return@let
            l.remove(hit); mem.list("vistas") += hit
            return Reply("🎬 ¡Tachada «$hit»! ¿Qué tal estuvo? Dime «me ha gustado… porque…» y lo recuerdo.", Mood.EXCITED, 3)
        }
        if (has(t, "pelis pendientes", "peliculas pendientes", "series pendientes", "que tengo pendiente de ver", "que quiero ver", "lista de pelis")) {
            val l = mem.list("pelis")
            return if (l.isEmpty()) Reply("🎬 No tienes nada pendiente. Dime «quiero ver…».", Mood.CURIOUS, 0)
            else Reply("🎬 Pendientes de ver:\n" + l.joinToString("\n") { "• $it" } + "\n¿Esta noche toca «${l.random(rnd)}»? 🍿", Mood.HAPPY, 1)
        }

        // 📚 libros leídos
        Regex("^(?:he leido|acabo de leer|termine de leer|he terminado de leer) (.+?)(?: (?:y )?(?:le doy un|le pongo un|le doy|le pongo|un|una nota de|con un|de nota) (\\d{1,2})(?: de 10)?)?$").find(t)?.let { m ->
            val title = orig(m, 1).trim().take(80); val score = m.groupValues[2].toIntOrNull()?.coerceIn(0, 10)
            mem.list("libros") += if (score != null) "$title ($score/10)" else title
            return Reply("📚 ¡Apuntado «$title»" + (if (score != null) " con un $score" else "") + "! Ya llevas ${mem.list("libros").size} libros leídos. " +
                pick("¡Qué cerebro! 🧠", "¿Me lo cuentas? 👀", "¡Eres una biblioteca con patas! 📖"), Mood.EXCITED, 4, fx = Fx.STARS)
        }
        if (has(t, "que libros he leido", "mis libros", "libros leidos", "cuantos libros he leido")) {
            val l = mem.list("libros")
            return if (l.isEmpty()) Reply("📚 Aún no me has contado ningún libro. Dime «he leído… y le doy un 8».", Mood.CURIOUS, 0)
            else Reply("📚 Libros leídos (${l.size}):\n" + l.takeLast(15).joinToString("\n") { "• $it" }, Mood.HAPPY, 1)
        }

        // 😊 cosas que te hacen feliz
        Regex("^(?:me hace|me hacen|me pone|me ponen) (?:muy |super )?feliz (.+)$|^(.+?) me (?:hace|hacen) (?:muy |super )?feliz$").find(t)?.let { m ->
            val what = (if (m.groups[1] != null) orig(m, 1) else orig(m, 2)).trim().take(80)
            if (what.length < 2 || norm(what) in setOf("eso", "esto", "tu", "que", "eso si", "mucho", "esto si", "verte")) return@let
            mem.list("feliz") += what
            return Reply("😊 Guardado en tu cajita de felicidad: «$what». En los días grises te lo recordaré 💛", Mood.LOVE, 4, fx = Fx.HEARTS)
        }
        if (has(t, "que me hace feliz", "cosas que me hacen feliz", "mi cajita de felicidad", "cajita de la felicidad")) {
            val l = mem.list("feliz")
            return if (l.isEmpty()) Reply("Tu cajita de felicidad está vacía 💛 Dime «me hace feliz…».", Mood.CURIOUS, 0)
            else Reply("💛 Cosas que te hacen feliz:\n" + l.takeLast(12).joinToString("\n") { "• $it" }, Mood.LOVE, 1)
        }

        // 🌧️ días malos (modo serio) y ánimo
        if (has(t, "tengo un mal dia", "estoy teniendo un mal dia", "dia horrible", "dia de perros", "todo me sale mal", "vaya dia", "que dia mas malo", "un dia malo")) {
            val happy = mem.lists["feliz"].orEmpty()
            return Reply("Lo siento mucho 🫂 Hoy no voy a hacer chistes. Estoy aquí para escucharte, sin prisa.\n" +
                "Si te ayuda: respira despacio conmigo (di «ejercicio de respiración»), bebe un poco de agua o cuéntame qué ha pasado." +
                (if (happy.isNotEmpty()) "\nY recuerda que te hace feliz ${happy.random(rnd)} 💛" else ""), Mood.SAD, 2, fx = Fx.HEARTS)
        }
        if (has(t, "animame", "dime algo bonito", "necesito animos", "dame animos", "necesito un abrazo", "dame un abrazo")) {
            return Reply(affirmations.random(rnd), Mood.LOVE, 2, fx = Fx.HEARTS)
        }

        // 🏆 logros que le cuentas
        Regex("^(?:he aprobado|aprobe|me han cogido|me han elegido|me han seleccionado|he ganado|gane|he conseguido|consegui|lo he conseguido|me he sacado|he aprendido a|por fin he)\\b ?(.*)$").find(t)?.let { m ->
            if (has(t, "he terminado de leer")) return@let
            val what = orig(m, 0).take(100)
            mem.list("exitos") += what
            return Reply(pick("🎉 ¡¡ENHORABUENA!! ", "🏆 ¡¡Pero qué maravilla!! ", "🥳 ¡¡Toma ya!! ") + pick("Sabía que podías 💪", "Estoy orgullosísimo de ti 🥹", "Esto hay que celebrarlo con una voltereta 🤸") +
                "\n(Lo guardo en tus éxitos: «$what»)", Mood.EXCITED, 6, fx = Fx.CONFETTI)
        }
        if (has(t, "mis exitos", "que he conseguido", "mis logros personales")) {
            val l = mem.list("exitos")
            return if (l.isEmpty()) Reply("Aún no me has contado ningún éxito… ¡pero seguro que tienes muchos! Cuéntame uno 🏆", Mood.CURIOUS, 0)
            else Reply("🏆 Tus éxitos:\n" + l.takeLast(10).joinToString("\n") { "• $it" }, Mood.EXCITED, 1)
        }

        // 🙋 «¿qué preferirías?», poema, comida
        if (has(t, "que preferirias", "preguntame algo raro", "pregunta rara", "dilema")) return Reply("🤔 " + wouldYouRather.random(rnd), Mood.CURIOUS, 1, fx = Fx.QUESTION)
        if (has(t, "poema", "poesia", "versos")) {
            val name = mem.userName ?: "ti"
            val i = rnd.nextInt(poemLines1.size)
            return Reply("📜 Un poema para $name:\n${poemLines1[i]}\n${poemLines2.random(rnd).format(name)}\n${poemLines3.random(rnd)}\n${poemLines4.random(rnd)}", Mood.LOVE, 3, fx = Fx.HEARTS)
        }
        Regex("^(?:te gusta|te gustan|que opinas de|que piensas de) (?:el |la |los |las |un |una )?([a-z ]+)$").find(t)?.let { m ->
            val q = m.groupValues[1].trim()
            foodOpinions.entries.firstOrNull { q.startsWith(it.key) || q.contains(it.key) }?.let { return Reply(it.value, Mood.HAPPY, 1) }
        }

        // 🌍 inglés
        if (has(t, "palabra en ingles del dia", "palabra del dia", "ensename ingles", "una palabra en ingles")) {
            val w = wordOfDay[(today.dayOfYear + today.year) % wordOfDay.size]
            return Reply("🇬🇧 Palabra del día: «${w.first}» = ${w.second}. ¡Úsala hoy una vez y ya es tuya!", Mood.CURIOUS, 2)
        }
        Regex("^(?:como se dice|como se escribe|traduce|traduceme|que es) (.+?) en ingles$|^(?:traduce|traduceme) (.+)$").find(t)?.let { m ->
            val q = stripArt(m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
            dict[q]?.let { return Reply("🇬🇧 «${orig(m, if (m.groups[1] != null) 1 else 2).trim()}» en inglés es «$it».", Mood.HAPPY, 1) }
            if (m.groups[1] != null) return Reply("No tengo «$q» en mi diccionario de bolsillo 🤔 (sé unas 200 palabras básicas). ¡Con Claude o el cerebro grande lo sabría!", Mood.CURIOUS, 0)
        }
        Regex("^(?:que significa|que quiere decir|como se dice en espanol) ([a-z ]+?)(?: en espanol)?$").find(t)?.let { m ->
            val q = m.groupValues[1].trim()
            val hit = dict.entries.firstOrNull { norm(it.value).removePrefix("to ") == q || norm(it.value) == q }
                ?: wordOfDay.firstOrNull { it.first == q }?.let { java.util.AbstractMap.SimpleEntry(it.second, it.first) }
            hit?.let { return Reply("🇪🇸 «$q» significa «${it.key}».", Mood.HAPPY, 1) }
        }

        // ✖️ tablas de multiplicar
        Regex("(?:practicar|practica|examiname de|preguntame) (?:la )?tabla del (\\d{1,2})").find(t)?.let { m ->
            val n = m.groupValues[1].toInt().coerceIn(1, 12)
            val g = Times(n); game = g
            return Reply("✖️ ¡A practicar la tabla del $n! Son 5 preguntas.\n" + timesQ(g), Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        Regex("^(?:dime |ensename |cual es )?(?:la )?tabla del (\\d{1,2})$").find(t)?.let { m ->
            val n = m.groupValues[1].toInt().coerceIn(0, 20)
            return Reply("✖️ Tabla del $n:\n" + (1..10).joinToString("\n") { "$n × $it = ${n * it}" } + "\n¿Practicamos? Di «practicar la tabla del $n».", Mood.HAPPY, 1)
        }

        // 💱 divisas
        Regex("(?:^|\\b)(?:un|una|1) ($curRe) (?:son|es|vale|equivale a|esta a) (\\d+(?:p\\d+)?) ($curRe)\\b|el ($curRe) esta a (\\d+(?:p\\d+)?) ($curRe)\\b").find(tt)?.let { m ->
            val (a, v, b) = if (m.groups[1] != null) Triple(m.groupValues[1], m.groupValues[2], m.groupValues[3]) else Triple(m.groupValues[4], m.groupValues[5], m.groupValues[6])
            val ca = currencies[a] ?: return@let; val cb = currencies[b] ?: return@let; val r = num(v) ?: return@let
            if (ca == cb || r <= 0) return@let
            mem.rates["$ca>$cb"] = r; mem.rates.remove("$cb>$ca")
            val one = mapOf("eur" to "euro", "usd" to "dólar", "mxn" to "peso", "gbp" to "libra", "jpy" to "yen", "chf" to "franco")
            return Reply("💱 ¡Apuntado! 1 ${one[ca]} = ${fmt(r)} ${curName[cb]}. Ahora puedo convertir sin internet.", Mood.HAPPY, 3)
        }
        Regex("(\\d+(?:p\\d+)?) ($curRe) (?:a|en|son cuantos|son cuantas) ($curRe)\\b").find(tt)?.let { m ->
            val v = num(m.groupValues[1]) ?: return@let; val ca = currencies[m.groupValues[2]] ?: return@let; val cb = currencies[m.groupValues[3]] ?: return@let
            if (ca == cb) return Reply("¡${fmt(v)} ${curName[ca]} son ${fmt(v)} ${curName[cb]}! Truco de magia 🎩", Mood.HAPPY, 0)
            val r = mem.rates["$ca>$cb"] ?: mem.rates["$cb>$ca"]?.let { 1 / it }
                ?: return Reply("Sin internet no sé el cambio de ${curName[ca]} a ${curName[cb]} 📵 Dímelo así: «un ${m.groupValues[2].removeSuffix("s").removeSuffix("e")} son 1,08 ${m.groupValues[3]}» y lo recuerdo.", Mood.CURIOUS, 0)
            return Reply("💱 ${fmt(v)} ${curName[ca]} son unos ${fmt(v * r)} ${curName[cb]} (con el cambio que me enseñaste).", Mood.HAPPY, 1)
        }

        // 📆 días entre dos fechas
        Regex("cuantos dias (?:hay )?(?:entre|del|desde) (?:el )?(\\d{1,2}) de ($monthRe)(?: de (\\d{4}))? (?:y|al|hasta) (?:el )?(\\d{1,2}) de ($monthRe)(?: de (\\d{4}))?").find(t)?.let { m ->
            val y1 = m.groupValues[3].toIntOrNull() ?: today.year
            val d1 = runCatching { LocalDate.of(y1, monthOf(m.groupValues[2]), m.groupValues[1].toInt()) }.getOrNull() ?: return Reply("Alguna de esas fechas no existe 🤨", Mood.DIZZY, 0)
            var d2 = runCatching { LocalDate.of(m.groupValues[6].toIntOrNull() ?: y1, monthOf(m.groupValues[5]), m.groupValues[4].toInt()) }.getOrNull() ?: return Reply("Alguna de esas fechas no existe 🤨", Mood.DIZZY, 0)
            if (d2.isBefore(d1) && m.groupValues[6].isEmpty()) d2 = d2.plusYears(1)
            val n = ChronoUnit.DAYS.between(d1, d2)
            return Reply("📆 Entre el ${d1.dayOfMonth} de ${months[d1.monthValue - 1]} y el ${d2.dayOfMonth} de ${months[d2.monthValue - 1]}${if (d2.year != d1.year) " de ${d2.year}" else ""} hay $n días (unas ${n / 7} semanas).", Mood.HAPPY, 1)
        }

        // ⏱️ cronómetro
        if (Regex("^(?:empieza|inicia|arranca|activa|pon en marcha|pon|enciende) (?:el |un )?cronometro$").containsMatchIn(t)) {
            mem.stopwatch = System.currentTimeMillis()
            return Reply("⏱️ ¡Cronómetro en marcha! Dime «para el cronómetro» cuando acabes.", Mood.EXCITED, 1)
        }
        if (Regex("^(?:para|deten|detén|pausa|apaga|cuanto lleva|cuanto llevo|mira) (?:el )?cronometro$|^cuanto tiempo llevo$").containsMatchIn(t)) {
            if (mem.stopwatch == 0L) return Reply("⏱️ No hay ningún cronómetro en marcha. Di «empieza el cronómetro».", Mood.CURIOUS, 0)
            val ms = System.currentTimeMillis() - mem.stopwatch
            val stopIt = !has(t, "cuanto", "mira")
            if (stopIt) mem.stopwatch = 0L
            val h = ms / 3_600_000; val mi = ms / 60_000 % 60; val s = ms / 1000 % 60
            val txt = (if (h > 0) "$h h " else "") + (if (h > 0 || mi > 0) "$mi min " else "") + "$s s"
            return Reply("⏱️ ${if (stopIt) "¡Parado!" else "Llevas"} $txt.", Mood.HAPPY, 1)
        }

        // 🧘 meditación, 20-20-20, retos y hábitos
        Regex("^(?:quiero |vamos a |ayudame a |hagamos una |haz una |empieza una |pon una )?(?:meditar|meditacion|medita)(?: (?:de|durante))? ?(\\d{1,2})? ?(?:minutos?|min)?$").find(t)?.let { m ->
            val n = (m.groupValues[1].toIntOrNull() ?: 3).coerceIn(1, 30)
            mem.inc("meditations")
            return Reply("🧘 Meditación de $n minuto${if (n == 1) "" else "s"}:\n• Siéntate cómodo y cierra los ojos.\n• Fíjate en cómo entra y sale el aire.\n" +
                "• Si te viene un pensamiento, déjalo pasar como una burbuja 🫧 y vuelve a la respiración.\nTe aviso al terminar. Yo me quedo quietecito.", Mood.LOVE, 3,
                PetAction.Timer(n * 60, "🧘 Fin de la meditación. ¿Cómo te sientes?"))
        }
        if (has(t, "regla 20 20 20", "descanso para los ojos", "me duelen los ojos", "ojos cansados", "vista cansada")) {
            return Reply("👀 Regla 20-20-20: cada 20 minutos, mira algo a unos 6 metros durante 20 segundos. Te aviso dentro de 20 minutos.", Mood.HAPPY, 2,
                PetAction.Remind(20, "👀 Mira algo lejano durante 20 segundos (regla 20-20-20)"))
        }
        if (has(t, "reto del dia", "reto de amabilidad", "dame un reto", "reto de hoy")) {
            return Reply("💝 Reto de hoy: ${kindness[(today.dayOfYear * 7 + today.year) % kindness.size]}", Mood.HAPPY, 2)
        }
        Regex("^(?:nuevo habito|crea el habito|crear el habito|quiero crear el habito de|quiero empezar el habito de|habito nuevo):? (?:de )?(.+)$").find(t)?.let { m ->
            val h = orig(m, 1).trim().take(60)
            if (mem.habits.keys.any { norm(it) == norm(h) }) return Reply("¡Ese hábito ya lo tenemos! 💪", Mood.HAPPY, 0)
            mem.habits[h] = 0 to 0L
            return Reply("🌱 Nuevo hábito: «$h». Cada día que lo hagas dime «hábito hecho: $h» y sumamos racha 🔥", Mood.EXCITED, 3)
        }
        Regex("^(?:habito hecho|he cumplido(?: el habito)?|marca(?: el habito)?|hecho el habito|ya he hecho el habito)(?: de)?:? (.+)$").find(t)?.let { m ->
            val q = norm(m.groupValues[1])
            val k = mem.habits.keys.firstOrNull { norm(it) == q } ?: mem.habits.keys.firstOrNull { norm(it).contains(q) || q.contains(norm(it)) }
                ?: return Reply("No tengo ese hábito 🤔 Créalo con «nuevo hábito: …».", Mood.CURIOUS, 0)
            val (streak, last) = mem.habits.getValue(k); val day = today.toEpochDay()
            if (last == day) return Reply("¡Hoy ya lo habías marcado! Racha: $streak 🔥", Mood.HAPPY, 0)
            val ns = if (last == day - 1) streak + 1 else 1
            mem.habits[k] = ns to day
            return Reply("✅ «$k» hecho. Racha: $ns día${if (ns == 1) "" else "s"} 🔥" + if (ns > 0 && ns % 7 == 0) " ¡¡Una semana entera!! 🏆" else "", Mood.EXCITED, 4, fx = Fx.STARS)
        }
        Regex("^(?:borra|elimina|quita) el habito(?: de)? (.+)$").find(t)?.let { m ->
            val q = norm(m.groupValues[1]); val k = mem.habits.keys.firstOrNull { norm(it).contains(q) } ?: return Reply("No encuentro ese hábito 🤔", Mood.CURIOUS, 0)
            mem.habits.remove(k); return Reply("🗑️ Hábito «$k» borrado.", Mood.NEUTRAL, 1)
        }
        if (has(t, "mis habitos", "que habitos tengo", "como van mis habitos")) {
            if (mem.habits.isEmpty()) return Reply("🌱 No tienes hábitos aún. Di «nuevo hábito: beber agua».", Mood.CURIOUS, 0)
            val day = today.toEpochDay()
            return Reply("🌱 Tus hábitos:\n" + mem.habits.entries.joinToString("\n") { (k, v) ->
                val alive = v.second >= day - 1
                "${if (v.second == day) "✅" else "⬜"} $k · racha ${if (alive) v.first else 0} 🔥"
            }, Mood.HAPPY, 1)
        }

        // 📊 récords
        if (has(t, "mis records", "mis estadisticas", "mis puntuaciones", "cuantas partidas")) {
            return Reply("📊 Tus récords conmigo:\n• Partidas: ${mem.count("games")} · ganadas: ${mem.count("wins")}\n• Mejor cálculo mental: ${mem.count("bestMental")}/5\n" +
                "• Pomodoros: ${mem.count("pomodoros")} · meditaciones: ${mem.count("meditations")}\n• Tareas completadas: ${mem.count("todoDone")} · notas: ${mem.count("notesMade")}\n• Racha: ${mem.streak} días 🔥", Mood.HAPPY, 1)
        }

        // 🎮 juegos nuevos
        if (has(t, "adivina el animal", "juego del animal", "adivinar animal", "adivina que animal")) {
            val i = rnd.nextInt(animals.size); game = Animal(i)
            return Reply("🐾 Estoy pensando en un animal…\nPista 1: ${animals[i].second[0]}\n¿Cuál es?", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "calculo mental", "calculos rapidos", "mates rapidas")) {
            val g = Mental(); game = g
            return Reply("🧮 ¡Cálculo mental! 5 operaciones, lo más rápido que puedas.\n" + mentalQ(g), Mood.EXCITED, 1)
        }
        if (has(t, "anagrama", "ordena las letras", "letras desordenadas")) {
            val w = anagramWords.random(rnd); game = Anagram(w)
            return Reply("🔤 Ordena estas letras: ${scramble(w).uppercase().toList().joinToString(" ")}\n(Pista: tiene ${w.length} letras)", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "palabras encadenadas", "encadenar palabras", "encadenadas")) {
            val w = chainWords.random(rnd); game = Chain(w, mutableSetOf(w))
            return Reply("🔗 ¡Palabras encadenadas! Tu palabra debe empezar por las dos últimas letras de la mía.\nEmpiezo yo: «$w» → empieza por «${w.takeLast(2)}»", Mood.EXCITED, 1)
        }
        return null
    }

    // ------------------------------------------------------------ juegos
    private fun scramble(w: String): String {
        repeat(10) { val s = w.toList().shuffled(rnd).joinToString(""); if (s != w) return s }
        return w.reversed()
    }
    private fun mentalQ(g: Mental): String {
        val (txt, ans) = when (rnd.nextInt(3)) {
            0 -> { val a = rnd.nextInt(5, 60); val b = rnd.nextInt(5, 40); "$a + $b" to a + b }
            1 -> { val a = rnd.nextInt(20, 90); val b = rnd.nextInt(1, a); "$a − $b" to a - b }
            else -> { val a = rnd.nextInt(2, 12); val b = rnd.nextInt(2, 11); "$a × $b" to a * b }
        }
        g.a = ans
        return "${g.n + 1}/5: ¿$txt?"
    }
    private fun timesQ(g: Times): String { val b = rnd.nextInt(1, 11); g.a = g.table * b; return "${g.n + 1}/5: ¿${g.table} × $b?" }

    fun play(t: String): Reply? {
        val g = game ?: return null
        if (Regex("^(para|basta|ya no|no quiero jugar|salir|me rindo|dejalo|paso)\\b").containsMatchIn(t)) {
            game = null
            return when (g) {
                is Animal -> Reply("¡Era ${withArticle(animals[g.idx].first)}! 🐾", Mood.HAPPY, 0)
                is Anagram -> Reply("¡Era «${g.word}»! 🔤", Mood.HAPPY, 0)
                is Chain -> Reply("🔗 ¡Buena partida! Hemos encadenado ${g.turns} palabras.", Mood.HAPPY, 0)
                is Mental -> Reply("🧮 Vale. Llevabas ${g.ok} de ${g.n}.", Mood.HAPPY, 0)
                is Times -> Reply("✖️ Vale. Llevabas ${g.ok} de ${g.n}.", Mood.HAPPY, 0)
            }
        }
        if (t.split(' ').size > 5) return null   // una frase larga no es una jugada
        return when (g) {
            is Animal -> {
                val (name, clues) = animals[g.idx]
                if (t.contains(name) || (name == "pinguino" && t.contains("pingüino"))) {
                    game = null; mem.inc("games"); mem.inc("wins")
                    Reply("🎉 ¡Sí! Era ${withArticle(name)}. ¡Lo has sacado con ${g.clue + 1} pista${if (g.clue == 0) "" else "s"}!", Mood.EXCITED, 5, fx = Fx.CONFETTI)
                } else if (g.clue + 1 < clues.size) {
                    g.clue++; Reply("❌ ¡No! Pista ${g.clue + 1}: ${clues[g.clue]}", Mood.CURIOUS, 0)
                } else { game = null; mem.inc("games"); Reply("¡Era ${withArticle(name)}! 🐾 ¿Otra? Di «adivina el animal».", Mood.HAPPY, 1) }
            }
            is Anagram -> {
                val guess = t.replace(" ", "")
                if (guess == g.word) { game = null; mem.inc("games"); mem.inc("wins"); Reply("🎉 ¡Correcto! Era «${g.word}». ¡Qué vista!", Mood.EXCITED, 5, fx = Fx.CONFETTI) }
                else if (guess.length < 3 || guess.any { !it.isLetter() }) null
                else if (++g.tries >= 3) { game = null; mem.inc("games"); Reply("¡Era «${g.word}»! 🔤 ¿Otra? Di «anagrama».", Mood.HAPPY, 1) }
                else Reply("Nop 🙈 Empieza por «${g.word.take(g.tries).uppercase()}»…", Mood.CURIOUS, 0)
            }
            is Chain -> {
                val w = t.trim()
                if (' ' in w || w.length < 3 || w.any { !it.isLetter() }) return null
                val need = g.last.takeLast(2)
                if (!w.startsWith(need)) return Reply("¡Tiene que empezar por «$need»! 😜", Mood.CURIOUS, 0)
                if (w in g.used) return Reply("¡«$w» ya ha salido! Otra 🔁", Mood.CURIOUS, 0)
                g.used += w; g.turns++
                val mine = chainWords.filter { it.startsWith(w.takeLast(2)) && it !in g.used }.randomOrNull(rnd)
                if (mine == null) { game = null; mem.inc("games"); mem.inc("wins"); Reply("😵 No se me ocurre nada con «${w.takeLast(2)}»… ¡Has ganado! (${g.turns} palabras)", Mood.SAD, 5, fx = Fx.CONFETTI) }
                else { g.used += mine; g.last = mine; g.turns++; Reply("🔗 «$mine» → te toca con «${mine.takeLast(2)}»", Mood.EXCITED, 0) }
            }
            is Mental -> {
                val n = Regex("-?\\d+").find(t)?.value?.toIntOrNull() ?: return null
                val right = n == g.a; if (right) g.ok++; g.n++
                val prefix = if (right) "✅ " else "❌ Era ${g.a}. "
                if (g.n >= 5) {
                    game = null; mem.inc("games"); val secs = (System.currentTimeMillis() - g.start) / 1000
                    if (g.ok > mem.count("bestMental")) mem.counters["bestMental"] = g.ok
                    if (g.ok >= 4) mem.inc("wins")
                    Reply("$prefix\n🏁 ¡Fin! ${g.ok}/5 en $secs segundos. " + if (g.ok == 5) "¡Calculadora humana! 🤯" else "¡Bien jugado!", if (g.ok >= 4) Mood.EXCITED else Mood.HAPPY, 2 + g.ok, fx = if (g.ok == 5) Fx.CONFETTI else null)
                } else Reply(prefix + mentalQ(g), Mood.CURIOUS, 0)
            }
            is Times -> {
                val n = Regex("\\d+").find(t)?.value?.toIntOrNull() ?: return null
                val right = n == g.a; if (right) g.ok++; g.n++
                val prefix = if (right) "✅ " else "❌ Era ${g.a}. "
                if (g.n >= 5) { game = null; mem.inc("games"); if (g.ok == 5) mem.inc("wins"); Reply("$prefix\n🏁 ${g.ok}/5 en la tabla del ${g.table}. " + if (g.ok == 5) "¡Perfecto! 🌟" else "¡Sigue practicando!", if (g.ok >= 4) Mood.EXCITED else Mood.HAPPY, 2 + g.ok) }
                else Reply(prefix + timesQ(g), Mood.CURIOUS, 0)
            }
        }
    }

    // ------------------------------------------------------------ extras para el cerebro
    fun compliment(): String = listOf("Oye, que me gusta mucho pasar el rato contigo 💙", "¿Te he dicho hoy que eres genial? Pues eso ✨",
        "Tienes buen gusto: me elegiste a mí 😎", "Me alegra que estés por aquí 🫧").random(rnd)

    /** Una vez por noche, si escribes de madrugada, un recordatorio cariñoso. */
    fun lateNightNote(hour: Int, today: LocalDate): String? {
        if (hour !in 1..5) return null
        val d = today.toEpochDay().toInt()
        if (mem.count("lateNote") == d) return null
        mem.counters["lateNote"] = d
        return "\n(Psst… son más de la ${if (hour == 1) "una" else "$hour"} de la madrugada 🌙 No te olvides de descansar, ¿vale?)"
    }

    /** Recordatorios de fechas de otras personas para hoy (para las notificaciones). */
    fun todaysDates(today: LocalDate = LocalDate.now()) = mem.dates.filter { it.value.first == today.monthValue && it.value.second == today.dayOfMonth }.keys.toList()
}
