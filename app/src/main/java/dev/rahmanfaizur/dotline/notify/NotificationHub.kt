package dev.rahmanfaizur.dotline.notify

import android.app.PendingIntent
import android.graphics.Bitmap
import android.media.session.MediaController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What's playing, for the home tile. [controller] drives play/pause/skip/seek. */
class NowPlaying(
    val packageName: String,
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    /** Null only for the sample song in Settings' preview. */
    val controller: MediaController?,
    /** Song length in ms (0 if the player doesn't say). */
    val durationMs: Long = 0,
    /** Position in ms at [positionAtMs] (elapsedRealtime), advancing at [speed] while playing. */
    val positionMs: Long = 0,
    val positionAtMs: Long = 0,
    val speed: Float = 1f,
    /** The player's own "like" button, if it offers one (Spotify does). */
    val likeAction: String? = null,
    val liked: Boolean = false,
    /**
     * True when the app was closed: this is the last song it played (kept in memory only) or, with
     * an empty [title], the "Play something" card. Controls then wake the app with media keys.
     */
    val stopped: Boolean = false,
) {
    /** This song, paused and cut loose from its (gone) player. */
    fun asStopped() = NowPlaying(
        packageName, title, artist, art, playing = false, controller = null,
        durationMs = durationMs, positionMs = positionMs, positionAtMs = 0, speed = speed, stopped = true,
    )

    /** True for the "Play something" card (nothing played since the phone started). */
    val idle: Boolean get() = stopped && title.isEmpty()

    /** What the player shows as the song name. */
    val displayTitle: String get() = if (idle) "Play something" else title.ifBlank { "Playing" }

    companion object {
        fun idle(packageName: String) = NowPlaying(packageName, "", "Tap to start", null, playing = false, controller = null, stopped = true)
    }

    fun positionNow(nowElapsed: Long): Long {
        if (!playing || positionAtMs == 0L) return positionMs
        val p = positionMs + ((nowElapsed - positionAtMs) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/** One notification, as Dotline's panel shows it. Only ever held in memory while the panel is open. */
data class NotifItem(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postTime: Long,
    val open: PendingIntent?,
    val clearable: Boolean,
    /** Opening it removes it (most messages work this way). */
    val autoCancel: Boolean = false,
)

/**
 * What Dotline keeps from notifications: which apps have one right now, and the track that's
 * playing (and the last one). Notification text is read only while Dotline's own panel is open,
 * held in memory and dropped when it closes. Nothing is written to disk.
 */
class NotificationHub {
    internal val _active = MutableStateFlow<Set<String>>(emptySet())
    val active: StateFlow<Set<String>> = _active

    internal val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying

    internal val _lastPlayed = MutableStateFlow<NowPlaying?>(null)
    /** The last song seen, so home can keep it after the player is closed. In memory only: gone after a restart. */
    val lastPlayed: StateFlow<NowPlaying?> = _lastPlayed

    internal val _connected = MutableStateFlow(false)
    /** True while Android has Dotline's listener bound, i.e. the user has allowed access. */
    val connected: StateFlow<Boolean> = _connected

    /** Set by the app from Settings; when false the listener ignores everything. */
    @Volatile var wanted: Boolean = false

    internal val _items = MutableStateFlow<List<NotifItem>>(emptyList())
    /** Notifications for Dotline's panel; empty unless the panel is open. */
    val items: StateFlow<List<NotifItem>> = _items

    /** True only while Dotline's panel is on screen: the listener then reads notifications for it. */
    @Volatile var panelOpen: Boolean = false
        set(value) {
            field = value
            if (value) DotlineNotifications.instance?.refreshPanel() else _items.value = emptyList()
        }

    fun clear() {
        _active.value = emptySet()
        _nowPlaying.value = null
    }

    /** Called whenever the player changes; remembers real songs. */
    internal fun publish(np: NowPlaying?) {
        _nowPlaying.value = np
        if (np != null && np.title.isNotEmpty()) _lastPlayed.value = np
    }
}
