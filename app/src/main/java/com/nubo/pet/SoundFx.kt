package com.nubo.pet

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sonidos de Nubo generados con código (sin archivos): burbujas, saltitos, grititos, fanfarrias,
 * melodía de buenos días y sonidos relajantes continuos (lluvia, olas, ruido suave).
 */
object SoundFx {
    private const val RATE = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile var volume = 0.6f
    @Volatile var enabled = true
    private var ambientJob: Job? = null
    @Volatile var ambientName: String? = null; private set

    private fun attrs() = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    /** Reproduce una muestra corta ya generada. */
    private fun play(samples: ShortArray) {
        if (!enabled || volume <= 0f) return
        scope.launch {
            runCatching {
                val t = AudioTrack.Builder().setAudioAttributes(attrs())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build()
                t.write(samples, 0, samples.size); t.setVolume(volume); t.play()
                kotlinx.coroutines.delay(samples.size * 1000L / RATE + 100); t.release()
            }
        }
    }

    /** Tono con barrido de frecuencia y envolvente. */
    private fun tone(f0: Float, f1: Float, ms: Int, decay: Float = 6f, vol: Float = 0.5f): ShortArray {
        val n = RATE * ms / 1000; var ph = 0.0
        return ShortArray(n) { i ->
            val t = i / n.toFloat(); val f = f0 + (f1 - f0) * t
            ph += 2 * PI * f / RATE
            val env = (1 - exp(-i / (RATE * 0.004f))) * exp(-decay * t)
            (sin(ph) * env * vol * Short.MAX_VALUE).toInt().toShort()
        }
    }
    private fun concat(vararg a: ShortArray) = ShortArray(a.sumOf { it.size }).also { out -> var o = 0; a.forEach { it.copyInto(out, o); o += it.size } }

    fun bubble() = play(tone(380f + Random.nextInt(200), 1100f, 90, 8f))
    fun jump() = play(tone(300f, 900f, 160, 4f))
    fun squeak() = play(concat(tone(900f, 1400f, 70, 3f, 0.35f), tone(1300f, 1700f, 90, 5f, 0.35f)))
    fun munch() = play(concat(tone(220f, 180f, 60, 9f), ShortArray(RATE / 30), tone(240f, 190f, 60, 9f)))
    fun fanfare() = play(concat(*listOf(523f, 659f, 784f, 1047f).map { tone(it, it, 140, 2.5f, 0.4f) }.toTypedArray()))
    fun goodMorning() = play(concat(*listOf(392f, 523f, 659f, 784f, 659f, 784f).map { tone(it, it, 180, 2f, 0.35f) }.toTypedArray()))

    /** Sonido relajante continuo: "lluvia", "olas" o "suave" (ruido marrón). Se para con [stopAmbient]. */
    fun ambient(kind: String, minutes: Int = 30) {
        stopAmbient()
        ambientName = kind
        ambientJob = scope.launch {
            val buf = ShortArray(RATE / 10)
            val t = runCatching {
                AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(buf.size * 4).build()
            }.getOrNull() ?: return@launch
            t.play()
            var brown = 0f; var lp = 0f; var n = 0L
            val end = System.currentTimeMillis() + minutes * 60_000L
            try {
                while (isActive && System.currentTimeMillis() < end) {
                    for (i in buf.indices) {
                        val white = Random.nextFloat() * 2 - 1
                        brown = (brown + white * 0.02f).coerceIn(-1f, 1f) * 0.998f
                        lp += (white - lp) * 0.25f
                        val v = when (kind) {
                            "lluvia" -> lp * 0.35f + (if (Random.nextInt(4000) == 0) 0.5f else 0f)
                            "olas" -> brown * 2.2f * (0.45f + 0.55f * sin(2 * PI * n / (RATE * 7.0)).toFloat().let { it * it })
                            else -> brown * 2.5f
                        }
                        buf[i] = (v.coerceIn(-1f, 1f) * volume * 0.6f * Short.MAX_VALUE).toInt().toShort(); n++
                    }
                    t.write(buf, 0, buf.size)
                }
            } finally { runCatching { t.stop(); t.release() }; if (ambientName == kind) ambientName = null }
        }
    }

    fun stopAmbient() { ambientJob?.cancel(); ambientJob = null; ambientName = null }
}
