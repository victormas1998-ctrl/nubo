package com.nubo.pet

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Ayuda de Claude (opcional): cuando hay internet y una clave de API, Nubo puede preguntarle a Claude
 * lo que no sabe, y guarda la respuesta en su memoria para responder después SIN conexión.
 * La clave se guarda solo en el almacenamiento privado de la app.
 */
class ClaudeHelper(private val ctx: Context) {
    var apiKey: String = ""
    var model: String = DEFAULT_MODEL

    val configured get() = apiKey.startsWith("sk-ant-")

    fun online(): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun ask(question: String, context: String, petName: String): String? {
        if (!configured || !online()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("model", model)
                    .put("max_tokens", 400)
                    .put("system",
                        "Estás ayudando a $petName, una mascota virtual ajolote que vive en un móvil y quiere aprender. " +
                            "Responde en español, en 2-4 frases claras, amables y correctas, con algún emoji. " +
                            "No des información peligrosa, ilegal ni para adultos; si la pregunta es de ese tipo, recházala con amabilidad. " +
                            "Contexto: $context")
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", question)))
                val con = (URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 10_000; readTimeout = 30_000; doOutput = true
                    setRequestProperty("content-type", "application/json")
                    setRequestProperty("x-api-key", apiKey)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                con.outputStream.use { it.write(body.toString().toByteArray()) }
                if (con.responseCode !in 200..299) return@runCatching null
                val json = JSONObject(con.inputStream.bufferedReader().readText())
                val content = json.getJSONArray("content")
                buildString {
                    for (i in 0 until content.length()) content.getJSONObject(i).takeIf { it.optString("type") == "text" }?.let { append(it.getString("text")) }
                }.trim().ifBlank { null }
            }.getOrNull()
        }
    }

    companion object { const val DEFAULT_MODEL = "claude-haiku-5-5" }
}
