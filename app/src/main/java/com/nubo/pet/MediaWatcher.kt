package com.nubo.pet

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService

/**
 * Servicio que sirve para que Android nos deje ver QUÉ se está reproduciendo (título del vídeo o
 * canción y la app). De las notificaciones solo mira de qué app vienen, para que Nubo se gire a
 * mirarlas si está paseando por la pantalla: no lee su contenido ni las guarda.
 * Se activa en Ajustes → Acceso a notificaciones → Nubo.
 */
class MediaListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?) {
        val n = sbn ?: return
        if (n.packageName == packageName || n.isOngoing) return
        OverlayService.onNotification?.invoke(n.packageName)
    }
}

data class NowPlaying(val pkg: String?, val app: String, val title: String?, val isVideo: Boolean)

object MediaWatcher {
    private val VIDEO_APPS = mapOf(
        "com.google.android.youtube" to "YouTube", "com.google.android.apps.youtube.kids" to "YouTube Kids",
        "com.netflix.mediaclient" to "Netflix", "com.amazon.avod.thirdpartyclient" to "Prime Video",
        "com.disney.disneyplus" to "Disney+", "com.hbo.hbonow" to "Max", "com.wbd.stream" to "Max",
        "com.zhiliaoapp.musically" to "TikTok", "com.ss.android.ugc.trill" to "TikTok", "tv.twitch.android.app" to "Twitch",
        "com.instagram.android" to "Instagram", "org.videolan.vlc" to "VLC", "com.mxtech.videoplayer.ad" to "MX Player",
        "com.crunchyroll.crunchyroid" to "Crunchyroll", "com.rtve.play" to "RTVE Play", "com.movistarplus.androidtv" to "Movistar+",
        "es.atresmedia.atresplayer" to "Atresplayer", "com.mitele.android" to "Mitele", "com.google.android.apps.photos" to "Fotos",
        "com.apple.atve.androidtv.appletv" to "Apple TV", "com.skyshowtime.skyshowtime" to "SkyShowtime", "com.filmin.filmin" to "Filmin",
    )
    private val MUSIC_APPS = mapOf("com.spotify.music" to "Spotify", "com.google.android.apps.youtube.music" to "YouTube Music",
        "com.amazon.mp3" to "Amazon Music", "deezer.android.app" to "Deezer", "com.apple.android.music" to "Apple Music")

    fun hasAccess(ctx: Context): Boolean =
        Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")?.contains(ctx.packageName) == true

    /** Lo que suena o se ve ahora mismo, o null si no se reproduce nada. */
    fun current(ctx: Context): NowPlaying? {
        if (hasAccess(ctx)) runCatching {
            val msm = ctx.getSystemService(MediaSessionManager::class.java)
            val sessions = msm.getActiveSessions(ComponentName(ctx, MediaListener::class.java))
            val c = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: return null
            val md = c.metadata
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            val pkg = c.packageName
            val isVideo = pkg in VIDEO_APPS || (pkg !in MUSIC_APPS && md?.getString(MediaMetadata.METADATA_KEY_ARTIST) == null)
            val app = VIDEO_APPS[pkg] ?: MUSIC_APPS[pkg] ?: runCatching {
                ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault("una app")
            return NowPlaying(pkg, app, title?.take(120), isVideo)
        }
        // Sin permiso solo sabemos que «algo suena», sin título
        val am = ctx.getSystemService(AudioManager::class.java)
        return if (am.isMusicActive) NowPlaying(null, "", null, isVideo = false) else null
    }

    /** Reacción según el tema del título. Devuelve (frase, ánimo). */
    fun react(np: NowPlaying, name: String): Pair<String, Mood> {
        val t = norm(np.title ?: "")
        val what = np.title?.let { "«${it.take(50)}»" } ?: "esto"
        fun has(vararg w: String) = w.any { t.contains(it) }
        return when {
            !np.isVideo && np.title != null -> listOf("🎵 ¡Me encanta $what! *mueve las branquias*", "🎶 ¡Temazo! ¿Bailamos?", "🎧 $what… ¡apuntado en mis favoritas!").random() to Mood.EXCITED
            has("terror", "miedo", "horror", "susto", "creepy", "paranormal", "fantasma", "zombie") -> "😱 ¡Uy, $what da miedo! Me escondo detrás de tu dedo…" to Mood.DIZZY
            has("gato", "cat", "perro", "dog", "animal", "ajolote", "axolotl", "pez", "pulpo") -> "😻 ¡Animalitos! ¡Me encanta $what!" to Mood.LOVE
            has("gol", "futbol", "football", "partido", "champions", "liga", "nba", "basket", "tenis", "f1", "formula") -> "⚽ ¡Vamos, vamos! ¡Que entre!" to Mood.EXCITED
            has("cancion", "music", "musica", "song", "concierto", "videoclip", "official video", "live") -> "💃 ¡Esto se baila! *baile de ajolote*" to Mood.EXCITED
            has("receta", "cocina", "recipe", "cooking", "comida", "food") -> "🤤 ¡Qué hambre me está entrando con $what!" to Mood.HUNGRY
            has("minecraft", "fortnite", "gameplay", "gaming", "juego", "lol", "league", "valorant", "pokemon") -> "🎮 ¡Partidita! ¿Me enseñas a jugar luego?" to Mood.EXCITED
            has("ciencia", "science", "espacio", "space", "nasa", "planeta", "documental", "historia", "explica", "como funciona", "tutorial", "aprende") ->
                "🤓 ¡Ooh, $what! ¡Luego me cuentas lo que aprendas, que yo también quiero saberlo!" to Mood.CURIOUS
            has("risa", "humor", "comedia", "funny", "broma", "meme", "fails") -> "😂 ¡Jajaja! ¡Me parto las branquias!" to Mood.EXCITED
            has("triste", "sad", "llorar", "emotivo") -> "🥺 Ay… esto es emotivo. Te hago compañía." to Mood.SAD
            np.title != null -> listOf("🍿 ¡$what en ${np.app}! Me siento aquí a verlo contigo.", "👀 Mmm… $what. ¡Tiene buena pinta!",
                "🍿 Ñam, palomitas. ¿De qué va $what?").random() to Mood.CURIOUS
            np.isVideo -> "🍿 ¡Hora de vídeo en ${np.app}! Me pongo cómodo…" to Mood.CURIOUS
            else -> "🎵 Algo suena… ¡qué ritmo!" to Mood.HAPPY
        }
    }

    /** Comentarios de vez en cuando mientras se sigue viendo (con mucha calma para no molestar). */
    fun idleLine(np: NowPlaying): String = if (np.isVideo)
        listOf("🍿 *ñam*", "😮 ¿Y ahora qué pasará?", "👀", "¡Qué interesante!", "🍿 ¿Me pasas palomitas?", "🤫 Shhh, que estoy viendo…").random()
    else listOf("🎶 la-la-lá…", "*mueve la cola al ritmo*", "🎵").random()
}
