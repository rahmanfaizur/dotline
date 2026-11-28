package dev.rahmanfaizur.dotline.lock

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.BatteryManager
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.graphics.toArgb
import dev.rahmanfaizur.dotline.DotlineApp
import dev.rahmanfaizur.dotline.R
import dev.rahmanfaizur.dotline.ui.theme.Dot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Date

/**
 * The live dot lock wallpaper (Settings → Lock screen): the Look wallpaper with today's date,
 * battery and steps drawn on in dots, redrawn about every 30 minutes. The alarm doesn't wake the
 * phone; it runs the next time the phone is awake anyway, so it costs very little.
 */
class LiveLockWallpaper : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DotlineApp
        val done = goAsync()
        app.appScope.launch {
            runCatching { refresh(app) }
            done.finish()
        }
    }

    companion object {
        private const val EVERY = 30 * 60_000L

        private fun pending(context: Context) = PendingIntent.getBroadcast(
            context, 7, Intent(context, LiveLockWallpaper::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** Starts or stops the half-hourly refresh to match the setting (and refreshes right away when on). */
        fun sync(context: Context, on: Boolean) {
            val am = context.getSystemService(AlarmManager::class.java)
            if (on) {
                am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + EVERY, EVERY, pending(context))
                context.sendBroadcast(Intent(context, LiveLockWallpaper::class.java))
            } else {
                am.cancel(pending(context))
            }
        }

        suspend fun refresh(app: DotlineApp) {
            val s = app.settings.settings.first()
            if (!s.liveLockWallpaper) return
            val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val percent = battery?.let { it.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) } ?: 0
            val steps = runCatching { app.wellbeing.stepsToday() }.getOrNull()
            val accent = Dot.accent(s.accent).toArgb()
            app.wallpapers.setLockScreen(s.wallpaper, accent, overlay = { bmp -> drawInfo(app, bmp, accent, percent, steps) })
        }

        /** Date, battery (with its ten dots) and steps, in the dot font, in the lower half. */
        private fun drawInfo(context: Context, bmp: Bitmap, accent: Int, percent: Int, steps: Int?) {
            val c = Canvas(bmp)
            val w = bmp.width.toFloat()
            val h = bmp.height.toFloat()
            val dot = ResourcesCompat.getFont(context, R.font.doto)
            val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = dot; color = 0xFFF2F2F2.toInt(); textSize = w * 0.085f; setShadowLayer(w * 0.01f, 0f, 0f, 0x99000000.toInt()) }
            val small = Paint(big).apply { textSize = w * 0.045f; color = accent }
            val x = w * 0.09f
            var y = h * 0.66f
            c.drawText(DateFormat.format("EEE d MMM", Date()).toString().uppercase(), x, y, big)
            y += w * 0.11f
            c.drawText("$percent%", x, y, small)
            val lit = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
            val off = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55F2F2F2 }
            val r = w * 0.011f
            val start = x + small.measureText("$percent% ") + r
            for (i in 0 until 10) c.drawCircle(start + i * r * 3.2f, y - small.textSize * 0.32f, r, if (i < (percent + 5) / 10) lit else off)
            if (steps != null) {
                y += w * 0.08f
                c.drawText(if (steps >= 1000) "%.1fK STEPS".format(steps / 1000f) else "$steps STEPS", x, y, small.apply { color = 0xFFF2F2F2.toInt() })
            }
        }
    }
}
