package com.nubo.pet

import android.app.Application
import android.os.Build
import java.io.File

/**
 * Se crea antes que todo lo demás (también cuando Nubo sale de visita con la app cerrada):
 * si algo falla en cualquier parte, se guarda el informe para enseñarlo al abrir la app.
 */
class NuboApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val crashFile = File(filesDir, "crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                File(filesDir, "ultimo_fallo.txt").writeText(e.stackTraceToString().take(6000))
                crashFile.writeText("Nubo ${BuildConfigLite.version(this)} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL} · hilo ${t.name}\n\n" +
                    e.stackTraceToString().take(6000))
            }
            previous?.uncaughtException(t, e)
        }
    }
}
