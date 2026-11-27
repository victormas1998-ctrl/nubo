package com.nubo.pet

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

/**
 * Autonomía SIN servicio permanente: el programador de tareas de Android despierta a Nubo cada ~30 min
 * aunque la app esté cerrada. Nubo decide qué hacer (o nada) y se vuelve a dormir enseguida:
 *  - avisos: buenos días a tu hora, «te echo de menos», tu cumpleaños, no perder la racha;
 *  - visitas por sorpresa a tu pantalla, en las horas en que ha aprendido que sueles estar con el móvil.
 * Respeta siempre tu sueño y el modo «No molestar».
 */
class NuboJob : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            runCatching { think(applicationContext) }
            NuboWidget.refresh(applicationContext)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters?) = false

    companion object {
        private const val JOB_ID = 4711

        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (js.allPendingJobs.any { it.id == JOB_ID }) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, NuboJob::class.java))
                .setPeriodic(30 * 60_000L, 10 * 60_000L)
                .setPersisted(true)                 // sobrevive a reinicios
                .build()
            runCatching { js.schedule(job) }
        }

        fun prefs(ctx: Context) = ctx.getSharedPreferences("autonomy", Context.MODE_PRIVATE)

        /** La «cabeza» de Nubo cuando la app está cerrada. */
        fun think(ctx: Context) {
            val mem = Memory(File(ctx.filesDir, "nubo.json")).apply { load() }
            weeklyBackup(ctx)
            val p = prefs(ctx)
            val name = mem.look.name
            val now = System.currentTimeMillis()
            val today = LocalDate.now()
            val t = LocalTime.now(); val minute = t.hour * 60 + t.minute
            val inBed = if (mem.bedMin > mem.wakeMin) minute >= mem.bedMin || minute < mem.wakeMin else minute in mem.bedMin until mem.wakeMin
            val dnd = runCatching { ctx.getSystemService(NotificationManager::class.java).currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL }.getOrDefault(false)
            val quiet = (mem.sleepOn && inBed) || dnd
            val notes = p.getBoolean("notes", true)
            fun once(key: String, period: String): Boolean { // true si aún no se ha hecho en este periodo
                if (p.getString(key, "") == period) return false
                p.edit().putString(key, period).apply(); return true
            }
            val who = mem.userName?.let { ", $it" } ?: ""
            fun note(title: String, text: String) { Tools.notify(ctx, title, text); logAction(ctx, "Te avisó: $title") }
            val vacation = p.getBoolean("vacation", false)   // modo vacaciones: solo cumpleaños

            if (notes && !dnd) {
                // 🎂 cumpleaños
                if (mem.count("bdayMonth") == today.monthValue && mem.count("bdayDay") == today.dayOfMonth && !inBed && once("bday", "${today.year}"))
                    note("🎂 ¡¡Feliz cumpleaños$who!!", "$name te ha preparado una fiesta de burbujas 🫧🎉 ¡Entra a verla!")
                // 🎂 fechas importantes de otras personas
                mem.dates.filter { it.value.first == today.monthValue && it.value.second == today.dayOfMonth }.keys.forEach { k ->
                    if (!inBed && minute >= 9 * 60 && once("date-$k", "${today.year}"))
                        note("🎂 ¡Hoy es el $k!", "$name te lo recuerda: ¿le escribes o le llamas? 💌")
                }
                if (!vacation) {
                // ☀️ rutina de mañana (hasta 90 min después de tu hora de levantarte): saludo + resumen del día
                val weekend = today.dayOfWeek.value >= 6
                val wake = mem.wakeMin + if (weekend) 60 else 0   // los fines de semana, más tarde
                if (mem.sleepOn && minute in wake until wake + 90 && once("morning", today.toString())) {
                    val plan = buildList {
                        if (mem.todos.isNotEmpty()) add("📋 ${mem.todos.size} tarea${if (mem.todos.size == 1) "" else "s"} pendiente${if (mem.todos.size == 1) "" else "s"}")
                        if (mem.shopping.isNotEmpty()) add("🛒 ${mem.shopping.size} cosas en la compra")
                        mem.dates.filter { it.value.first == today.monthValue && it.value.second == today.dayOfMonth }.keys.forEach { add("🎂 hoy es el $it") }
                        mem.habits.keys.firstOrNull()?.let { add("🌱 no olvides: $it") }
                        mem.lists["horario"].orEmpty().filter { it.startsWith("${today.dayOfWeek.value}|") }.forEach { add("🗓️ ${it.substringAfter('|')}") }
                        mem.list("prestado").filter { e -> today.toEpochDay() - (e.split('|').getOrNull(2)?.toLongOrNull() ?: today.toEpochDay()) >= 14 }.take(1)
                            .forEach { add("🤝 ${it.split('|').getOrNull(1)} aún tiene tu ${it.substringBefore('|')}") }
                    }
                    val hello = listOf("$name se ha despertado con ganas de aprender algo nuevo 🤓", "$name ha soñado con gusanitos 🪱 ¿Y tú?", "¡Hoy va a ser un gran día! $name te espera 🦎").random()
                    note("☀️ ¡Buenos días$who!", if (plan.isEmpty()) hello else hello + "\nHoy: " + plan.joinToString(" · "))
                }
                // 🌙 rutina de noche: media hora antes de dormir
                val beforeBed = (mem.bedMin - 30 + 1440) % 1440
                if (mem.sleepOn && minute in beforeBed until beforeBed + 30 && once("night", today.toString()))
                    note("🌙 Casi es hora de dormir", "¿Qué tal ha ido el día? Cuéntaselo a $name: «hoy me siento…» o «hoy agradezco…» 💛 Y antes de dormir, tres respiraciones lentas 😮‍💨")
                // 📋 tareas pendientes a media tarde
                if (!quiet && mem.todos.isNotEmpty() && minute in 17 * 60 until 19 * 60 && once("todos", today.toString()))
                    note("📋 Te quedan ${mem.todos.size} tarea${if (mem.todos.size == 1) "" else "s"}", "La primera: «${mem.todos.first()}». ¡Tú puedes! 💪")
                // 🔋 batería baja
                val bat = ctx.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = bat?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val charging = (bat?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                if (!quiet && level in 1..15 && !charging && once("battery", today.toString()))
                    note("🔋 ¡Batería al $level %!", "$name se está quedando sin fuerzas… ¿enchufamos el móvil? 🔌")
                // 📊 resumen semanal: domingos por la tarde
                if (!quiet && today.dayOfWeek == java.time.DayOfWeek.SUNDAY && minute in 19 * 60 until 21 * 60 && once("weekly", today.toString()))
                    note("📊 Tu semana con $name", "Racha de ${mem.streak} días 🔥 · ${mem.count("todoDone")} tareas hechas en total. Pregúntale «resumen de mi semana» 🦎")
                // 💧 beber agua cada 2 horas (si lo pediste)
                if (!quiet && mem.count("water") == 1 && t.hour in 10..20 && once("water", "$today-${t.hour / 2}"))
                    note("💧 ¡Hora de beber agua!", "$name ya ha bebido (vive en el agua, es trampa). Ahora tú 🥤")
                // 🔁 recordatorios diarios que le pediste
                mem.lists["diario"].orEmpty().forEach { e ->
                    val hm = e.substringBefore('|').split(':'); val at = (hm.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (hm.getOrNull(1)?.toIntOrNull() ?: 0)
                    if (minute in at until at + 40 && once("daily-$e", today.toString())) note("🔁 $name te recuerda", e.substringAfter('|'))
                }
                // 😂 chiste diario (si lo pediste)
                if (!quiet && mem.count("dailyJoke") == 1 && minute in 13 * 60 until 15 * 60 && once("joke", today.toString()))
                    note("😂 El chiste del día de $name", listOf("¿Qué le dice un pez a otro? Nada, nada 🐟", "¿Qué hace una abeja en el gimnasio? ¡Zumba! 🐝",
                        "¿Por qué el libro de mates está triste? Porque tiene muchos problemas 📘", "¿Qué le dice una iguana a su hermana gemela? Somos iguanitas 🦎",
                        "¿Qué hace un ajolote en una fiesta? ¡Regenera el ambiente! 🦎🎉", "¿Cuál es el café más peligroso? El ex-preso ☕",
                        "¿Qué le dijo el pato a la pata? Vamos a empatarnos 🦆").random())
                // 🧍 pausa activa: si llevas casi toda la última hora con el móvil
                if (!quiet && Explorer.hasUsageAccess(ctx) && once("pause", "$today-${t.hour / 2}")) {
                    val usm = ctx.getSystemService(android.app.usage.UsageStatsManager::class.java)
                    val used = runCatching { usm.queryAndAggregateUsageStats(now - 3_600_000L, now).values.sumOf { it.totalTimeInForeground } }.getOrDefault(0L)
                    if (used > 50 * 60_000L) note("🧍 ¡Pausa activa!", "Llevas casi una hora con el móvil. Levántate, estira y mira por la ventana un minuto. $name te espera 🦎")
                    else p.edit().remove("pause").apply()
                }
                // 🥱 se aburre (más de 8 h sin verte, una vez al día)
                if (!quiet && now - mem.lastSeen in 8 * 3_600_000L..24 * 3_600_000L && minute in 12 * 60 until 20 * 60 && once("bored", today.toString()))
                    note("🥱 $name se aburre…", listOf("¿Jugamos al ahorcado?", "Tengo un trabalenguas nuevo para ti 😝", "¿Me cuentas algo?").random())
                // 🥺 te echa de menos
                if (!quiet && now - mem.lastSeen > 24 * 3_600_000L && once("miss", today.toString()))
                    note("🥺 $name te echa de menos", "Hace un día que no hablamos… ¿Me cuentas algo?")
                // 🔥 no perder la racha
                if (!quiet && mem.streak >= 2 && mem.lastDay == today.toEpochDay() - 1 && minute in (if (weekend) 17 else 19) * 60..21 * 60 + 30 && once("streak", today.toString()))
                    note("🔥 ¡Racha de ${mem.streak} días!", "Pasa a saludar a $name para no perderla 🦎")
                // 🤞 lo que le contaste
                mem.followUps.firstOrNull { it.second <= today.toEpochDay() }?.let { f ->
                    if (!quiet && minute in 17 * 60..21 * 60 && once("follow-${f.first}", today.toString()))
                        note("🤞 $name se acuerda de ti", "¿Qué tal fue tu ${f.first}? ¡Cuéntamelo!")
                }
                } // fin de «no vacaciones»
            }

            // 🦎 visita por sorpresa a tu pantalla
            if (!quiet && !vacation && p.getBoolean("visits", true) && Settings.canDrawOverlays(ctx)) {
                val active = p.getString("activeHours", "").orEmpty().split(",").mapNotNull { it.toIntOrNull() }.toSet()
                val goodHour = if (active.size >= 3) t.hour in active else t.hour in 10..21
                val lastVisit = p.getLong("lastVisit", 0)
                // «está paseando» solo si además dio señales de vida hace poco (si Android lo cerró, el ajuste se queda mal)
                val op = OverlayService.prefs(ctx)
                val overlayRunning = !op.getBoolean("stopped", true) && now - op.getLong("alive", 0L) < 3 * 60_000L
                val freq = p.getInt("visitMin", 90)
                // no vuelve los días de la semana en que le mandaste a casa nada más llegar (2 veces o más)
                val noDay = OverlayService.prefs(ctx).getInt("visitNo-${today.dayOfWeek.value}", 0) >= 2
                if (goodHour && !noDay && !overlayRunning && now - lastVisit > freq * 60_000L && Random.nextFloat() < 0.6f && Explorer.onHomeScreen(ctx) != false) {
                    p.edit().putLong("lastVisit", now).apply()
                    logAction(ctx, "Te hizo una visita por sorpresa 🦎")
                    startVisit(ctx)
                }
            }
        }

        /** Copia de seguridad automática semanal (se guardan las 4 últimas, dentro del móvil). */
        fun weeklyBackup(ctx: Context) = runCatching {
            val src = File(ctx.filesDir, "nubo.json"); if (!src.exists()) return@runCatching
            val dir = File(ctx.filesDir, "copias").apply { mkdirs() }
            val week = LocalDate.now().toEpochDay() / 7
            val dst = File(dir, "nubo-semana-$week.json")
            if (!dst.exists()) { src.copyTo(dst); dir.listFiles()?.sortedBy { it.name }?.dropLast(4)?.forEach { it.delete() } }
        }

        /** Para el panel «¿qué ha hecho por su cuenta?». */
        fun logAction(ctx: Context, text: String) = prefs(ctx).edit().putString("lastAction", text).putLong("lastActionAt", System.currentTimeMillis()).apply()

        /**
         * Lanza una visita: Android 15 solo deja arrancar el paseo en segundo plano si la app ya tiene algo
         * visible en pantalla, así que se pone un punto invisible de 1 px un instante.
         */
        fun startVisit(ctx: Context) {
            val wm = ctx.getSystemService(WindowManager::class.java)
            val dot = View(ctx)
            val lp = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT)
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            main.post {
                runCatching { wm.addView(dot, lp) }
                runCatching {
                    OverlayService.prefs(ctx).edit().putBoolean("stopped", false).apply()
                    ctx.startForegroundService(Intent(ctx, OverlayService::class.java).setAction(OverlayService.ACTION_VISIT))
                }.onFailure {
                    OverlayService.prefs(ctx).edit().putBoolean("stopped", true).apply()
                    Tools.notify(ctx, "🦎 ¡Nubo quiere salir a jugar!", "Toca para abrir la app y saludarle")
                }
                main.postDelayed({ runCatching { wm.removeView(dot) } }, 3000)
            }
        }
    }
}

/** Al reiniciar el móvil, Nubo vuelve a programarse solo. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) NuboJob.schedule(ctx)
    }
}
