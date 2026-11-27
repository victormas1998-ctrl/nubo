package com.nubo.pet

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import java.util.Locale

/** Herramientas del móvil que usa Nubo: linterna, temporizador, alarma, recordatorios y voz. */
object Tools {
    const val CHANNEL = "nubo"

    fun torch(ctx: Context, on: Boolean): Boolean = runCatching {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        cm.setTorchMode(id, on); true
    }.getOrDefault(false)

    fun timer(ctx: Context, seconds: Int, label: String) = start(ctx, Intent(AlarmClock.ACTION_SET_TIMER)
        .putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, true))

    fun alarm(ctx: Context, h: Int, m: Int, label: String) = start(ctx, Intent(AlarmClock.ACTION_SET_ALARM)
        .putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m).putExtra(AlarmClock.EXTRA_MESSAGE, label)
        .putExtra(AlarmClock.EXTRA_SKIP_UI, true))

    private fun start(ctx: Context, i: Intent): Boolean = runCatching {
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    /** Cuenta atrás visible en la notificación (además del temporizador del reloj). */
    fun countdownNotification(ctx: Context, seconds: Int, label: String) = runCatching {
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return@runCatching
        ensureChannel(ctx)
        val end = System.currentTimeMillis() + seconds * 1000L
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat_nubo).setContentTitle("⏱️ $label")
            .setWhen(end).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true).setOnlyAlertOnce(true)
            .setTimeoutAfter(seconds * 1000L).setSilent(true).build()
        ctx.getSystemService(NotificationManager::class.java).notify(5151, n)
    }

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Nubo", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** Recordatorio con AlarmManager: llega aunque la app esté cerrada (sin internet). */
    fun remind(ctx: Context, minutes: Int, text: String, petName: String) {
        val i = Intent(ctx, ReminderReceiver::class.java).putExtra("text", text).putExtra("name", petName)
        val pi = PendingIntent.getBroadcast(ctx, (System.currentTimeMillis() % Int.MAX_VALUE).toInt(), i,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val at = SystemClock.elapsedRealtime() + minutes * 60_000L
        // Sin permiso de alarmas exactas: puede retrasarse algún minuto, a cambio de no gastar batería
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
    }

    /** Notificación a una hora exacta del reloj (p. ej. los «buenos días» de Nubo). */
    fun notifyAt(ctx: Context, atMs: Long, title: String, text: String) {
        val i = Intent(ctx, ReminderReceiver::class.java).putExtra("title", title).putExtra("text", text)
        val pi = PendingIntent.getBroadcast(ctx, 4242, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs + 30_000, pi)
    }

    fun notify(ctx: Context, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nubo).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).build()
        ctx.getSystemService(NotificationManager::class.java).notify((System.currentTimeMillis() % 100000).toInt(), n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val name = i.getStringExtra("name") ?: "Nubo"
        Tools.notify(ctx, i.getStringExtra("title") ?: "⏰ $name te recuerda…", i.getStringExtra("text") ?: "¡Lo que me pediste!")
    }
}

/** Estilos de voz: nombre, tono, velocidad. */
object VoicePresets {
    val all = listOf(
        Triple("🦎 Ajolote", 1.7f, 1.1f),
        Triple("🐿️ Ardilla", 2.0f, 1.35f),
        Triple("🧒 Peque", 1.35f, 1.05f),
        Triple("🙂 Natural", 1.0f, 1.0f),
        Triple("🐻 Osito grave", 0.7f, 0.92f),
        Triple("🤖 Robot", 0.55f, 0.85f),
        Triple("😴 Susurro", 1.1f, 0.75f),
        Triple("⚡ Rápido", 1.2f, 1.6f),
    )
}

/**
 * Voz del propio Android (sin conexión si la voz está descargada). Permite elegir entre todas las voces
 * en español instaladas en el móvil y un estilo (tono + velocidad).
 */
class Voice(ctx: Context, private var preset: Int = 0, private var voiceName: String = "") : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(ctx.applicationContext, this)
    var ready = false; private set
    private var pending: String? = null   // lo que quiso decir antes de que la voz estuviera lista

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            runCatching { tts.language = Locale("es", "ES") }; ready = true; apply()
            pending?.let { pending = null; say(it) }
        }
    }

    /** Voces en español instaladas: (id interno, nombre legible). */
    fun spanishVoices(): List<Pair<String, String>> = runCatching {
        tts.voices.orEmpty().filter { it.locale.language == "es" }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.locale.country != "ES" }, { it.name }))
            .mapIndexed { i, v ->
                val country = when (v.locale.country) { "ES" -> "España"; "MX" -> "México"; "US" -> "EE. UU."; "AR" -> "Argentina"; "CO" -> "Colombia"; "" -> "Español"; else -> v.locale.country }
                v.name to "Voz ${i + 1} · $country" + (if (v.isNetworkConnectionRequired) " 🌐" else "") + (if (v.quality >= 400) " ✨" else "")
            }
    }.getOrDefault(emptyList())

    fun configure(preset: Int, voiceName: String) { this.preset = preset; this.voiceName = voiceName; if (ready) apply() }

    private fun apply() = runCatching {
        val p = VoicePresets.all.getOrElse(preset) { VoicePresets.all[0] }
        tts.setPitch(p.second * pitchMul); tts.setSpeechRate(p.third * rateMul)
        if (voiceName.isNotBlank()) tts.voices?.firstOrNull { it.name == voiceName }?.let { tts.voice = it }
    }

    fun say(text: String, whisper: Boolean = false, extraPitch: Float = 1f) {
        if (!ready) { pending = text; return }
        runCatching { tts.setPitch(VoicePresets.all.getOrElse(preset) { VoicePresets.all[0] }.second * pitchMul * extraPitch) }
        val clean = text.replace(Regex("[\\p{So}\\p{Cn}\\uFE0F\\u200D]"), "").replace("•", ",").trim()
        val params = android.os.Bundle().apply { if (whisper) putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.45f) }
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, params, "nubo")
    }
    fun stop() = tts.stop()
    fun shutdown() = tts.shutdown()
    fun reapply() { if (ready) apply() }

    companion object {
        /** Ajuste fino del usuario sobre el estilo elegido (1 = sin cambios). */
        @Volatile var rateMul = 1f
        @Volatile var pitchMul = 1f
    }
}
