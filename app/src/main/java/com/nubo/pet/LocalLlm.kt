package com.nubo.pet

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Cerebros que la app puede descargar sola (gratis, sin claves, licencia Apache 2.0). */
data class BrainModel(val id: String, val title: String, val desc: String, val url: String, val sizeMb: Int, val template: String)

object BrainModels {
    private const val HF = "https://huggingface.co/litert-community"
    val all = listOf(
        BrainModel("qwen05", "🐣 Cerebro rápido", "Qwen 2.5 · 0,5B · ~550 MB · va bien en casi cualquier móvil",
            "$HF/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task", 550, "chatml"),
        BrainModel("qwen15", "🧠 Cerebro listo", "Qwen 2.5 · 1,5B · ~1,6 GB · más listo, necesita 6 GB de RAM",
            "$HF/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.task", 1600, "chatml"),
    )
}

/**
 * "Cerebro grande" opcional: un modelo de lenguaje que corre DENTRO del móvil (MediaPipe).
 * Se descarga una vez (o se importa un .task) y a partir de ahí funciona sin conexión.
 * Si no hay modelo, Nubo sigue funcionando con su cerebro propio (Brain.kt).
 */
class LocalLlm(private val ctx: Context) {
    private var engine: LlmInference? = null
    private val mutex = Mutex()
    private val dir get() = ctx.getExternalFilesDir(null) ?: ctx.filesDir
    val modelFile: File get() = File(dir, "nubo_model.task")
    private val partFile get() = File(dir, "nubo_model.part")
    private val prefs get() = ctx.getSharedPreferences("brain", Context.MODE_PRIVATE)
    val ready: Boolean get() = engine != null
    /** "gemma" o "chatml": cada familia de modelos espera un formato de conversación distinto. */
    val template: String get() = prefs.getString("template", "gemma") ?: "gemma"
    val modelName: String get() = prefs.getString("name", "Modelo importado") ?: "Modelo importado"

    suspend fun load(): Boolean = mutex.withLock { withContext(Dispatchers.IO) {
        if (!modelFile.exists()) return@withContext false
        runCatching {
            engine?.close(); engine = null
            val opts = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(modelFile.absolutePath)
                .setMaxTokens(768)
                .build()
            engine = LlmInference.createFromOptions(ctx, opts)
        }.onFailure { engine = null }.isSuccess
    } }

    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        // se copia aparte y solo al terminar sustituye al modelo actual (que puede estar en uso)
        val tmp = File(dir, "nubo_import.part")
        runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { input.copyTo(it, 1 shl 16) }
            } ?: return@withContext false
        }.onFailure { tmp.delete(); return@withContext false }
        mutex.withLock { engine?.close(); engine = null; modelFile.delete(); if (!tmp.renameTo(modelFile)) { tmp.copyTo(modelFile, true); tmp.delete() } }
        val name = uri.lastPathSegment.orEmpty().lowercase()
        prefs.edit().putString("template", if ("qwen" in name || "deepseek" in name || "smol" in name) "chatml" else "gemma")
            .putString("name", "Modelo importado").apply()
        load()
    }

    // ---------------- descarga automática ----------------
    /** Empieza a descargar un cerebro con el gestor de descargas de Android (sigue aunque cierres la app). */
    fun startDownload(m: BrainModel, wifiOnly: Boolean): Long {
        partFile.delete()
        val req = DownloadManager.Request(Uri.parse(m.url))
            .setTitle("Cerebro de Nubo 🧠").setDescription(m.title)
            .setDestinationUri(Uri.fromFile(partFile))
            .setAllowedOverMetered(!wifiOnly).setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        val id = ctx.getSystemService(DownloadManager::class.java).enqueue(req)
        prefs.edit().putLong("dl", id).putString("pendingTemplate", m.template).putString("pendingName", m.title).apply()
        return id
    }

    val downloadId: Long get() = prefs.getLong("dl", -1)

    /** Progreso 0..1, o null si no hay descarga. Devuelve -1f si falló. */
    fun progress(): Float? {
        val id = downloadId.takeIf { it >= 0 } ?: return null
        val c = ctx.getSystemService(DownloadManager::class.java).query(DownloadManager.Query().setFilterById(id)) ?: return null
        c.use {
            if (!it.moveToFirst()) return null
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            return when (status) {
                DownloadManager.STATUS_SUCCESSFUL -> 1f
                DownloadManager.STATUS_FAILED -> -1f
                else -> if (total > 0) done.toFloat() / total else 0f
            }
        }
    }

    /** Al terminar: renombra el archivo descargado y carga el cerebro. */
    suspend fun finishDownload(): Boolean {
        prefs.edit().remove("dl").apply()
        if (!partFile.exists() || partFile.length() < 50_000_000) return false
        val moved = mutex.withLock {   // el modelo anterior puede estar pensando: se cierra antes de sustituirlo
            engine?.close(); engine = null; modelFile.delete(); partFile.renameTo(modelFile)
        }
        if (!moved) return false
        prefs.edit().putString("template", prefs.getString("pendingTemplate", "chatml"))
            .putString("name", prefs.getString("pendingName", "Cerebro")).apply()
        return load()
    }

    fun cancelDownload() {
        downloadId.takeIf { it >= 0 }?.let { ctx.getSystemService(DownloadManager::class.java).remove(it) }
        prefs.edit().remove("dl").apply(); partFile.delete()
    }

    /** Construye el mensaje en el formato que entiende el modelo instalado. */
    fun format(system: String, user: String): String = if (template == "chatml")
        "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n"
    else "<start_of_turn>user\n$system\n\n$user<end_of_turn>\n<start_of_turn>model\n"

    @Volatile private var closeWhenDone = false

    suspend fun ask(prompt: String): String? = mutex.withLock {
        try {
            withContext(Dispatchers.Default) {
                runCatching { engine?.generateResponse(prompt)?.replace("<|im_end|>", "")?.replace("<end_of_turn>", "")?.trim() }.getOrNull()
            }
        } finally {
            if (closeWhenDone) { closeWhenDone = false; engine?.close(); engine = null }
        }
    }

    /** Cerrar el modelo mientras está pensando lo rompería por dentro: si está ocupado, se cierra al acabar. */
    fun close() {
        if (mutex.tryLock()) { try { engine?.close(); engine = null } finally { mutex.unlock() } } else closeWhenDone = true
    }
    fun remove() { close(); modelFile.delete() }
}
