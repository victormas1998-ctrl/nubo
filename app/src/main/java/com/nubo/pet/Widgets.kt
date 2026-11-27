package com.nubo.pet

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.View
import android.view.WindowManager
import android.widget.RemoteViews
import java.io.File

/** Widget de la pantalla de inicio: cara, nombre, nivel y cómo está. Tocarlo abre la app. */
class NuboWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { refresh(ctx) }

    companion object {
        fun refresh(ctx: Context) = runCatching {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, NuboWidget::class.java))
            if (ids.isEmpty()) return@runCatching
            val mem = Memory(File(ctx.filesDir, "nubo.json")).apply { load() }
            val face = when {
                mem.sleepUntil > System.currentTimeMillis() -> "😴"
                mem.energy < 25 -> "🥺"
                mem.happiness > 75 -> "🥰"
                else -> "🦎"
            }
            val need = when {
                mem.energy < 25 -> "Tiene hambre 🍪"
                mem.happiness < 30 -> "Quiere mimos 💖"
                mem.todos.isNotEmpty() -> "📋 ${mem.todos.size} tarea${if (mem.todos.size == 1) "" else "s"}"
                else -> "⚡${mem.energy.toInt()} · 💖${mem.happiness.toInt()}"
            }
            val v = RemoteViews(ctx.packageName, R.layout.nubo_widget)
            v.setTextViewText(R.id.widget_face, face)
            v.setTextViewText(R.id.widget_name, "${mem.look.name} · Nv ${levelFor(mem.xp)}")
            v.setTextViewText(R.id.widget_info, need + if (mem.streak >= 2) "\n🔥 ${mem.streak} días" else "")
            v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(ctx, 9, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            mgr.updateAppWidget(ids, v)
        }
    }
}

/** Mosaico de ajustes rápidos: sacar a Nubo a pasear o guardarlo con un toque. */
class NuboTile : TileService() {
    override fun onStartListening() { super.onStartListening(); update() }

    private fun running(): Boolean {
        val p = OverlayService.prefs(this)
        return !p.getBoolean("stopped", true) && System.currentTimeMillis() - p.getLong("alive", 0L) < 3 * 60_000L
    }

    private fun update() = runCatching {
        val t = qsTile ?: return@runCatching
        t.state = if (running()) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Nubo"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (running()) "Paseando" else "En casa"
        t.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (running()) {
            OverlayService.prefs(this).edit().putBoolean("stopped", true).apply()
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
        } else if (Settings.canDrawOverlays(this)) {
            startWalk(this)
        } else {
            val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
                else @Suppress("DEPRECATION") startActivityAndCollapse(i)
            }
        }
        qsTile?.let { it.state = if (running()) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE; it.updateTile() }
    }

    companion object {
        /** Arranca el paseo normal (con el truco del punto de 1 px para Android 14+). */
        fun startWalk(ctx: Context) {
            val wm = ctx.getSystemService(WindowManager::class.java)
            val dot = View(ctx)
            val lp = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT)
            runCatching { wm.addView(dot, lp) }
            runCatching {
                OverlayService.prefs(ctx).edit().putBoolean("stopped", false).apply()
                ctx.startForegroundService(Intent(ctx, OverlayService::class.java))
            }
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { wm.removeView(dot) } }, 3000)
        }
    }
}
