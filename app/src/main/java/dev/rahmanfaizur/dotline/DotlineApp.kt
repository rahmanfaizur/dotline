package dev.rahmanfaizur.dotline

import android.app.Application
import dev.rahmanfaizur.dotline.data.AppRepository
import dev.rahmanfaizur.dotline.data.IconLoader
import dev.rahmanfaizur.dotline.data.SettingsStore
import dev.rahmanfaizur.dotline.data.Shortcuts
import dev.rahmanfaizur.dotline.data.Features
import dev.rahmanfaizur.dotline.data.AudioOutput
import dev.rahmanfaizur.dotline.data.SystemInfo
import dev.rahmanfaizur.dotline.data.Wallpapers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import dev.rahmanfaizur.dotline.notify.DotlineNotifications
import dev.rahmanfaizur.dotline.notify.NotificationHub
import dev.rahmanfaizur.dotline.notify.NowPlaying
import dev.rahmanfaizur.dotline.notify.PlayerCard
import android.app.PendingIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import androidx.compose.ui.graphics.toArgb
import dev.rahmanfaizur.dotline.ui.theme.Dot
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

private const val SPOTIFY = "com.spotify.music"

/** Holds the long-lived pieces so they survive the activity being recreated. */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class DotlineApp : Application() {
    /** The full screen size in pixels, the way a wallpaper is shown. */
    private fun screenSize(): Pair<Int, Int> {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
            return b.width() to b.height()
        }
        val m = resources.displayMetrics
        return m.widthPixels to m.heightPixels
    }

    private fun cardFor(np: NowPlaying, output: String): PlayerCard.Content {
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(np.packageName, 0)).toString()
        }.getOrDefault("Music")
        val open = np.controller?.sessionActivity ?: packageManager.getLaunchIntentForPackage(np.packageName)?.let {
            PendingIntent.getActivity(this, 8, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return PlayerCard.Content(np.packageName, label, np.title, np.artist, np.art, np.playing, output, open)
    }

    val appScope = MainScope()

    lateinit var apps: AppRepository
        private set
    lateinit var icons: IconLoader
        private set
    lateinit var settings: SettingsStore
        private set
    lateinit var system: SystemInfo
        private set
    lateinit var wallpapers: Wallpapers
        private set
    lateinit var shortcuts: Shortcuts
        private set
    lateinit var features: Features
        private set
    val notifications = NotificationHub()
    lateinit var audio: AudioOutput
        private set
    /** Screen time, steps and the flashlight for the page right of home. */
    val wellbeing by lazy { dev.rahmanfaizur.dotline.data.Wellbeing(this) }
    lateinit var playerCard: PlayerCard
        private set

    override fun onCreate() {
        super.onCreate()
        apps = AppRepository(this, appScope).also { it.start() }
        icons = IconLoader(this)
        settings = SettingsStore(this)
        system = SystemInfo(this)
        wallpapers = Wallpapers(this)
        shortcuts = Shortcuts(this)
        features = Features(this)
        audio = AudioOutput(this)
        playerCard = PlayerCard(this)
        // The lock screen glance service and the live lock wallpaper follow their switches.
        appScope.launch {
            settings.settings.map { it.glance }.distinctUntilChanged().collect { dev.rahmanfaizur.dotline.lock.GlanceService.sync(this@DotlineApp, it) }
        }
        appScope.launch {
            settings.settings.map { it.liveLockWallpaper }.distinctUntilChanged().collect { dev.rahmanfaizur.dotline.lock.LiveLockWallpaper.sync(this@DotlineApp, it) }
        }
        // Icons follow the chosen icon pack (read once per change).
        appScope.launch {
            settings.settings.map { it.iconPack }.distinctUntilChanged().collect { icons.usePack(it) }
        }
        // The listener only works while Dots or Now playing is switched on.
        appScope.launch {
            settings.settings.map { it.notificationDots || it.nowPlaying }.distinctUntilChanged().collect { on ->
                notifications.wanted = on
                if (on) DotlineNotifications.instance?.refresh() else notifications.clear()
            }
        }
        // Keep the phone's own wallpaper the same as Dotline's (shows behind Recents and app animations).
        appScope.launch {
            settings.settings
                // Only after a wallpaper was picked in Dotline, so a fresh install never replaces yours.
                .map { Triple(it.phoneWallpaper && it.wallpaperChosen, it.wallpaper, it.accent) }
                .distinctUntilChanged()
                .combine(wallpapers.photoVersion) { s, _ -> s }
                .debounce(800)
                .collectLatest { (on, kind, accent) ->
                    if (!on) return@collectLatest
                    val (w, h) = screenSize()
                    wallpapers.setPhoneWallpaper(kind, Dot.accent(accent).toArgb(), w, h)
                }
        }
        // The optional player card: follows the song while switched on, gone the moment it's off.
        appScope.launch {
            settings.settings
                .map { if (it.nowPlaying && it.playerCard) it.spotifyOnly else null }
                .distinctUntilChanged()
                .flatMapLatest { spotifyOnly ->
                    if (spotifyOnly == null) flowOf(null)
                    else combine(notifications.nowPlaying, audio.names()) { np, output ->
                        np?.takeIf { !spotifyOnly || it.packageName == SPOTIFY }?.let { cardFor(it, output) }
                    }
                }
                .distinctUntilChanged()
                .collectLatest { card ->
                    if (card == null) playerCard.hide()
                    else withContext(Dispatchers.Default) { playerCard.show(card) }
                }
        }
    }
}
