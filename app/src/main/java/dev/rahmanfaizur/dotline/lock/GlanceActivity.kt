package dev.rahmanfaizur.dotline.lock

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rahmanfaizur.dotline.DotlineApp
import dev.rahmanfaizur.dotline.data.ClockMode
import dev.rahmanfaizur.dotline.data.LauncherSettings
import dev.rahmanfaizur.dotline.ui.AppIcon
import dev.rahmanfaizur.dotline.ui.LocalIconLoader
import dev.rahmanfaizur.dotline.ui.common.Caption
import dev.rahmanfaizur.dotline.ui.common.DotBar
import dev.rahmanfaizur.dotline.ui.common.Gap
import dev.rahmanfaizur.dotline.ui.common.rememberMinuteTicker
import dev.rahmanfaizur.dotline.ui.theme.Dot
import dev.rahmanfaizur.dotline.ui.theme.LocalAccent
import dev.rahmanfaizur.dotline.ui.theme.LocalTextFont
import java.lang.ref.WeakReference
import java.util.Date

/**
 * Dotline's lock screen glance: the dot clock, date, battery, which apps have notifications and
 * what's playing, over the lock screen. Swipe up (or unlock) and the real lock screen is there;
 * this screen can't unlock anything.
 */
class GlanceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        open = WeakReference(this)
        val app = application as DotlineApp
        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle(LauncherSettings())
            val active by app.notifications.active.collectAsStateWithLifecycle()
            val playing by app.notifications.nowPlaying.collectAsStateWithLifecycle()
            val apps by app.apps.apps.collectAsStateWithLifecycle()
            val byPackage = remember(apps) { apps.associateBy { it.component.packageName } }
            val now by rememberMinuteTicker()
            val battery = remember(now) { registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
            val percent = battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: 0
            val charging = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val h24 = when (settings.clock) {
                ClockMode.H24 -> true
                ClockMode.H12 -> false
                ClockMode.System -> DateFormat.is24HourFormat(this)
            }
            var pull by remember { mutableFloatStateOf(0f) }
            CompositionLocalProvider(
                LocalAccent provides Dot.accent(settings.accent),
                LocalTextFont provides settings.textFont,
                LocalIconLoader provides app.icons,
            ) {
                val accent = LocalAccent.current
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Dot.Black)
                        .draggable(
                            rememberDraggableState { pull = (pull + it).coerceAtMost(0f) },
                            Orientation.Vertical,
                            onDragStopped = { if (pull < -180f) finish() else pull = 0f },
                        ),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationY = pull; alpha = 1f - (-pull / 900f).coerceIn(0f, 0.7f) }
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 28.dp, vertical = 24.dp),
                    ) {
                        Spacer(Modifier.weight(0.6f))
                        BasicText(DateFormat.format(if (h24) "HH:mm" else "h:mm", Date(now)).toString(), style = Dot.dots(84))
                        Gap(6.dp)
                        Caption(DateFormat.format("EEEE, d MMMM", Date(now)).toString(), color = accent)
                        Gap(28.dp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("$percent%", style = Dot.dots(24, Dot.battery(percent, charging)))
                            Gap(14.dp)
                            DotBar(filled = (percent + 5) / 10, lit = Dot.battery(percent, charging), charging = charging)
                        }
                        val withNotes = active.mapNotNull { byPackage[it] }.take(6)
                        if (withNotes.isNotEmpty()) {
                            Gap(22.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                withNotes.forEach { AppIcon(it, 30.dp) }
                                if (active.size > withNotes.size) Caption("+${active.size - withNotes.size}")
                            }
                        }
                        playing?.takeIf { it.title.isNotBlank() }?.let { np ->
                            Gap(22.dp)
                            Caption(if (np.playing) "Playing" else "Paused", color = Dot.Faint)
                            BasicText(
                                "${np.title} · ${np.artist}",
                                style = Dot.label.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Caption("Swipe up", color = Dot.Faint, modifier = Modifier.align(Alignment.CenterHorizontally))
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (open?.get() === this) open = null
        super.onDestroy()
    }

    companion object {
        private var open: WeakReference<GlanceActivity>? = null

        /** Closes the glance (the phone was unlocked). */
        fun closeAll() { open?.get()?.finish() }
    }
}
