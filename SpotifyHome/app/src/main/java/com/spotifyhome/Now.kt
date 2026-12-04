package com.spotifyhome

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import org.json.JSONObject

/** Habilitado pelo usuário em "Acesso a notificações"; só serve para obter a sessão de mídia do Spotify. */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() {
        Now.attach(applicationContext)
    }

    override fun onListenerDisconnected() {
        Now.detach()
    }
}

/**
 * Estado "tocando agora". Fonte principal: sessão de mídia do app Spotify (funciona também no plano grátis).
 * Fallback: Web API /me/player/currently-playing (controles exigem Premium).
 */
object Now {
    const val SPOTIFY = "com.spotify.music"

    var title = ""
    var artist = ""
    var art: Bitmap? = null
    var artUrl: String? = null
    var duration = 0L
    var playing = false
    var controller: MediaController? = null
    var onChange: (() -> Unit)? = null

    private var pos = 0L
    private var posTime = 0L
    private var speed = 1f
    private var attached = false

    val has: Boolean get() = title.isNotEmpty()

    fun position(): Long {
        val p = if (playing) pos + ((SystemClock.elapsedRealtime() - posTime) * speed).toLong() else pos
        return if (duration > 0) p.coerceIn(0L, duration) else p.coerceAtLeast(0L)
    }

    fun hasAccess(ctx: Context): Boolean =
        Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            ?.contains(ctx.packageName) == true

    private fun notifyChange() {
        onChange?.invoke()
    }

    // ---------- sessão de mídia ----------
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            readMeta(metadata)
            notifyChange()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            readState(state)
            notifyChange()
        }

        override fun onSessionDestroyed() {
            controller = null
            clear()
            notifyChange()
            poll()
        }
    }

    fun ensure(ctx: Context) {
        if (controller == null && hasAccess(ctx)) attach(ctx)
    }

    fun attach(ctx: Context) {
        try {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val cn = ComponentName(ctx, MediaListener::class.java)
            if (attached) msm.removeOnActiveSessionsChangedListener(sessionsListener)
            msm.addOnActiveSessionsChangedListener(sessionsListener, cn)
            attached = true
            pick(msm.getActiveSessions(cn))
        } catch (e: SecurityException) {
            // acesso a notificações não concedido
        } catch (e: Exception) {
        }
    }

    fun detach() {
        controller?.unregisterCallback(callback)
        controller = null
        attached = false
    }

    private fun pick(list: List<MediaController>?) {
        val c = list?.firstOrNull { it.packageName == SPOTIFY }
        val old = controller
        if (c == null) {
            if (old != null) {
                old.unregisterCallback(callback)
                controller = null
                clear()
                notifyChange()
            }
            return
        }
        if (old != null && old.sessionToken == c.sessionToken) return
        old?.unregisterCallback(callback)
        controller = c
        c.registerCallback(callback, Api.main)
        readMeta(c.metadata)
        readState(c.playbackState)
        notifyChange()
    }

    private fun readMeta(m: MediaMetadata?) {
        if (m == null) return
        title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        duration = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
        art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        artUrl = null
    }

    private fun readState(s: PlaybackState?) {
        if (s == null) return
        playing = s.state == PlaybackState.STATE_PLAYING || s.state == PlaybackState.STATE_BUFFERING
        pos = s.position
        posTime = s.lastPositionUpdateTime.takeIf { it > 0 } ?: SystemClock.elapsedRealtime()
        speed = if (s.playbackSpeed > 0f) s.playbackSpeed else 1f
    }

    private fun clear() {
        title = ""
        artist = ""
        art = null
        artUrl = null
        duration = 0L
        playing = false
        pos = 0L
    }

    // ---------- fallback Web API ----------
    fun poll() {
        if (controller != null || !Store.loggedIn) return
        Api.currentlyPlaying { j -> if (controller == null) applyWeb(j) }
    }

    fun pollSoon() {
        Api.main.postDelayed({ poll() }, 800)
    }

    private fun applyWeb(j: JSONObject?) {
        val item = j?.optJSONObject("item")
        if (j == null || item == null) {
            if (has) {
                clear()
                notifyChange()
            }
            return
        }
        title = if (item.isNull("name")) "" else item.optString("name")
        artist = Api.parseNames(item)
        artUrl = Api.parseArtUrl(item)
        art = null
        duration = item.optLong("duration_ms")
        pos = j.optLong("progress_ms")
        posTime = SystemClock.elapsedRealtime()
        speed = 1f
        playing = j.optBoolean("is_playing")
        notifyChange()
    }

    // ---------- comandos ----------
    fun toggle() {
        val c = controller
        if (c != null) {
            if (playing) c.transportControls.pause() else c.transportControls.play()
        } else {
            Api.cmd("PUT", if (playing) "/me/player/pause" else "/me/player/play")
            pos = position()
            posTime = SystemClock.elapsedRealtime()
            playing = !playing
            notifyChange()
        }
    }

    fun next() {
        val c = controller
        if (c != null) c.transportControls.skipToNext() else Api.cmd("POST", "/me/player/next")
    }

    fun prev() {
        val c = controller
        if (c != null) c.transportControls.skipToPrevious() else Api.cmd("POST", "/me/player/previous")
    }

    fun seek(ms: Long) {
        val c = controller
        if (c != null) c.transportControls.seekTo(ms) else Api.cmd("PUT", "/me/player/seek?position_ms=$ms")
        pos = ms
        posTime = SystemClock.elapsedRealtime()
        notifyChange()
    }
}
