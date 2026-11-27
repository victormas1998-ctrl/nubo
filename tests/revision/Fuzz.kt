package com.nubo.pet

import kotlinx.coroutines.runBlocking
import java.io.File

/** Revisión exhaustiva: cientos de frases, buscando excepciones, respuestas vacías y desvíos raros. */
fun main() = runBlocking {
    val f = File.createTempFile("fuzz", ".json"); f.delete()
    val mem = Memory(f)
    val kn = org.json.JSONArray(File("/home/claude/nubo/app/src/main/assets/conocimiento.json").readText()).let { a ->
        (0 until a.length()).map { i -> val o = a.getJSONObject(i); val k = o.getJSONArray("k"); KnowEntry(o.getString("c"), (0 until k.length()).map { k.getString(it) }, o.getString("a")) } }
    val brain = Brain(mem, LocalLlm(), kn)
    val phrases = File(System.getProperty("phrases")).readLines().filter { it.isNotBlank() && !it.startsWith("#") }
    var errors = 0
    for (line in phrases) {
        val (p, expect) = line.split(" => ").let { it[0] to it.getOrNull(1) }
        for (h in listOf(10, 3)) {
            val ctx = Ctx(if (h == 3) 12 else 70, h == 3, h, 4, emptyList(), 5000)
            val r = runCatching { brain.respond(p, ctx) }
            if (r.isFailure) { errors++; println("💥 [$p] h=$h → ${r.exceptionOrNull()}"); r.exceptionOrNull()?.printStackTrace(); continue }
            val t = r.getOrThrow().text
            if (t.isBlank()) { errors++; println("⚠️ vacío: [$p]") }
            if (h == 10) {
                val bad = expect != null && expect.split("|").none { t.contains(it, ignoreCase = true) }
                if (bad) errors++
                println("${if (bad) "❌" else "·"} $p → ${t.replace("\n", " ⏎ ").take(150)}")
            }
        }
    }
    repeat(30) { runCatching { brain.idleThought(Ctx(50, false, 15, 3, emptyList(), 100)) }.onFailure { errors++; println("💥 idle: $it") } }
    println("\nERRORES: $errors de ${phrases.size} frases")
}
