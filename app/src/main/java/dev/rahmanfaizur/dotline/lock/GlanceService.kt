package dev.rahmanfaizur.dotline.lock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.rahmanfaizur.dotline.R

/**
 * Lock screen glance (Settings → Lock screen). Android only tells running apps that the screen
 * came on, so this small service stays running while the glance is switched on; Android shows it
 * as a silent notification. When you wake the phone it shows Dotline's glance over the lock
 * screen, unless an alarm or a call is what woke it. It never unlocks anything.
 */
class GlanceService : Service() {
    private val main = Handler(Looper.getMainLooper())

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                // A short wait lets an alarm or call screen get going first, so we can step aside.
                Intent.ACTION_SCREEN_ON -> main.postDelayed(::maybeShow, 350)
                Intent.ACTION_USER_PRESENT -> GlanceActivity.closeAll()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Lock screen glance", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Shows while Dotline's lock screen glance is on. Silent."
                setShowBadge(false)
            },
        )
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_player)
            .setContentTitle("Lock screen glance is on")
            .setContentText("Turn it off in Dotline → Settings → Lock screen")
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this, NOTE_ID, note,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        ContextCompat.registerReceiver(
            this, screen,
            IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun maybeShow() {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (!km.isKeyguardLocked) return
        if (!Settings.canDrawOverlays(this)) return
        if (alarmOrCall()) return
        runCatching {
            startActivity(Intent(this, GlanceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
    }

    /** True while a call rings or is on, or an alarm or ringtone is sounding: those keep the screen. */
    private fun alarmOrCall(): Boolean {
        val audio = getSystemService(AudioManager::class.java)
        if (audio.mode != AudioManager.MODE_NORMAL) return true
        return audio.activePlaybackConfigurations.any {
            val u = it.audioAttributes.usage
            u == AudioAttributes.USAGE_ALARM || u == AudioAttributes.USAGE_NOTIFICATION_RINGTONE
        }
    }

    companion object {
        private const val CHANNEL = "glance"
        private const val NOTE_ID = 42

        /** Starts or stops the service to match the setting. */
        fun sync(context: Context, on: Boolean) {
            val intent = Intent(context, GlanceService::class.java)
            if (on) runCatching { ContextCompat.startForegroundService(context, intent) }
            else context.stopService(intent)
        }

        /** Android's "Display over other apps" screen for Dotline, needed to show the glance. */
        fun openOverlaySettings(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}
