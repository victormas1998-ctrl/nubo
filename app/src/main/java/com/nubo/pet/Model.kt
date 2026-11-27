package com.nubo.pet

import kotlin.math.sqrt

enum class Mood { HAPPY, NEUTRAL, SAD, SLEEPY, DIZZY, CURIOUS, EXCITED, HUNGRY, LOVE }

/** Efectos visuales que acompañan a una respuesta. */
enum class Fx { HEARTS, FOOD, STARS, CONFETTI, QUESTION, NOTES, ZZZ, BUBBLES, RAINBOW }

data class Look(
    val name: String = "Nubo",
    val color: Long = 0xFFFFA6C9,   // rosa ajolote 🦎
    val eyes: Int = 0,
    val accessory: Int = 0,
    val ears: Int = 5,              // 5 = branquias y cola de ajolote
    val pattern: Int = 0,
    val scene: Int = 0,
    val outfit: Int = 0,          // disfraz: 0 ninguno, 1 caballero, 2 agente, 3 saltarín, 4 astronauta
    val portalGun: Boolean = true, // usa el lanzaportales de vez en cuando
    val accessory2: Int = 0,      // segundo accesorio (p. ej. gafas + gorro)
)

/** Idea de conversación: si [send] es true se envía tal cual; si no, se escribe en la caja para que la completes. */
data class Topic(val label: String, val text: String, val send: Boolean)

/** Entrada del paquete de conocimiento incluido (assets/conocimiento.json). */
data class KnowEntry(val cat: String, val keys: List<String>, val answer: String)

data class Place(val name: String, val lat: Double, val lon: Double, val time: Long = System.currentTimeMillis())

data class ChatMsg(val fromPet: Boolean, val text: String, val time: Long = System.currentTimeMillis())

/** topic = cómo lo escribió el usuario; pred = el resto ("es la capital de Francia"). kind 1 = pregunta/respuesta */
data class Fact(val topic: String, val pred: String, val kind: Int = 0) {
    fun say(): String = when (kind) {
        1 -> "Me enseñaste que: $pred"
        2 -> "Claude me enseñó que: $pred"
        else -> "${topic.replaceFirstChar { it.uppercase() }} $pred"
    }
}

sealed interface PetAction {
    data class SavePlace(val name: String) : PetAction
    data class GuideTo(val place: Place) : PetAction
    data class MapsSearch(val query: String) : PetAction
    data class MapsNavigate(val query: String) : PetAction
    data class Rename(val name: String) : PetAction
    data class Timer(val seconds: Int, val label: String) : PetAction
    data class Alarm(val hour: Int, val minute: Int, val label: String) : PetAction
    data class Remind(val minutes: Int, val text: String) : PetAction
    data class Torch(val on: Boolean) : PetAction
    data class Open(val tab: Int) : PetAction
    /** Aprende tu horario: minutos desde medianoche (null = no cambiar). */
    data class Schedule(val bedMin: Int?, val wakeMin: Int?) : PetAction
    data object Feed : PetAction
    data object Sleep : PetAction
    data object TorchSos : PetAction
    data object Storage : PetAction
    data class OpenApp(val name: String) : PetAction
    data class OpenSettings(val kind: String) : PetAction
    data class PlayMusic(val query: String) : PetAction
    data object Weather : PetAction
    data object PasteNote : PetAction
    data object RandomLook : PetAction
    data class ShareText(val text: String) : PetAction
    data class Ambient(val kind: String, val minutes: Int = 30) : PetAction
    data class Calendar(val dayOffset: Int) : PetAction
    data object ScreenTime : PetAction
    data class CarMode(val on: Boolean) : PetAction
}

data class Reply(
    val text: String,
    val mood: Mood = Mood.HAPPY,
    val xp: Int = 1,
    val action: PetAction? = null,
    val fx: Fx? = null,
)

sealed interface UiEvent {
    data class OpenTab(val index: Int) : UiEvent
    data class OpenUri(val uri: String, val pkg: String? = null) : UiEvent
    data class Timer(val seconds: Int, val label: String) : UiEvent
    data class Alarm(val hour: Int, val minute: Int, val label: String) : UiEvent
    data class Speak(val text: String) : UiEvent
    data class Haptic(val strong: Boolean) : UiEvent
    data object AskNotifications : UiEvent
    data class AskPermission(val permission: String) : UiEvent
}

/** Comidas para elegir: emoji, nombre, energía, felicidad, nivel necesario, reacción. */
data class Food(val emoji: String, val name: String, val energy: Float, val joy: Float, val level: Int, val reaction: String)

object Foods {
    val all = listOf(
        Food("🪱", "Gusanito", 30f, 8f, 1, "¡MI FAVORITO! Los ajolotes adoramos los gusanitos 🤤"),
        Food("🍎", "Manzana", 20f, 3f, 1, "Crunch crunch… ¡qué fresquita! 🍎"),
        Food("🍪", "Galleta", 12f, 8f, 1, "¡Galleta! No se lo digas a mi dentista 🤫"),
        Food("🦐", "Gambitas", 35f, 10f, 2, "¡Gambitas! Esto es un banquete de río 🦐✨"),
        Food("🍣", "Sushi", 30f, 6f, 3, "Itadakimasu… ¡qué elegante soy! 🍣"),
        Food("🥦", "Brócoli", 25f, -3f, 1, "Mmm… vale, me lo como porque es sano 😑🥦"),
        Food("🍦", "Helado", 10f, 15f, 4, "¡Brrr! ¡Me ha dado frío en el cerebro! 🧠🍦"),
        Food("🍓", "Fresas", 18f, 9f, 2, "¡Fresas! Sabías que no son bayas, ¿verdad? 🍓"),
        Food("🎂", "Tarta", 20f, 20f, 6, "¡¿Es mi cumpleaños?! ¡Tarta! 🎂🎉"),
    )
}

/** Lo que se desbloquea al subir de nivel: nombre a nivel necesario. */
object Unlocks {
    val accessories = listOf(
        "Nada" to 1, "Lazo" to 2, "Sombrero" to 3, "Cascos" to 4, "Antena" to 5, "Corona" to 7,
        "Flor" to 2, "Bufanda" to 3, "Gafas de sol" to 5, "Gorro de fiesta" to 6,
        "Gorro de Papá Noel" to 2, "Gorro de lana" to 2, "Corona de flores" to 3, "Gafas de buceo" to 3,
        "Calabaza" to 4, "Gorro de dormir" to 2, "Gafas redondas" to 2, "Mochila" to 2,
    )
    val eyes = listOf("Redondos" to 1, "Brillantes" to 2, "Puntitos" to 1, "Gafas" to 4, "Estrella" to 6)
    val ears = listOf("Ninguna" to 1, "Gato" to 1, "Conejo" to 2, "Osito" to 3, "Cuernitos" to 6, "Ajolote" to 1)
    val patterns = listOf("Liso" to 1, "Manchas" to 2, "Corazón" to 3, "Rayas" to 4, "Galaxia" to 8, "Pecas" to 2, "Degradado" to 3)
    val outfits = listOf("Ninguno" to 1, "🗡️ Caballero" to 1, "🔦 Agente" to 2, "🍄 Saltarín" to 2, "🚀 Astronauta" to 3,
        "🏴‍☠️ Pirata" to 2, "👨‍🍳 Chef" to 2, "🧙 Mago" to 4, "🚒 Bombero" to 3, "🦖 Dinosaurio" to 3, "🦸 Superhéroe" to 5)
    val scenes = listOf("Cielo real" to 1, "Prado" to 1, "Playa" to 2, "Espacio" to 3, "Bosque" to 4, "Nieve" to 5,
        "Acuario" to 1, "Lago al atardecer" to 2, "Cueva de cristales" to 4, "Fondo marino" to 3, "🎲 Sorpresa diaria" to 2, "📷 Mi foto" to 1)
    val colors = listOf(
        0xFFFFA6C9, 0xFFFFD27F, 0xFF8FB8FF, 0xFF4A4A5E,
        0xFF7C9CFF, 0xFFFF8FAB, 0xFF7ED957, 0xFFFFC94D, 0xFFB18CFF, 0xFF5ED6D6,
        0xFFFF9F5A, 0xFFB0B7C3, 0xFFFF6B6B, 0xFF3DDC97, 0xFF6C63FF, 0xFFF5F0E1,
        // variantes reales de ajolote: dorado albino, melanístico (casi negro) y salvaje (verde oliva)
        0xFFFFD54F, 0xFF33333D, 0xFF7A8450,
    )
}

/** Logros: id, título, descripción. */
object Achievements {
    val all = listOf(
        Triple("first_fact", "Primera lección", "Enséñale su primera cosa"),
        Triple("ten_facts", "Cerebrito", "Enséñale 10 cosas"),
        Triple("fifty_facts", "Enciclopedia", "Enséñale 50 cosas"),
        Triple("name", "Presentaciones", "Dile cómo te llamas"),
        Triple("first_place", "Cartógrafo", "Guarda tu primer sitio"),
        Triple("arrive", "¡Llegamos!", "Llega a un destino con su guía"),
        Triple("explorer", "Explorador", "Recorre 300 puntos de mapa"),
        Triple("object", "Memoria de elefante", "Encuentra un objeto perdido"),
        Triple("gamer", "Jugón", "Juega 10 partidas"),
        Triple("winner", "Invencible", "Gana 5 partidas"),
        Triple("feed10", "Chef", "Dale de comer 10 veces"),
        Triple("pet50", "Mimoso", "Acarícialo 50 veces"),
        Triple("streak3", "Constante", "3 días seguidos juntos"),
        Triple("streak7", "Inseparables", "7 días seguidos juntos"),
        Triple("diary", "Querido diario", "Cuéntale cómo te sientes 5 veces"),
        Triple("lvl5", "Creciendo", "Llega a nivel 5"),
        Triple("lvl10", "Leyenda", "Llega a nivel 10"),
        Triple("brain", "Supercerebro", "Instala la IA local"),
        Triple("night", "Búho", "Habla con él después de medianoche"),
        Triple("shake", "Terremoto", "Agítalo 10 veces"),
        Triple("claude", "Amigo de Claude", "Aprende algo nuevo preguntándole a Claude"),
        Triple("curious", "Sabelotodo", "Pregúntale 20 cosas de su enciclopedia"),
        Triple("overlay", "Fuera de la caja", "Déjalo pasear por tu pantalla"),
        Triple("snacks", "Cazagalletas", "Atrapa 10 galletas en la pantalla"),
        Triple("sleep", "Dulces sueños", "Duerme una noche entera con Nubo"),
        Triple("teacher", "Maestro", "Responde 10 preguntas de Nubo"),
        Triple("places5", "Trotamundos", "Guarda 5 sitios en el mapa"),
        Triple("places15", "Explorador experto", "Guarda 15 sitios en el mapa"),
        Triple("postcards", "Coleccionista", "Consigue 5 postales de escenarios"),
    )
}

fun levelFor(xp: Int) = 1 + sqrt(xp / 20.0).toInt()
fun xpForLevel(level: Int) = (level - 1) * (level - 1) * 20
