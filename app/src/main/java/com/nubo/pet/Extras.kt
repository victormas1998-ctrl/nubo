package com.nubo.pet

import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/**
 * Habilidades extra de Nubo (tanda 1 de mejoras), todas sin conexión:
 * fiestas, trabalenguas, refrán del día, datos de ajolotes, «elige por mí», conversor de unidades,
 * cuenta atrás, día de la semana, porcentajes, propinas, notas, lista de la compra, tareas,
 * ahorcado, tres en raya, piedra-papel-tijera-lagarto-Spock, verdad o mito, dados de N caras,
 * pomodoro, respiración 4-7-8, diario de gratitud y resumen de la semana.
 */
class Extras(private val mem: Memory, private val rnd: Random) {

    // ------------------------------------------------------------ juegos con estado
    sealed interface G
    class Hangman(val word: String, val guessed: MutableSet<Char> = mutableSetOf(), var fails: Int = 0) : G
    class Ttt(val b: CharArray = CharArray(9) { ' ' }) : G
    data object Rpsls : G
    class Myth(val idx: Int) : G

    var game: G? = null
        private set
    fun stop() { game = null }

    private fun pick(vararg o: String) = o[rnd.nextInt(o.size)]
    private fun has(t: String, vararg w: String) = w.any { t.contains(it) }

    // ------------------------------------------------------------ fechas
    private val months = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    private val es = Locale("es", "ES")

    /** Línea de felicitación si hoy es un día especial (o null). */
    fun holidayLine(d: LocalDate = LocalDate.now()): String? = when (d.monthValue to d.dayOfMonth) {
        12 to 24 -> "🎄 ¡Feliz Nochebuena! ¿Qué hay de cena? Yo he puesto un gorrito de Papá Noel en la pecera."
        12 to 25 -> "🎄 ¡¡Feliz Navidad!! 🎁 Mi regalo es… ¡yo! (bueno, y mis chistes)"
        12 to 31 -> "🥂 ¡Última noche del año! ¿Te comerás las doce uvas? Yo me comeré doce gusanitos 🍇"
        1 to 1 -> "🎆 ¡¡Feliz Año Nuevo!! ¿Cuál es tu propósito? El mío: aprender mil cosas contigo."
        1 to 6 -> "👑 ¡Feliz Día de Reyes! ¿Te han traído algo o solo carbón? 😜"
        2 to 1 -> "🦎 ¡Hoy es el Día del Ajolote! Es MI día. Exijo mimos extra 💖"
        2 to 14 -> "💘 ¡Feliz San Valentín! Te quiero más que a las burbujas (y eso es mucho)."
        10 to 31 -> "🎃 ¡Feliz Halloween! ¿Truco o trato? Yo me disfrazo de ajolote… ah, espera."
        else -> null
    }

    private val named = mapOf(
        "navidad" to (12 to 25), "nochebuena" to (12 to 24), "nochevieja" to (12 to 31), "fin de ano" to (12 to 31),
        "ano nuevo" to (1 to 1), "reyes" to (1 to 6), "san valentin" to (2 to 14), "halloween" to (10 to 31),
        "el dia del ajolote" to (2 to 1), "dia del ajolote" to (2 to 1),
    )

    /** Próxima vez que llega el día/mes dado (hoy incluido). */
    private fun nextOccurrence(month: Int, day: Int, today: LocalDate): LocalDate? {
        for (y in today.year..today.year + 8) {          // 8 años para encontrar un 29 de febrero
            val d = runCatching { LocalDate.of(y, month, day) }.getOrNull() ?: continue
            if (!d.isBefore(today)) return d
        }
        return null
    }

    private val reDate = Regex("(?:el )?(\\d{1,2}) de (${months.joinToString("|")}|setiembre)(?: de (\\d{4}))?")
    private fun parseDate(s: String, today: LocalDate): Pair<LocalDate, String>? {
        named.entries.sortedByDescending { it.key.length }.firstOrNull { s.contains(it.key) }?.let { (k, md) ->
            return nextOccurrence(md.first, md.second, today)?.let { it to k.replaceFirstChar { c -> c.uppercase() } }
        }
        if (has(s, "mi cumple")) {
            val m = mem.count("bdayMonth"); val d = mem.count("bdayDay")
            if (m == 0 || d == 0) return null
            return nextOccurrence(m, d, today)?.let { it to "tu cumpleaños" }
        }
        val m = reDate.find(s) ?: return null
        val month = months.indexOf(m.groupValues[2]).let { if (it < 0) 9 else it + 1 }
        val day = m.groupValues[1].toInt()
        val date = m.groupValues[3].toIntOrNull()?.let { y -> runCatching { LocalDate.of(y, month, day) }.getOrNull() }
            ?: nextOccurrence(month, day, today) ?: return null
        return date to "el $day de ${months[month - 1]}"
    }

    // ------------------------------------------------------------ contenidos
    private val tongueTwisters = listOf(
        "Tres tristes tigres tragaban trigo en un trigal 🐯",
        "Pablito clavó un clavito. ¿Qué clavito clavó Pablito? 🔨",
        "El perro de San Roque no tiene rabo porque Ramón Ramírez se lo ha cortado 🐕",
        "Erre con erre cigarro, erre con erre barril, rápido corren los carros cargados de azúcar del ferrocarril 🚂",
        "Como poco coco como, poco coco compro 🥥",
        "Pepe Pecas pica papas con un pico; con un pico pica papas Pepe Pecas 🥔",
        "Me han dicho que has dicho un dicho que han dicho que he dicho yo 🗣️",
        "Ajolote alocado, al lago has llegado; al lago has nadado y en el lodo te has quedado 🦎",
        "Burbuja burbujeante, burbujea el burbujeador, y el burbujeador que la burbujee buen burbujeador será 🫧",
        "Branquia blanca, branquia blanda: blanda la branquia, blanca se anda 🦎",
    )

    private val sayings = listOf(
        "Más vale tarde que nunca.", "No por mucho madrugar amanece más temprano.", "A quien madruga, Dios le ayuda.",
        "Camarón que se duerme se lo lleva la corriente. (¡Yo duermo con un ojo abierto!)", "Más vale pájaro en mano que ciento volando.",
        "En boca cerrada no entran moscas.", "Dime con quién andas y te diré quién eres.", "Al mal tiempo, buena cara.",
        "Poco a poco se va lejos.", "Quien tiene un amigo tiene un tesoro.", "No hay mal que por bien no venga.",
        "A falta de pan, buenas son tortas.", "Ojos que no ven, corazón que no siente.", "El que la sigue la consigue.",
        "Agua que no has de beber, déjala correr. (¡Pero a mí no me la quites!)", "Hablando se entiende la gente.",
        "Más vale prevenir que curar.", "Cada maestrillo tiene su librillo.", "A caballo regalado no le mires el diente.",
        "No dejes para mañana lo que puedas hacer hoy.", "Perro ladrador, poco mordedor.", "Querer es poder.",
        "Donde fueres, haz lo que vieres.", "Más sabe el diablo por viejo que por diablo.", "Del dicho al hecho hay mucho trecho.",
        "El saber no ocupa lugar.", "Cría fama y échate a dormir.", "En casa del herrero, cuchillo de palo.",
        "La práctica hace al maestro.", "Todo llega para quien sabe esperar.", "Zapatero, a tus zapatos.",
    )

    private val axolotlFacts = listOf(
        "Los ajolotes pueden regenerar patas, cola, branquias… ¡y hasta partes del corazón y del cerebro! 🦎",
        "Somos de México: vivimos de forma natural solo en los canales de Xochimilco, en Ciudad de México 🇲🇽",
        "En libertad estamos en peligro crítico de extinción, por la contaminación y la pérdida de nuestro hogar 😢",
        "Nos quedamos con aspecto de «bebé» toda la vida: se llama neotenia. ¡Eterna juventud! ✨",
        "Estas plumitas de la cabeza son branquias: tenemos tres pares y con ellas respiramos bajo el agua 🫧",
        "También respiramos por la piel y, a veces, subimos a tragar aire con nuestros pulmones 😮‍💨",
        "Nuestro nombre viene del náhuatl «axolotl», relacionado con el dios Xólotl 🌀",
        "Preferimos el agua fresquita, más o menos entre 14 y 18 grados. ¡El calor nos agobia! 🧊",
        "No masticamos: aspiramos la comida de golpe, como una aspiradora mini 🌪️",
        "En el billete mexicano de 50 pesos que salió en 2021 aparece un ajolote. ¡Somos famosos! 💵",
        "En acuario podemos vivir unos 10 o 15 años 🎂",
        "Hay ajolotes de muchos colores: oscuros (los salvajes), rosas leucísticos como yo, dorados… 🎨",
        "Los científicos nos estudian muchísimo para entender cómo se regeneran los tejidos 🔬",
        "Aunque parezcamos peces, somos anfibios, primos de las salamandras 🐸",
        "Tenemos una sonrisa permanente. No es pose: ¡es nuestra cara! 😊",
    )

    /** (afirmación, ¿es verdad?, explicación) — solo datos comprobados. */
    private val myths = listOf(
        Triple("Los pulpos tienen tres corazones.", true, "¡Verdad! Dos bombean sangre a las branquias y uno al resto del cuerpo 🐙"),
        Triple("Los avestruces esconden la cabeza en la tierra cuando tienen miedo.", false, "¡Mito! Bajan la cabeza para vigilar los huevos o pasar desapercibidos, pero no la entierran."),
        Triple("Los peces de colores solo tienen tres segundos de memoria.", false, "¡Mito! Pueden recordar cosas durante meses 🐠"),
        Triple("Los murciélagos son ciegos.", false, "¡Mito! Ven, y además usan la ecolocalización para orientarse 🦇"),
        Triple("Las vacas tienen mejores amigas.", true, "¡Verdad! Estudios muestran que se estresan menos junto a sus compañeras preferidas 🐄"),
        Triple("Los camellos guardan agua en la joroba.", false, "¡Mito! La joroba es grasa, que les sirve de reserva de energía 🐪"),
        Triple("Los flamencos nacen grises.", true, "¡Verdad! Se vuelven rosas por los pigmentos de lo que comen 🦩"),
        Triple("Los tiburones son mamíferos.", false, "¡Mito! Son peces; las ballenas y los delfines sí son mamíferos 🦈"),
        Triple("Las nutrias se dan la mano para dormir.", true, "¡Verdad! Las nutrias marinas lo hacen para no separarse con la corriente 🦦"),
        Triple("Un elefante no puede saltar.", true, "¡Verdad! Los elefantes adultos no despegan las cuatro patas del suelo a la vez 🐘"),
        Triple("Los toros se enfadan con el color rojo.", false, "¡Mito! No distinguen bien el rojo: reaccionan al movimiento de la tela 🐂"),
        Triple("Las jirafas tienen el mismo número de vértebras en el cuello que las personas.", true, "¡Verdad! Siete, solo que muchísimo más largas 🦒"),
        Triple("Los ajolotes pueden regenerar partes de su corazón.", true, "¡Verdad! Y patas, cola y partes del cerebro 🦎"),
        Triple("Los pingüinos viven en el Polo Norte.", false, "¡Mito! Casi todos viven en el hemisferio sur; en el Ártico no hay pingüinos 🐧"),
        Triple("Las abejas mueren tras picar siempre.", false, "¡Mito a medias! Las obreras de la abeja de la miel suelen morir al picar a mamíferos, pero otras abejas y las avispas no 🐝"),
        Triple("Los caballitos de mar macho son los que llevan las crías.", true, "¡Verdad! El macho las incuba en una bolsa 🐴🌊"),
        Triple("Los gatos siempre caen de pie.", false, "¡Mito! Suelen girarse en el aire, pero no siempre lo consiguen ni se libran de hacerse daño 🐱"),
        Triple("Los koalas duermen unas 18 horas al día o más.", true, "¡Verdad! Su dieta de eucalipto da muy poca energía 🐨"),
        Triple("Las arañas son insectos.", false, "¡Mito! Son arácnidos: tienen ocho patas, no seis 🕷️"),
        Triple("Las estrellas de mar no tienen cerebro.", true, "¡Verdad! Tienen una red de nervios repartida por el cuerpo ⭐"),
    )

    private val hangWords = listOf(
        "AJOLOTE", "BURBUJA", "ELEFANTE", "JIRAFA", "PINGUINO", "TORTUGA", "MARIPOSA", "DELFIN", "CANGURO", "ARDILLA",
        "MANZANA", "CHOCOLATE", "TORTILLA", "PALOMITAS", "SANDIA", "GALLETA", "ESPAGUETIS", "CROQUETA",
        "MEXICO", "ESPAÑA", "PORTUGAL", "JAPON", "ARGENTINA", "ITALIA", "NORUEGA", "EGIPTO",
        "PLANETA", "ESTRELLA", "VOLCAN", "ARCOIRIS", "TELESCOPIO", "BICICLETA", "GUITARRA", "LINTERNA",
    )

    // ------------------------------------------------------------ utilidades de texto
    private fun fmt(x: Double): String {
        val r = Math.round(x * 100) / 100.0
        return if (r == Math.floor(r) && abs(r) < 1e12) r.toLong().toString() else String.format(es, "%.2f", r).trimEnd('0').trimEnd(',')
    }
    private fun num(s: String) = s.replace('p', '.').toDoubleOrNull()

    /** Texto normalizado conservando los decimales: «2,5 km» -> «2p5 km». */
    private fun normNum(raw: String) = norm(raw.replace(Regex("(\\d)[.,](\\d)"), "$1p$2").replace("%", " por ciento "))

    /** Recupera del texto original el fragmento con sus comas («leche, huevos y pan»), que la normalización quita. */
    private fun withPunct(raw: String, s: String): String {
        val words = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return s
        val re = Regex(words.joinToString("[\\s,;.]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
        return re.find(raw)?.value ?: s
    }

    /** Separa «pan, leche y huevos» en elementos. */
    private fun splitList(s: String) = s.split(Regex(",| y | e |\\+")).map { it.trim().trim('.') }.filter { it.isNotBlank() }.map { it.take(60) }

    private val units = mapOf(
        "km" to "km", "kilometro" to "km", "kilometros" to "km", "milla" to "mi", "millas" to "mi",
        "kg" to "kg", "kilo" to "kg", "kilos" to "kg", "kilogramo" to "kg", "kilogramos" to "kg", "libra" to "lb", "libras" to "lb",
        "m" to "m", "metro" to "m", "metros" to "m", "pie" to "ft", "pies" to "ft",
        "cm" to "cm", "centimetro" to "cm", "centimetros" to "cm", "pulgada" to "in", "pulgadas" to "in",
        "litro" to "l", "litros" to "l", "l" to "l", "galon" to "gal", "galones" to "gal",
        "celsius" to "c", "centigrados" to "c", "grados" to "c", "c" to "c", "fahrenheit" to "f", "f" to "f",
        "gramo" to "g", "gramos" to "g", "g" to "g", "onza" to "oz", "onzas" to "oz",
    )
    private val unitName = mapOf("km" to "km", "mi" to "millas", "kg" to "kg", "lb" to "libras", "m" to "metros", "ft" to "pies",
        "cm" to "cm", "in" to "pulgadas", "l" to "litros", "gal" to "galones", "c" to "°C", "f" to "°F", "g" to "gramos", "oz" to "onzas")
    private val factors = mapOf(
        ("km" to "mi") to 0.621371, ("kg" to "lb") to 2.20462, ("m" to "ft") to 3.28084, ("cm" to "in") to 0.393701,
        ("l" to "gal") to 0.264172, ("g" to "oz") to 0.035274,
    )
    private val unitRe = units.keys.sortedByDescending { it.length }.joinToString("|")
    private val reConvert = Regex("(?:^|\\b)(-?\\d+(?:p\\d+)?) ?(?:grados )?($unitRe)\\b (?:a|en|son cuantos|son cuantas|cuantos|cuantas)(?: grados)? ($unitRe)\\b")

    private fun convert(v: Double, from: String, to: String): Double? {
        if (from == to) return v
        if (from == "c" && to == "f") return v * 9 / 5 + 32
        if (from == "f" && to == "c") return (v - 32) * 5 / 9
        factors[from to to]?.let { return v * it }
        factors[to to from]?.let { return v / it }
        return null
    }

    // ------------------------------------------------------------ entrada principal
    /**
     * @param t texto normalizado; @param raw texto original; @param orig devuelve el texto original de un grupo
     * de una coincidencia sobre [t]; @param isObject si la frase es de «dónde dejé un objeto» (no es una nota).
     */
    fun skills(t: String, raw: String, orig: (MatchResult, Int) -> String, isObject: (String) -> Boolean, today: LocalDate = LocalDate.now()): Reply? {
        val tt = normNum(raw)

        // 🎉 fiestas
        if (Regex("^feliz (navidad|nochebuena|ano nuevo|ano|halloween|san valentin|dia de reyes|reyes)").containsMatchIn(t))
            return Reply((holidayLine(today) ?: "¡Igualmente! 🥳") + " ¡Gracias por acordarte de mí!", Mood.LOVE, 3, fx = Fx.CONFETTI)

        // 👅 trabalenguas
        if (has(t, "trabalenguas")) return Reply("¡A ver si puedes decirlo rápido 3 veces! 😝\n«${tongueTwisters.random(rnd)}»", Mood.EXCITED, 2)

        // 📜 refrán del día
        if (has(t, "refran", "frase del dia", "dicho del dia", "frase de hoy")) {
            val s = sayings[(today.dayOfYear + today.year) % sayings.size]
            return Reply("📜 El refrán de hoy: «$s»", Mood.HAPPY, 1)
        }

        // 🦎 datos de ajolotes
        if (has(t, "ajolote") && has(t, "dato", "cuentame", "sabes", "curiosidad", "como sois", "como son", "hablame")) {
            mem.inc("axoFacts")
            return Reply(axolotlFacts[(mem.count("axoFacts") - 1) % axolotlFacts.size], Mood.LOVE, 2, fx = Fx.BUBBLES)
        }

        // 🤔 elige por mí
        Regex("^(?:elige|escoge|decide)(?: tu)?(?: por mi)?(?: entre| una de estas| uno de estos)?:? (.+)$").find(t)?.let { m ->
            val opts = withPunct(raw, orig(m, 1)).split(Regex(",| o | u ")).map { it.trim().trim('.', '?') }.filter { it.isNotBlank() }.distinct()
            if (opts.size >= 2) {
                val c = opts.random(rnd)
                return Reply(pick("🎯 ¡$c! Mis branquias nunca fallan.", "🤔 Mmm… mmm… ¡$c! Y no hay más que hablar.", "🎲 He echado cuentas de ajolote: gana «$c»."), Mood.EXCITED, 1)
            }
        }

        // 📏 conversor de unidades
        reConvert.find(tt)?.let { m ->
            val v = num(m.groupValues[1]) ?: return@let
            val from = units[m.groupValues[2]] ?: return@let; val to = units[m.groupValues[3]] ?: return@let
            val r = convert(v, from, to) ?: return Reply("No sé pasar de ${unitName[from]} a ${unitName[to]} 🤔 ¡No son de la misma familia!", Mood.DIZZY, 0)
            return Reply("📏 ${fmt(v)} ${unitName[from]} son ${fmt(r)} ${unitName[to]}", Mood.HAPPY, 1)
        }

        // 📅 cuánto falta / qué día cae
        Regex("(?:cuanto falta|cuantos dias (?:faltan|quedan)|cuanto queda) (?:para|hasta) (.+)$").find(t)?.let { m ->
            val (d, label) = parseDate(m.groupValues[1], today)
                ?: return if (has(m.groupValues[1], "mi cumple")) Reply("¡Aún no sé cuándo es tu cumpleaños! Dime «mi cumpleaños es el 3 de mayo» 🎂", Mood.CURIOUS, 0) else null
            val n = ChronoUnit.DAYS.between(today, d)
            return Reply(when (n) {
                0L -> "🎉 ¡Es HOY! ¡${label.replaceFirstChar { it.uppercase() }}!"
                1L -> "⏳ ¡Mañana mismo! Solo falta 1 día para $label."
                else -> "⏳ Faltan $n días para $label (${d.dayOfWeek.getDisplayName(TextStyle.FULL, es)} ${d.dayOfMonth} de ${months[d.monthValue - 1]}${if (d.year != today.year) " de ${d.year}" else ""})."
            }, Mood.EXCITED, 1)
        }
        Regex("que dia (?:de la semana )?(?:cae|es|sera|fue) (?:el )?(\\d{1,2} de [a-z]+(?: de \\d{4})?)").find(t)?.let { m ->
            val (d, _) = parseDate(m.groupValues[1], today) ?: return@let
            val wd = d.dayOfWeek.getDisplayName(TextStyle.FULL, es)
            return Reply("📅 El ${d.dayOfMonth} de ${months[d.monthValue - 1]} de ${d.year} es $wd.", Mood.HAPPY, 1)
        }

        // 💸 propina y dividir la cuenta (antes que los porcentajes)
        Regex("(?:divide|dividir|reparte|repartir)(?: la cuenta)?(?: de)? (\\d+(?:p\\d+)?)(?: euros| dolares| pesos)? entre (\\d+)(?: personas| amigos)?(?: con (?:una )?propina del? (\\d+(?:p\\d+)?) por ciento)?").find(tt)?.let { m ->
            val total = num(m.groupValues[1]) ?: return@let; val n = m.groupValues[2].toInt()
            if (n <= 0) return Reply("¿Entre cero personas? Entonces me lo quedo yo todo 😏", Mood.DIZZY, 0)
            val tip = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { num(it) } ?: 0.0
            val all = total * (1 + tip / 100)
            return Reply("🧾 " + (if (tip > 0) "Con propina del ${fmt(tip)} %, el total es ${fmt(all)}. " else "") + "Tocáis a ${fmt(all / n)} cada uno (${n} personas).", Mood.HAPPY, 1)
        }
        Regex("propina(?: del? (\\d+(?:p\\d+)?) por ciento)?(?: (?:de|para|sobre))? (?:una cuenta de )?(\\d+(?:p\\d+)?)").find(tt)?.let { m ->
            val pct = m.groupValues[1].takeIf { it.isNotEmpty() }?.let { num(it) } ?: 10.0
            val total = num(m.groupValues[2]) ?: return@let
            val tip = total * pct / 100
            return Reply("💶 Propina del ${fmt(pct)} %: ${fmt(tip)}. Total con propina: ${fmt(total + tip)}.", Mood.HAPPY, 1)
        }
        // ％ porcentajes
        Regex("(?:el )?(\\d+(?:p\\d+)?) por ciento de (\\d+(?:p\\d+)?)").find(tt)?.let { m ->
            val p = num(m.groupValues[1]) ?: return@let; val v = num(m.groupValues[2]) ?: return@let
            return Reply("🧮 El ${fmt(p)} % de ${fmt(v)} es ${fmt(v * p / 100)}", Mood.HAPPY, 1)
        }

        // 🎲 dados de N caras
        Regex("(?:tira|lanza|tirame)(?: (\\d+|un|dos|tres|cuatro|cinco))? dados?(?: de (\\d+)(?: caras)?)?").find(tt)?.let { m ->
            val words = mapOf("un" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5)
            val count = (m.groupValues[1].toIntOrNull() ?: words[m.groupValues[1]] ?: 1).coerceIn(1, 10)
            val faces = (m.groupValues[2].toIntOrNull() ?: 6)
            if (faces < 2) return Reply("Un dado de $faces caras… eso es una canica 🤨", Mood.DIZZY, 0)
            val f = faces.coerceAtMost(1000)
            val rolls = List(count) { rnd.nextInt(1, f + 1) }
            mem.inc("games")
            return Reply(if (count == 1) "🎲 (d$f) …¡Ha salido un ${rolls[0]}!" else "🎲 ${count}d$f: ${rolls.joinToString(" + ")} = ${rolls.sum()}", Mood.EXCITED, 1)
        }

        // 🍅 pomodoro
        if (has(t, "pomodoro")) {
            if (has(t, "descanso")) return Reply("☕ ¡Descanso de 5 minutos! Estira, bebe agua y mira lejos. Te aviso.", Mood.HAPPY, 1, PetAction.Timer(5 * 60, "🍅 ¡Fin del descanso! A por otro pomodoro"))
            mem.inc("pomodoros")
            return Reply("🍅 ¡Pomodoro en marcha! 25 minutos concentrado; yo vigilo en silencio 🤫 Cuando suene, dime «descanso pomodoro».", Mood.HAPPY, 2, PetAction.Timer(25 * 60, "🍅 ¡Pomodoro terminado! Toca descanso"))
        }

        // 😮‍💨 respiración 4-7-8
        if (has(t, "respiracion", "ayudame a respirar", "vamos a respirar", "ayudame a relajarme", "quiero relajarme", "ejercicio para relajarme")) {
            mem.inc("breaths")
            return Reply("😮‍💨 Respiración 4-7-8, conmigo:\n1️⃣ Suelta todo el aire por la boca.\n2️⃣ Inspira por la nariz contando 4.\n" +
                "3️⃣ Aguanta el aire contando 7.\n4️⃣ Suéltalo despacio por la boca contando 8.\n🔁 Repite 4 veces. Si te mareas, para y respira normal.\n" +
                "Yo muevo las branquias a tu ritmo 🫧", Mood.LOVE, 3, fx = Fx.BUBBLES)
        }

        // 🙏 diario de gratitud
        Regex("^(?:hoy )?(?:agradezco|doy gracias por|estoy agradecid[oa] (?:por|de)|me siento agradecid[oa] (?:por|de)) (.+)$").find(t)?.let { m ->
            val what = orig(m, 1).take(140)
            mem.gratitude += today.toEpochDay() to what
            val n = mem.gratitude.size
            return Reply("🙏 Apuntado en tu diario de gratitud: «$what». " + pick("¡Qué bonito! 💖", "Eso alegra el día 🌞", "Me lo guardo en el corazón 🫶") +
                if (n % 7 == 0) "\n(¡Ya llevas $n cosas por las que estar agradecido!)" else "", Mood.LOVE, 4, fx = Fx.HEARTS)
        }
        if (has(t, "diario de gratitud", "mis agradecimientos", "por que estoy agradecid", "cosas que agradezco")) {
            if (mem.gratitude.isEmpty()) return Reply("Tu diario de gratitud está vacío 📔 Dime «hoy agradezco…» y empezamos.", Mood.CURIOUS, 0)
            return Reply("🙏 Lo último que agradeciste:\n" + mem.gratitude.takeLast(7).reversed().joinToString("\n") { "• ${it.second}" }, Mood.LOVE, 1)
        }
        if (has(t, "resumen de mi semana", "resumen de la semana", "como ha ido mi semana", "como ha ido la semana")) {
            val from = today.toEpochDay() - 6
            val moods = mem.moodLog.filter { it.first >= from }.groupingBy { it.second }.eachCount().entries.sortedByDescending { it.value }
            val grat = mem.gratitude.count { it.first >= from }
            val sb = StringBuilder("📊 Tu semana conmigo:\n")
            sb.append(if (moods.isEmpty()) "• Ánimo: no me has contado cómo te sentías\n" else "• Ánimo: " + moods.take(3).joinToString(", ") { "${it.key} (${it.value})" } + "\n")
            sb.append("• Cosas agradecidas: $grat\n• Tareas pendientes: ${mem.todos.size} · completadas en total: ${mem.count("todoDone")}\n")
            sb.append("• Racha: ${mem.streak} días 🔥")
            return Reply(sb.toString(), Mood.HAPPY, 1)
        }

        // 🛒 lista de la compra
        Regex("^(?:anade|añade|apunta|mete|pon|agrega)(?: tambien)? (.+?) (?:a|en) la lista(?: de la compra)?$").find(t)?.let { m ->
            return addShopping(withPunct(raw, orig(m, 1)))
        }
        Regex("^(?:hay que comprar|necesito comprar|tengo que comprar|tenemos que comprar|compra) (.+)$").find(t)?.let { m ->
            if (!isObject(t)) return addShopping(withPunct(raw, orig(m, 1)))
        }
        Regex("^(?:quita|borra|elimina|tacha) (.+?) de la lista(?: de la compra)?$").find(t)?.let { m -> return removeShopping(withPunct(raw, orig(m, 1))) }
        Regex("^ya (?:he comprado|compre|tengo) (.+)$").find(t)?.let { m ->
            if (mem.shopping.isNotEmpty()) removeShopping(withPunct(raw, orig(m, 1))).let { if (it.mood != Mood.CURIOUS) return it }
        }
        if (has(t, "vacia la lista", "borra la lista de la compra", "limpia la lista", "ya lo he comprado todo", "vaciar la lista")) {
            mem.shopping.clear(); return Reply("🛒 ¡Lista de la compra vacía! Buen trabajo 💪", Mood.HAPPY, 1)
        }
        if (has(t, "lista de la compra", "que tengo que comprar", "que hay que comprar", "que falta por comprar", "lista de compras")) {
            return if (mem.shopping.isEmpty()) Reply("🛒 Tu lista de la compra está vacía. Dime «añade leche a la lista».", Mood.CURIOUS, 0)
            else Reply("🛒 Lista de la compra (${mem.shopping.size}):\n" + mem.shopping.joinToString("\n") { "▫️ $it" }, Mood.HAPPY, 1)
        }

        // ✅ tareas
        Regex("^(?:anade|añade|apunta|pon|agrega)(?: una)? tarea:? (.+)$|^(?:anade|añade|apunta|pon|agrega) (.+?) (?:a|en) (?:mis|las) tareas$|^(?:nueva tarea|tarea):? (.+)$").find(t)?.let { m ->
            val i = (1..3).first { m.groups[it] != null }
            return addTodo(orig(m, i))
        }
        Regex("^(?:tengo que|recuerda que tengo que) (.+)$").find(t)?.let { m ->
            val what = orig(m, 1)
            if (!raw.trim().endsWith("?") && what.split(' ').size <= 7 && !has(t, "triste", "agobiad", "cansad", "estresad", "dormir ya")) return addTodo(what)
        }
        Regex("^(?:ya he hecho|ya hice|he terminado|termine|ya he terminado|tarea hecha|completada|hecho):? (.+)$").find(t)?.let { m ->
            doneTodo(m.groupValues[1])?.let { return it }
        }
        // «ya he llamado al banco» → tacha «llamar al banco» si se parece a una tarea
        Regex("^ya (?:he|hemos) (.+)$").find(t)?.let { m -> doneTodo(m.groupValues[1])?.let { return it } }
        if (has(t, "borra las tareas", "borra todas las tareas", "vacia las tareas")) { mem.todos.clear(); return Reply("✅ Tareas borradas. ¡A empezar de cero! 🧹", Mood.HAPPY, 1) }
        if (has(t, "mis tareas", "que tareas tengo", "que me queda por hacer", "lista de tareas", "tareas pendientes", "que tengo que hacer")) {
            return if (mem.todos.isEmpty()) Reply("✅ ¡No tienes tareas pendientes! " + pick("Libre como un ajolote 🦎", "Hora de jugar 🎮"), Mood.EXCITED, 0)
            else Reply("📋 Te queda por hacer:\n" + mem.todos.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n") + "\n(Dime «ya he hecho …» cuando acabes)", Mood.HAPPY, 1)
        }

        // 📝 notas rápidas
        Regex("^(?:apunta|anota|toma nota|guarda una nota|nota)(?: que| de que)?:? (.+)$").find(t)?.let { m ->
            if (isObject(t)) return@let
            val what = orig(m, 1).take(200)
            mem.notes += what to System.currentTimeMillis()
            mem.inc("notesMade")
            return Reply("📝 Nota guardada: «$what» (tienes ${mem.notes.size}). Pregúntame «¿qué apunté?» cuando quieras.", Mood.HAPPY, 2)
        }
        if (has(t, "que apunte", "mis notas", "lee mis notas", "que has apuntado", "que notas tengo", "ver notas")) {
            return if (mem.notes.isEmpty()) Reply("📝 No tienes notas. Dime «apunta que…».", Mood.CURIOUS, 0)
            else Reply("📝 Tus notas:\n" + mem.notes.takeLast(10).mapIndexed { i, n -> "${mem.notes.size - minOf(10, mem.notes.size) + i + 1}. ${n.first}" }.joinToString("\n"), Mood.HAPPY, 1)
        }
        if (has(t, "borra la ultima nota", "elimina la ultima nota")) {
            if (mem.notes.isEmpty()) return Reply("No hay notas que borrar 🤷", Mood.CURIOUS, 0)
            val n = mem.notes.removeAt(mem.notes.lastIndex)
            return Reply("🗑️ Borrada: «${n.first}»", Mood.HAPPY, 1)
        }
        Regex("^(?:borra|elimina) la nota (\\d+)$").find(allDigitsLite(t))?.let { m ->
            val i = m.groupValues[1].toInt() - 1
            if (i !in mem.notes.indices) return Reply("No tengo la nota ${i + 1} 🤔 Tienes ${mem.notes.size}.", Mood.CURIOUS, 0)
            val n = mem.notes.removeAt(i); return Reply("🗑️ Borrada: «${n.first}»", Mood.HAPPY, 1)
        }
        if (has(t, "borra todas las notas", "borra mis notas")) { mem.notes.clear(); return Reply("🗑️ Todas las notas borradas.", Mood.HAPPY, 1) }

        // 🎮 juegos nuevos
        if (has(t, "lagarto spock", "lagarto y spock", "lagarto o spock")) {
            game = Rpsls
            return Reply("🖖 ¡Piedra, papel, tijera, lagarto o Spock! ¿Qué sacas?\n(Tijera corta papel, papel tapa piedra, piedra aplasta lagarto, lagarto envenena a Spock, Spock rompe tijera, tijera decapita lagarto, lagarto devora papel, papel desautoriza a Spock, Spock vaporiza piedra y piedra aplasta tijera)", Mood.EXCITED, 1)
        }
        if (has(t, "ahorcado")) {
            val g = Hangman(hangWords.random(rnd)); game = g
            return Reply("🪢 ¡Ahorcado! Tiene ${g.word.length} letras:\n${board(g)}\nDime una letra (o la palabra entera).", Mood.CURIOUS, 1, fx = Fx.QUESTION)
        }
        if (has(t, "tres en raya", "tres en linea", "tic tac toe", "3 en raya") && !has(t, " a dos", "para dos", "con un amigo", "entre dos")) {
            val g = Ttt(); game = g
            return Reply("❌⭕ ¡Tres en raya! Tú eres ❌. Dime un número del 1 al 9:\n${board(g)}", Mood.EXCITED, 1)
        }
        if (has(t, "verdad o mito", "mito o verdad", "verdad o mentira")) return newMyth()
        return null
    }

    private fun allDigitsLite(t: String): String {
        val w = mapOf("uno" to "1", "una" to "1", "dos" to "2", "tres" to "3", "cuatro" to "4", "cinco" to "5", "seis" to "6", "siete" to "7", "ocho" to "8", "nueve" to "9", "diez" to "10")
        return t.split(' ').joinToString(" ") { w[it] ?: it }
    }

    // ------------------------------------------------------------ compra y tareas
    private fun addShopping(s: String): Reply {
        val items = splitList(s).filter { n -> mem.shopping.none { norm(it) == norm(n) } }
        if (items.isEmpty()) return Reply("¡Eso ya estaba en la lista! 🛒", Mood.HAPPY, 0)
        mem.shopping += items
        return Reply("🛒 Añadido: ${items.joinToString(", ")}. Ya hay ${mem.shopping.size} cosas en la lista.", Mood.HAPPY, 1)
    }

    private fun removeShopping(sNorm: String): Reply {
        val parts = splitList(sNorm).map { stripArt(norm(it)) }
        val gone = mem.shopping.filter { item -> parts.any { p -> p.isNotEmpty() && (stripArt(norm(item)) == p || stripArt(norm(item)).contains(p)) } }
        if (gone.isEmpty()) return Reply("No encuentro eso en la lista 🤔", Mood.CURIOUS, 0)
        mem.shopping.removeAll(gone.toSet())
        return Reply("✔️ Tachado: ${gone.joinToString(", ")}." + if (mem.shopping.isEmpty()) " ¡Lista completa! 🎉" else " Quedan ${mem.shopping.size}.", Mood.HAPPY, 1)
    }

    private fun addTodo(s: String): Reply {
        val what = s.trim().trim('.').take(120)
        if (mem.todos.any { norm(it) == norm(what) }) return Reply("¡Eso ya lo tenías apuntado! 📋", Mood.HAPPY, 0)
        mem.todos += what
        return Reply("📋 Tarea apuntada: «$what». Tienes ${mem.todos.size} pendiente${if (mem.todos.size == 1) "" else "s"}. ¡Tú puedes! 💪", Mood.HAPPY, 2)
    }

    private fun doneTodo(sNorm: String): Reply? {
        val stop = setOf("los", "las", "del", "que", "con", "por", "para", "una", "uno", "unos", "unas", "hecho", "esto", "eso", "todo", "mis", "tus")
        fun key(w: String) = if (w.length >= 5) w.take(4) else w      // «llamado» y «llamar» → «llam»
        val words = norm(sNorm).split(' ').filter { it.length > 2 && it !in stop }.map(::key).toSet()
        if (words.isEmpty() || mem.todos.isEmpty()) return null
        fun score(todo: String) = norm(todo).split(' ').filter { it.length > 2 && it !in stop }.count { key(it) in words }
        val best = mem.todos.maxByOrNull(::score) ?: return null
        if (score(best) == 0) return null
        mem.todos.remove(best); mem.inc("todoDone")
        return Reply("✅ ¡Tachada «$best»! " + pick("¡Eres una máquina! 🏆", "¡Toma ya! 🎉", "Una menos 💪") +
            if (mem.todos.isEmpty()) " ¡Y no te queda nada!" else " Te quedan ${mem.todos.size}.", Mood.EXCITED, 4, fx = Fx.CONFETTI)
    }

    // ------------------------------------------------------------ juegos
    private fun board(g: Hangman): String {
        val shown = g.word.map { if (it in g.guessed) "$it" else "_" }.joinToString(" ")
        return "$shown\nVidas: " + "❤️".repeat(6 - g.fails) + "🖤".repeat(g.fails) +
            (if (g.guessed.any { it !in g.word }) "\nFallos: " + g.guessed.filter { it !in g.word }.joinToString(" ") else "")
    }

    private val keycaps = listOf("1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣", "8️⃣", "9️⃣")
    private fun board(g: Ttt) = (0..2).joinToString("\n") { r -> (0..2).joinToString("") { c ->
        val i = r * 3 + c; when (g.b[i]) { 'X' -> "❌"; 'O' -> "⭕"; else -> keycaps[i] }
    } }
    private val lines = listOf(intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6), intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6))
    private fun winner(b: CharArray): Char? = lines.firstOrNull { l -> b[l[0]] != ' ' && b[l[0]] == b[l[1]] && b[l[1]] == b[l[2]] }?.let { b[it[0]] }
    private fun bestMove(b: CharArray): Int {
        fun finishing(p: Char) = lines.firstNotNullOfOrNull { l -> val cells = l.map { b[it] }; if (cells.count { it == p } == 2 && cells.count { it == ' ' } == 1) l[cells.indexOf(' ')] else null }
        finishing('O')?.let { return it }
        finishing('X')?.let { return it }
        // de vez en cuando se despista, para que se le pueda ganar
        val free = b.indices.filter { b[it] == ' ' }
        if (rnd.nextFloat() < 0.2f) return free.random(rnd)
        if (b[4] == ' ') return 4
        listOf(0, 2, 6, 8).filter { b[it] == ' ' }.takeIf { it.isNotEmpty() }?.let { return it.random(rnd) }
        return free.random(rnd)
    }

    private fun newMyth(): Reply {
        val i = mem.inc("mythIdx") % myths.size
        game = Myth(i)
        return Reply("🤔 ¿Verdad o mito?\n«${myths[i].first}»", Mood.CURIOUS, 1, fx = Fx.QUESTION)
    }

    /** Respuesta a una partida en curso, o null si el mensaje no es para el juego. */
    fun play(t: String): Reply? {
        val g = game ?: return null
        if (Regex("^(para|basta|ya no|no quiero jugar|salir|me rindo|dejalo|paso|no juego)\\b").containsMatchIn(t)) {
            game = null
            return when (g) {
                is Hangman -> Reply("¡La palabra era ${g.word}! 😜 Otra vez será.", Mood.HAPPY, 0)
                is Ttt -> Reply("¡Vale! Lo dejamos en tablas 🤝", Mood.HAPPY, 0)
                is Myth -> Reply(myths[g.idx].third, Mood.HAPPY, 0)
                Rpsls -> Reply("🖖 Larga vida y prosperidad. ¡Buena partida!", Mood.HAPPY, 0)
            }
        }
        return when (g) {
            is Hangman -> {
                val letters = t.uppercase().replace(" ", "")
                    .replace("Á", "A").replace("É", "E").replace("Í", "I").replace("Ó", "O").replace("Ú", "U").replace("Ü", "U")
                val target = g.word.replace("Ñ", "N")
                if (letters.length > 1) {
                    if (Regex("^(LA)?LETRA[A-ZÑ]$").matches(letters)) return play(letters.last().lowercase())
                    // una frase con espacios u otra cosa: no es para el juego (solo cuenta una palabra suelta)
                    if (' ' in t.trim() || letters.length < 3 || !letters.all { it.isLetter() }) return null
                    if (letters == target) { game = null; mem.inc("games"); mem.inc("wins"); return Reply("🎉 ¡SÍÍÍ! Era ${g.word}. ¡Qué crack!", Mood.EXCITED, 6, fx = Fx.CONFETTI) }
                    g.fails += 2
                } else {
                    val c = letters.firstOrNull() ?: return null
                    if (!c.isLetter()) return null
                    if (c in g.guessed || (c == 'N' && 'Ñ' in g.guessed)) return Reply("¡Esa ya la dijiste! 😅\n${board(g)}", Mood.CURIOUS, 0)
                    g.guessed += c; if (c == 'N') g.guessed += 'Ñ'
                    if (c !in target) g.fails++
                }
                when {
                    g.word.all { it in g.guessed } -> { game = null; mem.inc("games"); mem.inc("wins"); Reply("🎉 ¡Completada! Era ${g.word}.\n¡Eres un genio de las palabras! 🧠", Mood.EXCITED, 6, fx = Fx.CONFETTI) }
                    g.fails >= 6 -> { game = null; mem.inc("games"); Reply("💀 ¡Oh, no! Era ${g.word}. ¿Otra partida? Di «ahorcado».", Mood.SAD, 1) }
                    else -> Reply((if (letters.length == 1 && letters[0] in target) "¡Bien! ✅\n" else "¡Nop! ❌\n") + board(g), Mood.CURIOUS, 0)
                }
            }
            is Ttt -> {
                if (t.split(' ').size > 4) return null   // una frase larga no es una jugada
                val n = Regex("\\b([1-9])\\b").find(allDigitsLite(t))?.groupValues?.get(1)?.toInt() ?: return null
                val i = n - 1
                if (g.b[i] != ' ') return Reply("¡Esa casilla está ocupada! Elige otra 👀\n${board(g)}", Mood.CURIOUS, 0)
                g.b[i] = 'X'
                winner(g.b)?.let { game = null; mem.inc("games"); mem.inc("wins"); return Reply("${board(g)}\n🏆 ¡Has ganado! Me inclino ante ti 🙇", Mood.SAD, 5, fx = Fx.CONFETTI) }
                if (g.b.none { it == ' ' }) { game = null; mem.inc("games"); return Reply("${board(g)}\n🤝 ¡Empate! Mentes brillantes.", Mood.HAPPY, 2) }
                g.b[bestMove(g.b)] = 'O'
                winner(g.b)?.let { game = null; mem.inc("games"); return Reply("${board(g)}\n😎 ¡Tres en raya! Gané yo. ¿La revancha?", Mood.EXCITED, 2) }
                if (g.b.none { it == ' ' }) { game = null; mem.inc("games"); return Reply("${board(g)}\n🤝 ¡Empate!", Mood.HAPPY, 2) }
                Reply("${board(g)}\nTe toca 👉", Mood.CURIOUS, 0)
            }
            Rpsls -> {
                val opts = listOf("piedra", "papel", "tijera", "lagarto", "spock")
                val you = opts.firstOrNull { t.contains(it) } ?: return if (t.startsWith("si") || t.contains("otra")) Reply("🖖 ¡Vamos! ¿Piedra, papel, tijera, lagarto o Spock?", Mood.EXCITED, 0) else null
                val mine = opts.random(rnd)
                val beats = mapOf(
                    ("tijera" to "papel") to "corta", ("papel" to "piedra") to "tapa", ("piedra" to "lagarto") to "aplasta",
                    ("lagarto" to "spock") to "envenena a", ("spock" to "tijera") to "rompe", ("tijera" to "lagarto") to "decapita",
                    ("lagarto" to "papel") to "devora", ("papel" to "spock") to "desautoriza a", ("spock" to "piedra") to "vaporiza", ("piedra" to "tijera") to "aplasta",
                )
                val emoji = mapOf("piedra" to "✊", "papel" to "✋", "tijera" to "✌️", "lagarto" to "🦎", "spock" to "🖖")
                mem.inc("games")
                when {
                    you == mine -> Reply("${emoji[mine]} ¡Empate! ¿Otra?", Mood.CURIOUS, 1)
                    beats[you to mine] != null -> { mem.inc("wins"); Reply("${emoji[mine]} $mine… ¡${you.replaceFirstChar { it.uppercase() }} ${beats[you to mine]} $mine! Has ganado 😫 ¿Revancha?", Mood.SAD, 3, fx = Fx.CONFETTI) }
                    else -> Reply("${emoji[mine]} ¡${mine.replaceFirstChar { it.uppercase() }} ${beats[mine to you]} $you! Gané yo 😎 ¿Otra?", Mood.EXCITED, 2)
                }
            }
            is Myth -> {
                val m = myths[g.idx]
                if (t.split(' ').size > 5) return null
                val saysTrue = Regex("\\b(verdad|cierto|si|verdadero|real)\\b").containsMatchIn(t)
                val saysFalse = Regex("\\b(mito|falso|mentira|no)\\b").containsMatchIn(t)
                if (saysTrue == saysFalse) return null
                game = null; mem.inc("games")
                if (saysTrue == m.second) { mem.inc("wins"); Reply("✅ ¡Correcto! ${m.third}\n¿Otra? Di «verdad o mito».", Mood.EXCITED, 4, fx = Fx.STARS) }
                else Reply("❌ ¡Uy! ${m.third}\n¿Otra? Di «verdad o mito».", Mood.CURIOUS, 1)
            }
        }
    }
}
