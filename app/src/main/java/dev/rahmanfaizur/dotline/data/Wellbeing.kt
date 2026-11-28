package dev.rahmanfaizur.dotline.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.rahmanfaizur.dotline.domain.AppEvent
import dev.rahmanfaizur.dotline.domain.ScreenTime
import dev.rahmanfaizur.dotline.domain.ScreenTimeMath
import dev.rahmanfaizur.dotline.domain.StepDay
import dev.rahmanfaizur.dotline.domain.StepNote
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.resume

/**
 * Screen time, steps and the flashlight for the page right of home. All read on the phone, nothing
 * leaves it. Screen time needs Usage access; steps need Physical activity; the torch needs nothing.
 */
class Wellbeing(private val context: Context) {

    // ---------- Screen time ----------

    fun hasUsageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccess() {
        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Today's screen time from Android's own record of apps coming to the front; null without access. */
    fun screenTimeToday(): ScreenTime? {
        if (!hasUsageAccess()) return null
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        val usm = context.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(start, now)
        val list = ArrayList<AppEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> list += AppEvent(e.packageName, true, e.timeStamp)
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> list += AppEvent(e.packageName, false, e.timeStamp)
                // The screen going off ends whatever was in front.
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> list += AppEvent("", true, e.timeStamp)
            }
        }
        return ScreenTimeMath.of(list, start, now, skip = notScreenTime())
    }

    /** Home screens (Dotline and any other launcher) and the system's own bars aren't "using an app". */
    private fun notScreenTime(): Set<String> {
        val homes = runCatching {
            context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }
        }.getOrDefault(emptyList())
        return homes.toSet() + setOf(context.packageName, "", "com.android.systemui", "android")
    }

    // ---------- Steps ----------

    val hasStepSensor: Boolean
        get() = context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    fun hasActivityPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private val stepPrefs by lazy { context.getSharedPreferences("steps", Context.MODE_PRIVATE) }

    /** Steps today, or null without the sensor or permission. Reads the sensor once, then lets it go. */
    suspend fun stepsToday(): Int? {
        if (!hasStepSensor || !hasActivityPermission()) return null
        val sm = context.getSystemService(SensorManager::class.java)
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        val counter = withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine<Long> { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        sm.unregisterListener(this)
                        if (cont.isActive) cont.resume(event.values[0].toLong())
                    }
                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
                cont.invokeOnCancellation { sm.unregisterListener(listener) }
            }
        } ?: return null
        val note = if (stepPrefs.contains("day")) {
            StepNote(stepPrefs.getLong("day", 0), stepPrefs.getLong("base", 0), stepPrefs.getLong("last", 0))
        } else null
        val (steps, next) = StepDay.update(LocalDate.now().toEpochDay(), counter, note)
        stepPrefs.edit().putLong("day", next.day).putLong("base", next.base).putLong("last", next.last).apply()
        return steps
    }

    // ---------- Flashlight ----------

    private val cameras by lazy { context.getSystemService(CameraManager::class.java) }
    private val torchId: String? by lazy {
        runCatching {
            cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
    }

    val hasTorch: Boolean get() = torchId != null

    /** Whether the torch is on, now and whenever anything turns it on or off. */
    fun torch(): Flow<Boolean> = callbackFlow {
        val id = torchId
        val cb = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) trySend(enabled) }
            override fun onTorchModeUnavailable(cameraId: String) { if (cameraId == id) trySend(false) }
        }
        if (id == null) trySend(false) else cameras.registerTorchCallback(cb, null)
        awaitClose { runCatching { cameras.unregisterTorchCallback(cb) } }
    }

    fun setTorch(on: Boolean) {
        torchId?.let { runCatching { cameras.setTorchMode(it, on) } }
    }
}
