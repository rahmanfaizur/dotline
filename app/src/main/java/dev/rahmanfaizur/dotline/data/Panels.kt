package dev.rahmanfaizur.dotline.data

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Shortcuts for Dotline's pull-down: Android's own Wi-Fi and Bluetooth screens, and opening a notification. */
object Panels {
    /** Android's small internet panel over the current screen. */
    fun wifi(context: Context) = start(context, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))

    fun bluetooth(context: Context) = start(context, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))

    /**
     * Opens what a notification points to, the way the shade does. Dotline is on screen when this
     * runs, so it lends the app permission to open its screen (Android 14 asks the sender to say so).
     */
    fun open(context: Context, intent: PendingIntent?) {
        intent ?: return
        val options = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= 34) setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        runCatching { intent.send(context, 0, null, null, null, null, options.toBundle()) }
    }

    private fun start(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
