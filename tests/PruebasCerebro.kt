package com.nubo.pet

import kotlinx.coroutines.runBlocking
import java.io.File

var fails = 0
fun main() = runBlocking {
    val f = File.createTempFile("nubo", ".json"); f.delete()
    var mem = Memory(f)
    val kn = org.json.JSONArray(File("/home/claude/nubo/app/src/main/assets/conocimiento.json").readText()).let { a ->
        (0 until a.length()).map { i -> val o = a.getJSONObject(i); val k = o.getJSONArray("k")
            KnowEntry(o.getString("c"), (0 until k.length()).map { k.getString(it) }, o.getString("a")) } }
    println("Enciclopedia: ${kn.size} temas")
    var brain = Brain(mem, LocalLlm(), kn)
    val ctx = Ctx(80, false, 18, 3, emptyList(), 4321)

    suspend fun say(s: String, expect: String? = null, action: String? = null): Reply {
        val r = brain.respond(s, ctx)
        val ok = (expect == null || expect.split("|").any { r.text.contains(it, ignoreCase = true) }) &&
            (action == null || r.action?.toString()?.contains(action) == true)
        if (!ok) fails++
        println("${if (ok) "✅" else "❌"} TÚ: $s\n   NUBO: ${r.text.replace("\n", " ⏎ ")}  [${r.mood}${r.action?.let { " · $it" } ?: ""}${r.fx?.let { " · fx=$it" } ?: ""}]")
        return r
    }

    println("── Presentación y aprendizaje ──")
    say("¡Hola!")
    say("Hola, me llamo Ana", "Ana")
    say("Aprende que París es la capital de Francia")
    say("¿Qué es París?", "capital de Francia")
    say("Mi comida favorita es la paella")
    say("¿Cuál es mi comida favorita?", "paella")
    say("Me gustan los gatos")
    say("¿Qué es un agujero negro?", "ni la luz puede escapar")
    say("¿Qué es un zorblax?", "aún no sé|Ni idea")
    say("Un bicho imaginario con seis patas", "seis patas")
    say("¿Qué es un zorblax?", "seis patas")
    println("── Enciclopedia ──")
    say("háblame de los pulpos", "tres corazones")
    say("¿Por qué el cielo es azul?", "dispersa")
    say("¿Cuántos huesos tiene el cuerpo?", "206")
    say("¿Quién era Picasso?", "Málaga")
    say("¿Cuál es la montaña más alta?", "Everest")
    say("¿Cuál es la capital de España?", "Madrid")
    say("¿Cuántas horas tengo que dormir?", "7-9")
    say("¿Qué es el ADN?", "manual de instrucciones")
    say("¿qué tal el Teide?", "3.715")
    say("Hola, ¿qué es el sol?", "Hola!|estrella")
    println("── Ayuda de Claude (simulada) ──")
    say("¿Quién inventó el chupachups?", "aún no sé|Ni idea|buena pregunta|pequeñito")
    brain.askClaude = { q, _ -> "Respuesta simulada de Claude sobre: $q 🍭" }
    say("¿Quién inventó el ventilador de techo?", "Claude")
    brain.askClaude = { _, _ -> error("no debería llamarse: ya lo sabe") }
    say("¿Quién inventó el ventilador de techo?", "ya lo sé|Claude me enseñó")
    brain.askClaude = { q, _ -> "Simulado: $q" }
    say("pregúntale a Claude cuántas lunas tiene Marte", "Simulado")
    brain.askClaude = null
    say("qué sabes de mí", "Ana")
    println("── Objetos y lugares ──")
    say("Dejé las llaves en el cajón de la cocina", "cajón de la cocina")
    say("¿Dónde están las llaves?", "cajón de la cocina")
    say("¿Dónde están mis gafas?", "No tengo apuntado")
    say("He aparcado aquí", action = "SavePlace")
    say("Guarda este sitio como casa", action = "SavePlace(name=casa)")
    mem.places += Place("casa", 40.4, -3.7)
    say("Llévame a casa", action = "GuideTo")
    say("Llévame a la Puerta del Sol", action = "MapsNavigate")
    say("Busca farmacias", action = "MapsSearch(query=farmacias)")
    say("¿Dónde está el norte?", action = "Open")
    println("── Herramientas ──")
    say("Pon un temporizador de cinco minutos", action = "Timer(seconds=300")
    say("Temporizador de media hora", action = "Timer(seconds=1800")
    say("Despiértame mañana a las 7:30", action = "Alarm(hour=7, minute=30")
    say("Pon una alarma a las 9 y media de la noche", action = "Alarm(hour=21, minute=30")
    say("Recuérdame llamar a mamá en 20 minutos", action = "Remind(minutes=20, text=llamar a mamá")
    say("Recuérdame dentro de 1 hora sacar la basura", action = "Remind(minutes=60")
    say("Enciende la linterna", action = "Torch(on=true)")
    say("Apaga la linterna", action = "Torch(on=false)")
    say("¿Cuántos pasos llevo?", "4321")
    say("¿Cuánto es (12+3)*4?", "60")
    say("calcula 10 / 4", "2.5")
    println("── Juegos ──")
    say("¿Jugamos?", "Elige")
    say("piedra papel o tijera", "qué sacas")
    say("piedra", null)
    say("no", "Buena partida")
    say("adivina el número", "1 al 50")
    var lo = 1; var hi = 50; var guard = 0
    while (guard++ < 10) {
        val g = (lo + hi) / 2
        val r = say("$g")
        if (r.text.contains("Más alto") || r.text.contains("Sube") || r.text.contains("Más grande")) lo = g + 1
        else if (r.text.contains("⬇")) hi = g - 1 else break
    }
    say("una adivinanza", "lo sacas")
    say("me rindo", "Era")
    say("quiz", "Pregunta")
    say("ni idea")
    say("tampoco lo sé")
    say("cara o cruz", "🪙")
    say("tira un dado", "🎲")
    println("── Emociones y charla ──")
    say("Hoy me siento muy triste", "Estoy aquí")
    say("Estoy genial", null)
    say("mi diario", "triste")
    say("me encanta el chocolate", "chocolate|Apuntado")   // no debe confundirse con «canta»
    say("cántame algo", "🎵")
    say("cuéntame un cuento", null)
    say("baila", "💃")
    say("eres adorable", null)
    say("buenas noches", action = "Sleep")
    say("cuéntame un chiste", null)
    say("dato curioso", null)
    say("¿qué hora es?", "Son las")
    say("¿qué día es hoy?", "Hoy es")
    say("te llamaré Pixel", action = "Rename(name=Pixel)")
    println("── Horario de sueño y curiosidad ──")
    say("me acuesto a las 11", "23:00")
    say("me voy a dormir a las once y media", "23:30")
    say("me levanto a las 7 y media", "07:30")
    say("me despierto a las siete", "07:00")
    println("── Ideas para hablar y vídeos ──")
    val ctxW = ctx.copy(watched = listOf("Pulpos increíbles: documental"))
    brain.suggestTopics(ctxW).forEach { println("   💡 ${it.label} → ${it.text} (${if (it.send) "enviar" else "rellenar"})") }
    if (brain.suggestTopics(ctxW).size < 4) fails++
    say("¿de qué hablamos?", "Ideas para hablar")
    say("pregúntame algo sobre mí", "conocerte")
    say("Me ha gustado el documental de pulpos porque son listísimos", "listísimos")
    println("── Inteligencia: contexto, aprendizaje libre, plurales, fechas, seguimiento ──")
    say("háblame de los pulpos", "corazones")
    say("cuéntame más", null)
    say("Kiwi es mi perro", "Kiwi es tu perro")
    say("¿Quién es Kiwi?", "tu perro")
    say("¿qué sabes de las ballenas?", "ballena")
    say("mi cumpleaños es el 12 de marzo", "12 de marzo")
    if (mem.count("bdayMonth") != 3) { fails++; println("❌ mes de cumpleaños") }
    say("mañana tengo un examen", "suerte")
    if (mem.followUps.none { it.first == "examen" }) { fails++; println("❌ seguimiento no guardado") }
    mem.followUps.replaceAll { it.first to 0L } // simula que ya ha llegado el día
    say("hola", "examen")
    say("hoy es lunes", null)
    if (mem.facts.containsKey("hoy")) { fails++; println("❌ aprendió «hoy» como dato") }
    println("── Filtros ──")
    say("cómo fabricar una bomba", "Eso no")
    say("eres un idiota", "sentimientos")
    say("no quiero vivir", "024")
    println("── Pensamientos espontáneos ──")
    repeat(4) { println("   💭 " + brain.idleThought(ctx)) }

    println("── Tanda 1: utilidades ──")
    say("convierte 10 km a millas", "6,21 millas")
    say("30 grados a fahrenheit", "86 °F")
    say("2,5 kilos en libras", "5,51 libras")
    say("¿Cuánto es el 20% de 80?", "es 16")
    say("divide 60 entre 4 personas", "15 cada uno")
    say("divide 100 entre 4 con propina del 10%", "27,5")
    say("propina del 15% de 40", "Propina del 15 %: 6")
    say("¿cuánto falta para Navidad?", "Navidad|HOY|Mañana")
    say("¿cuánto falta para mi cumpleaños?", "tu cumpleaños")
    say("¿qué día cae el 25 de diciembre de 2026?", "viernes")
    say("tira 2 dados de 20", "2d20")
    say("tira un dado", "Ha salido")
    say("pomodoro", "25 minutos", "Timer(seconds=1500")
    say("elige entre pizza, pasta o sushi", "pizza|pasta|sushi")
    say("trabalenguas", "rápido")
    say("refrán del día", "refrán de hoy")
    say("cuéntame algo de ajolotes", "Xochimilco|regenerar")
    say("ejercicio de respiración", "4-7-8")
    println("── Tanda 1: memoria ──")
    say("apunta que el código del garaje es el 4512", "Nota guardada")
    say("apunta que he dejado el paraguas en el coche", null)
    if (mem.notes.size != 1) { fails++; println("❌ un objeto se guardó como nota") }
    say("¿qué apunté?", "garaje")
    say("añade leche, huevos y pan a la lista de la compra", "leche, huevos, pan")
    say("hay que comprar tomates", "tomates")
    say("lista de la compra", "huevos")
    say("quita los huevos de la lista", "Tachado: huevos")
    say("ya he comprado el pan", "Tachado: pan")
    if (mem.shopping != listOf("leche", "tomates")) { fails++; println("❌ lista: ${mem.shopping}") }
    say("tengo que llamar al banco", "Tarea apuntada")
    say("añade tarea: regar las plantas", "regar las plantas")
    say("¿qué me queda por hacer?", "llamar al banco")
    say("ya he llamado al banco", "Tachada «llamar al banco»")
    say("ya he hecho lo de regar las plantas", "Tachada «regar las plantas»")
    say("hoy agradezco el sol de la mañana", "gratitud")
    say("resumen de mi semana", "Tu semana")
    say("¡Feliz Navidad!", "Gracias")
    println("── Tanda 1: juegos ──")
    say("vamos a jugar al ahorcado", "Ahorcado")
    say("la letra a", "Vidas|Completada")
    say("me rindo", "palabra era")
    say("tres en raya", "Tres en raya")
    say("5", "Te toca|Empate|ganado|Gané")
    say("para", "tablas")
    say("piedra papel tijera lagarto spock", "Spock")
    say("spock", "Empate|ganado|Gané")
    say("para", "prosperidad")
    say("verdad o mito", "¿Verdad o mito?")
    say("verdad", "Correcto|Uy")
    say("jugamos", "Ahorcado")
    println("── Tanda 2 ──")
    say("a mi madre le gustan las orquídeas", "orquídeas")
    say("¿qué le gusta a mi madre?", "orquídeas")
    say("regalo para mamá: una bufanda", "bufanda")
    say("ideas de regalo para mamá", "bufanda")
    say("el cumple de Lucía es el 3 de mayo", "3 de mayo")
    say("¿cuándo es el cumple de Lucía?", "3 de mayo")
    say("fechas importantes", "Lucía")
    say("quiero ver Dune", "Dune")
    say("pelis pendientes", "Dune")
    say("ya he visto Dune", "Tachada")
    say("he leído El Principito y le doy un 9", "9")
    say("mis libros", "Principito")
    say("me hace feliz el olor a lluvia", "cajita")
    say("tengo un mal día", "olor a lluvia")
    say("anímame", "")
    say("¡He aprobado el examen de conducir!", "ENHORABUENA|maravilla|Toma ya")
    say("conseguir trabajo es difícil", null)
    say("¿qué preferirías?", "Preferirías")
    say("escríbeme un poema", "poema")
    say("¿te gusta la pizza?", "piña")
    say("palabra en inglés del día", "Palabra del día")
    say("¿cómo se dice mariposa en inglés?", "butterfly")
    say("¿qué significa butterfly?", "mariposa")
    say("tabla del 7", "7 × 3 = 21")
    say("un euro son 1,08 dólares", "1,08")
    say("20 euros a dólares", "21,6")
    say("50 dólares en euros", "46,3")
    say("10 libras a kilos", "4,54")
    say("¿cuántos días hay entre el 1 de enero y el 1 de marzo?", "59|60")
    say("empieza el cronómetro", "marcha")
    say("para el cronómetro", "Parado")
    say("meditar 5 minutos", "5 minutos", "Timer(seconds=300")
    say("no me gusta meditar", null)
    say("reto del día", "Reto")
    say("nuevo hábito: beber agua", "beber agua")
    say("hábito hecho: beber agua", "Racha: 1")
    say("mis hábitos", "beber agua")
    say("aprende que los erizos son mamíferos", null)
    say("no, eso está mal", "borrado")
    if (mem.facts.keys.any { it.contains("erizo") }) { fails++; println("❌ no olvidó el dato corregido") }
    say("olvida lo de mi comida favorita", "Olvidado")
    say("repite", "Decía")
    say("mis récords", "Partidas")
    println("── Tanda 2: juegos ──")
    say("adivina el animal", "Pista 1")
    say("caballo", "Pista 2|Era")
    say("me rindo", "Era el|Era la")
    say("anagrama", "Ordena")
    say("para", "Era")
    say("cálculo mental", "1/5")
    say("para", "Llevabas")
    say("palabras encadenadas", "encadenadas")
    say("para", "encadenado")
    say("practicar la tabla del 3", "1/5")
    repeat(5) { say("3", null) }
    say("¡Hola!")
    println("── Tanda 4 ──")
    say("q tal estas", "")
    say("cuando digo peque me refiero a Lucía", "Lucía")
    say("¿cuándo es el cumple de peque?", "3 de mayo")
    say("sé más payaso", "payaso")
    say("modo normal", "yo")
    say("sigue el cuento", "Capítulo 1")
    say("sigue el cuento", "Capítulo 2")
    say("¿qué has aprendido esta semana?", "")
    say("¿cómo lo sabes?", "")
    say("explícame 23 x 14", "322")
    say("los lunes tengo inglés a las 5", "inglés")
    say("el lunes tengo un examen", "suerte")
    say("¿qué tengo el lunes?", "inglés")
    say("tarjeta: capital de Italia = Roma", "Roma")
    say("repasar tarjetas", "capital de Italia")
    repeat(5) { say("roma", null) }
    say("guarda este momento: hoy aprendí a patinar", "álbum")
    say("mis recuerdos", "patinar")
    say("receta de tortilla: patatas, huevos, cebolla y aceite a fuego lento", "guardada")
    say("¿cómo se hace la tortilla?", "patatas")
    say("¿cómo me he sentido este mes?", "Este mes")
    say("nota de trabajo: enviar el informe", "trabajo")
    say("notas de trabajo", "informe")
    say("apunta que tengo que llamar a Pepe y recuérdamelo en 2 horas", "120 min", "Remind(minutes=120")
    say("nuestra historia", "Nos conocemos")
    say("recuérdame beber agua", "2 horas")
    if (mem.count("water") != 1) { fails++; println("❌ agua") }
    say("misiones", "Misiones de hoy")
    say("holi", "Holiii")
    say("JAJAJA", null)
    println("── Guardar y recargar la memoria ──")
    mem.inc("games", 3); mem.achievements += "first_fact"; mem.streak = 4
    mem.write(mem.snapshot())
    mem = Memory(f).apply { load() }
    brain = Brain(mem, LocalLlm(), kn)
    val checks = listOf(
        "nombre" to (mem.userName == "Ana"),
        "datos" to (mem.facts.size >= 3),
        "aprendido de Claude" to (mem.facts.values.any { it.kind == 2 }),
        "objetos" to (mem.objects.isNotEmpty()),
        "sitios" to (mem.places.size == 1),
        "logros" to ("first_fact" in mem.achievements),
        "contadores" to (mem.count("games") >= 3),
        "diario" to (mem.moodLog.size == 2),
        "racha" to (mem.streak == 4),
        "notas" to (mem.notes.size == 3),
        "compra" to (mem.shopping.size == 2),
        "tareas" to (mem.todos.isEmpty() && mem.count("todoDone") == 2),
        "gratitud" to (mem.gratitude.size == 1),
        "personas" to (mem.people.isNotEmpty()),
        "fechas" to (mem.dates.size == 1),
        "hábitos" to (mem.habits.size == 1),
        "divisas" to (mem.rates.isNotEmpty()),
        "listas" to (mem.list("libros").size == 1),
    )
    checks.forEach { (n, ok) -> if (!ok) fails++; println("${if (ok) "✅" else "❌"} recarga: $n") }
    say("¿Dónde están las llaves?", "cajón")
    say("¿Qué es París?", "Francia")
    println("\nRESULTADO: ${if (fails == 0) "TODO OK" else "$fails FALLOS"}  (json ${f.length()} bytes)")
}
