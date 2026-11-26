package com.nubo.pet

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process

/**
 * Modo explorador: Nubo abre por su cuenta, de vez en cuando, alguna de las apps que TÚ has elegido.
 * Para no interrumpirte, solo lo hace si estás en la pantalla de inicio (lo sabe con el permiso «Acceso a uso»).
 */
object Explorer {
    data class AppInfo(val pkg: String, val label: String)

    fun launcherApps(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != ctx.packageName }.distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }

    fun hasUsageAccess(ctx: Context): Boolean = runCatching {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun homePackages(ctx: Context): Set<String> =
        ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet()

    /** true si ahora mismo estás en la pantalla de inicio; null si no lo podemos saber (sin permiso). */
    fun onHomeScreen(ctx: Context): Boolean? {
        if (!hasUsageAccess(ctx)) return null
        return runCatching {
            val usm = ctx.getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val ev = usm.queryEvents(now - 10 * 60_000, now); val e = UsageEvents.Event()
            var last: String? = null
            while (ev.hasNextEvent()) { ev.getNextEvent(e); if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = e.packageName }
            last == null || last in homePackages(ctx)
        }.getOrNull()
    }

    fun open(ctx: Context, pkg: String): Boolean = runCatching {
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    fun label(ctx: Context, pkg: String): String = runCatching {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("esa app")

    /** Comentario de Nubo según la app. */
    fun comment(pkg: String, label: String): String {
        val t = norm("$pkg $label")
        fun has(vararg w: String) = w.any { t.contains(it) }
        return when {
            has("calcul") -> "🧮 ¡Cuántos números! ¿Cuánto es 2 + 2? …¡4! Soy un genio."
            has("clock", "reloj", "alarm") -> "⏰ Tic-tac, tic-tac… ¡Qué bien medido está el tiempo aquí!"
            has("weather", "tiempo", "clima") -> "☁️ Mmm… ¿lloverá hoy? A los ajolotes nos encanta el agua."
            has("camera", "camara") -> "📸 ¡Patata! (Tranquilo, no hago fotos, solo miraba)"
            has("calendar", "calendario") -> "📅 ¡Cuántos días! ¿Hay algún cumpleaños pronto?"
            has("map", "mapa") -> "🗺️ ¿A dónde vamos de excursión? ¡Yo llevo la mochila!"
            has("music", "spotify", "musica") -> "🎶 ¡Pon algo y bailamos!"
            has("gallery", "photo", "foto", "galeria") -> "🖼️ ¡Qué recuerdos más bonitos!"
            has("note", "nota", "keep") -> "📝 ¿Me dejas escribir algo? «Nubo estuvo aquí» 😆"
            has("game", "juego") -> "🎮 ¡Una partidita! ¿Juegas conmigo?"
            else -> listOf("👀 ¡Curioseando en $label!", "🤔 Interesante… ¿para qué sirve $label?", "✨ ¡Ooh, $label! Qué colores más bonitos.").random()
        }
    }
}
