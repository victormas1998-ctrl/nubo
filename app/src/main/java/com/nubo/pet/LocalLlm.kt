package com.nubo.pet

import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Cerebro grande" opcional: un modelo de lenguaje que corre DENTRO del móvil (MediaPipe + Gemma).
 * Se importa una vez un archivo .task y a partir de ahí funciona sin conexión.
 * Si no hay modelo, Nubo sigue funcionando con su cerebro propio (Brain.kt).
 */
class LocalLlm(private val ctx: Context) {
    private var engine: LlmInference? = null
    private val mutex = Mutex()
    val modelFile: File get() = File(ctx.filesDir, "nubo_model.task")
    val ready: Boolean get() = engine != null

    suspend fun load(): Boolean = withContext(Dispatchers.IO) {
        if (!modelFile.exists()) return@withContext false
        runCatching {
            engine?.close()
            val opts = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(modelFile.absolutePath)
                .setMaxTokens(768)
                .build()
            engine = LlmInference.createFromOptions(ctx, opts)
        }.onFailure { engine = null }.isSuccess
    }

    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                modelFile.outputStream().use { input.copyTo(it, 1 shl 16) }
            } ?: return@withContext false
        }.onFailure { modelFile.delete(); return@withContext false }
        load()
    }

    suspend fun ask(prompt: String): String? = mutex.withLock {
        withContext(Dispatchers.Default) { runCatching { engine?.generateResponse(prompt)?.trim() }.getOrNull() }
    }

    fun remove() { engine?.close(); engine = null; modelFile.delete() }
    fun close() { engine?.close(); engine = null }
}
