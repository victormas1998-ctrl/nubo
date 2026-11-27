package com.nubo.pet

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Reacciones en tiempo real: inclinación (los ojos te siguen), agitar (se marea),
 * luz ambiente (se duerme a oscuras) y brújula (solo con el mapa abierto, para ahorrar batería).
 * Solo está activo con la app en primer plano.
 */
class SensorHub(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(SensorManager::class.java)
    private val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val light = sm?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val rot = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val stepS = sm?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
    private val prox = sm?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    /** Pasos totales desde que se encendió el móvil (-1 = sin sensor o sin permiso). */
    var stepTotal by mutableStateOf(-1L); private set
    /** Algo tapa el sensor de proximidad (el móvil en el bolsillo o la mano encima). */
    var covered by mutableStateOf(false); private set
    /** Móvil boca abajo sobre la mesa (para callarse). */
    @Volatile var faceDown = false; private set

    val tiltX = mutableFloatStateOf(0f)   // -1..1
    val tiltY = mutableFloatStateOf(0f)
    var dark by mutableStateOf(false); private set
    val heading = mutableFloatStateOf(0f)  // grados respecto al norte
    val hasCompass get() = rot != null
    val shakes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var running = false
    private var compass = false
    private var lastShake = 0L
    private val rm = FloatArray(9)
    private val ori = FloatArray(3)

    fun start() {
        if (running || sm == null) return
        running = true
        accel?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        light?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        if (compass) rot?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        prox?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        registerSteps()
    }

    fun registerSteps() {
        if (!running || stepS == null) return
        // el contador de pasos lo hace un chip de bajo consumo; con lote de 10 s apenas gasta
        runCatching { sm?.registerListener(this, stepS, SensorManager.SENSOR_DELAY_NORMAL, 10_000_000) }
    }

    fun stop() { sm?.unregisterListener(this); running = false }

    fun setCompass(on: Boolean) {
        if (compass == on) return
        compass = on
        if (!running || rot == null) return
        if (on) sm?.registerListener(this, rot, SensorManager.SENSOR_DELAY_UI) else sm?.unregisterListener(this, rot)
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                val tx = (-x / 6f).coerceIn(-1f, 1f)
                val ty = ((y - 7f) / -6f).coerceIn(-1f, 1f)
                tiltX.floatValue += (tx - tiltX.floatValue) * 0.2f
                tiltY.floatValue += (ty - tiltY.floatValue) * 0.2f
                faceDown = z < -8.5f && abs(x) < 2.5f && abs(y) < 2.5f
                val g = sqrt(x * x + y * y + z * z)
                val now = SystemClock.elapsedRealtime()
                if (g > 24f && now - lastShake > 1500) { lastShake = now; shakes.tryEmit(Unit) }
            }
            Sensor.TYPE_LIGHT -> {
                val lux = e.values[0]
                if (!dark && lux < 3f) dark = true else if (dark && lux > 12f) dark = false
            }
            Sensor.TYPE_STEP_COUNTER -> stepTotal = e.values[0].toLong()
            Sensor.TYPE_PROXIMITY -> covered = e.values[0] < (e.sensor.maximumRange.coerceAtMost(5f)) * 0.5f
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(rm, e.values)
                SensorManager.getOrientation(rm, ori)
                val deg = ((Math.toDegrees(ori[0].toDouble()) + 360) % 360).toFloat()
                var diff = deg - heading.floatValue
                if (diff > 180) diff -= 360f; if (diff < -180) diff += 360f
                heading.floatValue = (heading.floatValue + diff * 0.25f + 360f) % 360f
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

/** GPS con frecuencia adaptativa: lento en el chat, rápido en el mapa. El GPS funciona sin datos móviles. */
class LocationTracker(private val ctx: Context) : LocationListener {
    private val lm = ctx.getSystemService(LocationManager::class.java)
    var current by mutableStateOf<Location?>(null); private set
    var onUpdate: ((Location) -> Unit)? = null

    fun hasPermission() =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start(fast: Boolean) {
        if (lm == null || !hasPermission()) return
        lm.removeUpdates(this)
        val interval = if (fast) 1500L else 20_000L
        val dist = if (fast) 2f else 20f
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (runCatching { lm.isProviderEnabled(p) }.getOrDefault(false)) {
                runCatching { lm.requestLocationUpdates(p, interval, dist, this, Looper.getMainLooper()) }
                if (current == null) runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { current = it }
            }
        }
    }

    fun stop() { lm?.removeUpdates(this) }

    override fun onLocationChanged(l: Location) {
        val c = current
        // ignora lecturas de red muy imprecisas si ya tenemos GPS bueno y reciente
        if (c != null && l.accuracy > c.accuracy * 3 && l.time - c.time < 20_000) return
        current = l
        onUpdate?.invoke(l)
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
}
