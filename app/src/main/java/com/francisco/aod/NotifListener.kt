package com.francisco.aod

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Lee las notificaciones pendientes (solo para dibujar el ícono de cada app)
 * y la canción que está sonando. No guarda ni envía nada.
 */
class NotifListener : NotificationListenerService() {

    private var sessions: MediaSessionManager? = null
    private val controllerCallbacks = mutableMapOf<MediaController, MediaController.Callback>()

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> watch(list ?: emptyList()) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sessions = getSystemService(MediaSessionManager::class.java)
        try {
            val me = ComponentName(this, NotifListener::class.java)
            sessions?.addOnActiveSessionsChangedListener(sessionsListener, me)
            watch(sessions?.getActiveSessions(me) ?: emptyList())
        } catch (_: SecurityException) {
        }
        refreshIcons()
    }

    override fun onListenerDisconnected() {
        try { sessions?.removeOnActiveSessionsChangedListener(sessionsListener) } catch (_: Exception) {}
        unwatchAll()
        AodState.icons = emptyList()
        AodState.nowPlaying = null
        AodState.changed()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refreshIcons()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refreshIcons()

    private fun refreshIcons() {
        val list = try { activeNotifications ?: emptyArray() } catch (_: Exception) { emptyArray() }
        val seen = LinkedHashSet<String>()
        val drawables = mutableListOf<Drawable>()
        for (sbn in list.sortedByDescending { it.postTime }) {
            if (sbn.packageName == packageName) continue
            if (sbn.isOngoing) continue // música, descargas, servicios
            if (!seen.add(sbn.packageName)) continue
            val icon = sbn.notification.smallIcon ?: continue
            val d = try { icon.loadDrawable(this) } catch (_: Exception) { null } ?: continue
            d.mutate().setTint(0xFFD0D0D0.toInt())
            drawables.add(d)
            if (drawables.size >= 6) break
        }
        AodState.icons = drawables
        AodState.changed()
    }

    // ----------------------------------------------------------------- música

    private fun watch(list: List<MediaController>) {
        unwatchAll()
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: MediaMetadata?) = updateMusic()
                override fun onPlaybackStateChanged(state: PlaybackState?) = updateMusic()
            }
            c.registerCallback(cb)
            controllerCallbacks[c] = cb
        }
        updateMusic()
    }

    private fun unwatchAll() {
        controllerCallbacks.forEach { (c, cb) -> try { c.unregisterCallback(cb) } catch (_: Exception) {} }
        controllerCallbacks.clear()
    }

    private fun updateMusic() {
        val playing = controllerCallbacks.keys.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        }
        val meta = playing?.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
        AodState.nowPlaying = when {
            title.isNullOrBlank() -> null
            artist.isNullOrBlank() -> title
            else -> "$title · $artist"
        }
        AodState.changed()
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver, "enabled_notification_listeners"
            ) ?: return false
            val me = ComponentName(context, NotifListener::class.java)
            return flat.split(":").any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
