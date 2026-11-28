package dev.rahmanfaizur.dotline.notify

import android.app.Notification
import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.rahmanfaizur.dotline.DotlineApp

/**
 * Android's notification access, used for three things: dots on chosen app icons, the Now playing
 * tile, and Dotline's own notification panel. It works only after you allow it in Android's
 * settings. Notification text is read only while the panel is open and is never kept.
 */
class DotlineNotifications : NotificationListenerService() {
    private val hub get() = (application as DotlineApp).notifications
    private var sessions: MediaSessionManager? = null
    private var watched: MediaController? = null

    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { list -> pickSession(list) }
    private val mediaCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publishMedia()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publishMedia()
        override fun onSessionDestroyed() = pickSession(activeSessions())
    }

    override fun onListenerConnected() {
        instance = this
        hub._connected.value = true
        sessions = getSystemService(MediaSessionManager::class.java)
        runCatching { sessions?.addOnActiveSessionsChangedListener(sessionsChanged, component()) }
        refresh()
    }

    override fun onListenerDisconnected() {
        instance = null
        hub._connected.value = false
        runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionsChanged) }
        watched?.unregisterCallback(mediaCallback)
        watched = null
        hub.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) { refreshDots(); refreshPanel() }
    override fun onNotificationRemoved(sbn: StatusBarNotification) { refreshDots(); refreshPanel() }

    /** Reads what's in the shade for Dotline's panel, only while that panel is open. */
    fun refreshPanel() {
        if (!hub.panelOpen) { hub._items.value = emptyList(); return }
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        hub._items.value = list
            .filter { sbn ->
                val n = sbn.notification
                sbn.packageName != packageName &&
                    (n.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                    // Music and calls have their own places; downloads and the like aren't messages.
                    (n.flags and Notification.FLAG_ONGOING_EVENT) == 0
            }
            .map { sbn ->
                val e = sbn.notification.extras
                NotifItem(
                    key = sbn.key,
                    packageName = sbn.packageName,
                    title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    text = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(),
                    postTime = sbn.postTime,
                    open = sbn.notification.contentIntent,
                    clearable = sbn.isClearable,
                    autoCancel = (sbn.notification.flags and Notification.FLAG_AUTO_CANCEL) != 0,
                )
            }
            .filter { it.title.isNotBlank() || it.text.isNotBlank() }
            .sortedByDescending { it.postTime }
    }

    /** Clears one notification, like swiping it away in the shade. */
    fun dismiss(key: String) = runCatching { cancelNotification(key) }

    /** Clears everything that can be cleared, like "Clear all" in the shade. */
    fun dismissAll() = runCatching { cancelAllNotifications() }

    /** Re-reads everything; called when connected and when Dotline's switches change. */
    fun refresh() {
        refreshDots()
        pickSession(activeSessions())
    }

    private fun component() = ComponentName(this, DotlineNotifications::class.java)

    private fun activeSessions(): List<MediaController> =
        runCatching { sessions?.getActiveSessions(component()) }.getOrNull().orEmpty()

    private fun refreshDots() {
        if (!hub.wanted) { hub._active.value = emptySet(); return }
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        // Ongoing ones (music playing, downloads) aren't news, so they don't earn a dot.
        hub._active.value = list
            .filter { it.packageName != packageName && (it.notification.flags and Notification.FLAG_ONGOING_EVENT) == 0 }
            .mapTo(HashSet()) { it.packageName }
    }

    private fun pickSession(list: List<MediaController>?) {
        val pick = list.orEmpty().firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.orEmpty().firstOrNull()
        if (pick?.sessionToken != watched?.sessionToken) {
            watched?.unregisterCallback(mediaCallback)
            watched = pick
            pick?.registerCallback(mediaCallback)
        }
        publishMedia()
    }

    private fun publishMedia() {
        val c = watched
        val meta = c?.metadata
        if (!hub.wanted || c == null || meta == null) { hub.publish(null); return }
        val state = c.playbackState
        // Players name their like button differently ("Add to Liked Songs", "Favorite", "Heart").
        val like = state?.customActions?.firstOrNull { a ->
            val n = a.name.toString().lowercase()
            "like" in n || "favo" in n || "heart" in n || "save" in n
        }
        hub.publish(NowPlaying(
            packageName = c.packageName,
            title = meta.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(),
            artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
            art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART),
            playing = state?.state == PlaybackState.STATE_PLAYING,
            controller = c,
            durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0),
            positionMs = state?.position?.coerceAtLeast(0) ?: 0,
            positionAtMs = state?.lastPositionUpdateTime ?: 0,
            speed = state?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            likeAction = like?.action,
            liked = like?.name?.toString()?.lowercase()?.let { "remove" in it || "unlike" in it || "liked" in it } == true,
        ))
    }

    companion object {
        /** The running listener, if Android has bound it (only after the user allowed access). */
        @Volatile var instance: DotlineNotifications? = null
    }
}
