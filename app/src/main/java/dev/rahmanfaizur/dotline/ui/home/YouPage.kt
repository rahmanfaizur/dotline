package dev.rahmanfaizur.dotline.ui.home

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.rahmanfaizur.dotline.data.AppEntry
import dev.rahmanfaizur.dotline.data.Wellbeing
import dev.rahmanfaizur.dotline.domain.ScreenTime
import dev.rahmanfaizur.dotline.domain.ScreenTimeMath
import dev.rahmanfaizur.dotline.ui.AppIcon
import dev.rahmanfaizur.dotline.ui.common.Caption
import dev.rahmanfaizur.dotline.ui.common.Gap
import dev.rahmanfaizur.dotline.ui.common.Tile
import dev.rahmanfaizur.dotline.ui.common.tileTap
import dev.rahmanfaizur.dotline.ui.theme.Dot
import dev.rahmanfaizur.dotline.ui.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/** Daily step goal for the ring. */
private const val STEP_GOAL = 8_000

/**
 * Swipe left from home: screen time today, steps, Focus mode and the flashlight. Reads refresh
 * once a minute, only while this page is on screen.
 */
@Composable
fun YouPage(
    wellbeing: Wellbeing,
    appFor: (String) -> AppEntry?,
    focusOn: Boolean,
    focusCount: Int,
    onFocusToggle: () -> Unit,
    onAskSteps: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Both re-read on every return to this page, so a permission just granted shows at once.
    val screen by produceState<ScreenTime?>(null, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = withContext(Dispatchers.IO) { runCatching { wellbeing.screenTimeToday() }.getOrNull() }
                delay(60_000)
            }
        }
    }
    val usageAllowed by produceState(wellbeing.hasUsageAccess(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { value = wellbeing.hasUsageAccess() }
    }
    val steps by produceState<Int?>(null, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = wellbeing.stepsToday()
                delay(60_000)
            }
        }
    }
    val stepsAllowed by produceState(wellbeing.hasActivityPermission(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { value = wellbeing.hasActivityPermission() }
    }
    val torchFlow = remember(wellbeing) { wellbeing.torch() }
    val torch by torchFlow.collectAsState(false)
    val accent = LocalAccent.current
    val haptics = LocalHapticFeedback.current

    Column(
        modifier
            .fillMaxSize()
            .testTag("youPage")
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Screen time: today in big dots, then the three apps that took most of it.
        Tile(Modifier.fillMaxWidth().testTag("screenTime")) {
            Caption("Screen time today")
            Gap(8.dp)
            val st = screen
            if (!usageAllowed || st == null) {
                BasicText("--", style = Dot.dots(40))
                Gap(6.dp)
                Ask("Allow Usage access to see it. It stays on your phone.", "Allow") { wellbeing.openUsageAccess() }
            } else {
                BasicText(ScreenTimeMath.short(st.totalMs), style = Dot.dots(48), modifier = Modifier.testTag("screenTimeTotal"))
                Gap(12.dp)
                val max = st.top.firstOrNull()?.second ?: 1L
                st.top.forEach { (pkg, ms) ->
                    val app = appFor(pkg)
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (app != null) AppIcon(app, 26.dp) else Box(Modifier.size(26.dp).background(Dot.SurfaceHigh, CircleShape))
                        Gap(10.dp)
                        BasicText(
                            app?.label ?: pkg.substringAfterLast('.'),
                            style = Dot.label.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(92.dp),
                        )
                        Gap(8.dp)
                        // Ten dots, lit by share of the top app's time.
                        val lit = ((ms * 10 + max - 1) / max).toInt().coerceIn(1, 10)
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(10) { i -> Box(Modifier.size(7.dp).background(if (i < lit) accent else Dot.off, CircleShape)) }
                        }
                        Caption(ScreenTimeMath.short(ms), color = Dot.faint)
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Steps: a ring of dots filling towards the day's goal.
            Tile(Modifier.weight(1f).height(176.dp).testTag("stepsTile")) {
                Caption("Steps")
                Gap(8.dp)
                when {
                    !wellbeing.hasStepSensor -> BasicText("No step sensor on this phone.", style = Dot.label.copy(color = Dot.muted))
                    !stepsAllowed -> Ask("Allow Physical activity to count steps.", "Allow", onAskSteps)
                    else -> StepRing(steps ?: 0, accent, Modifier.fillMaxWidth().weight(1f))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Focus: tap to switch; long-press any app → Add to Focus.
                Tile(Modifier.fillMaxWidth().height(if (wellbeing.hasTorch) 83.dp else 176.dp).tileTap(if (focusOn) "Turn Focus off" else "Turn Focus on") { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onFocusToggle() }.testTag("focusTile")) {
                    Caption("Focus")
                    BasicText(if (focusOn) "ON" else "OFF", style = Dot.dots(26, if (focusOn) accent else Dot.ink))
                    Caption(if (focusCount == 0) "Long-press an app" else "$focusCount app${if (focusCount == 1) "" else "s"}", color = Dot.faint)
                }
                if (wellbeing.hasTorch) {
                    Tile(Modifier.fillMaxWidth().height(83.dp).tileTap(if (torch) "Turn flashlight off" else "Turn flashlight on") { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); wellbeing.setTorch(!torch) }.testTag("torchTile")) {
                        Caption("Flashlight")
                        BasicText(if (torch) "ON" else "OFF", style = Dot.dots(26, if (torch) accent else Dot.ink))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** A short reason and a button, for features that need a permission first. */
@Composable
private fun Ask(text: String, button: String, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(text, style = Dot.label.copy(color = Dot.muted, fontSize = 12.sp))
        BasicText(
            button,
            style = Dot.label.copy(color = Color.Black, fontSize = 13.sp),
            modifier = Modifier
                .background(accent, RoundedCornerShape(50))
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

/** 32 dots in a circle, lit as the day's steps approach [STEP_GOAL]; the count sits in the middle. */
@Composable
private fun StepRing(steps: Int, accent: Color, modifier: Modifier) {
    val off = Dot.off
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(118.dp)) {
            val n = 32
            val lit = (steps.toFloat() / STEP_GOAL * n).toInt().coerceIn(0, n)
            val r = size.minDimension / 2 - 4.dp.toPx()
            val c = Offset(size.width / 2, size.height / 2)
            for (i in 0 until n) {
                val a = (i.toFloat() / n) * 2f * Math.PI.toFloat() - Math.PI.toFloat() / 2
                drawCircle(if (i < lit) accent else off, 3.2.dp.toPx(), Offset(c.x + r * cos(a), c.y + r * sin(a)))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(if (steps >= 10_000) "${steps / 1000}K" else steps.toString(), style = Dot.dots(22), modifier = Modifier.testTag("stepsCount"))
            Caption("of ${STEP_GOAL / 1000}K", color = Dot.faint)
        }
    }
}

/**
 * Focus mode's pause before a paused app opens: ten seconds to breathe, then "Open anyway".
 * Most of the time that's enough to decide you didn't need it.
 */
@Composable
fun FocusPause(app: AppEntry, onOpen: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    var left by remember(app) { androidx.compose.runtime.mutableIntStateOf(10) }
    LaunchedEffect(app) {
        while (left > 0) { delay(1_000); left-- }
    }
    Box(
        modifier.fillMaxSize().background(Dot.Black).clickable(enabled = false) {}.testTag("focusPause"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Caption("Focus is on", color = accent)
            androidx.compose.runtime.CompositionLocalProvider(dev.rahmanfaizur.dotline.ui.LocalPaused provides emptySet()) { AppIcon(app, 64.dp) }
            BasicText("Take a breath.", style = Dot.label.copy(fontSize = 20.sp))
            BasicText(if (left > 0) left.toString() else "OK", style = Dot.dots(72, if (left > 0) Dot.ink else accent))
            Gap(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(
                    "Not now",
                    style = Dot.label.copy(fontSize = 15.sp),
                    modifier = Modifier.background(Dot.SurfaceHigh, RoundedCornerShape(50)).clickable(onClick = onCancel)
                        .testTag("focusCancel").padding(horizontal = 20.dp, vertical = 12.dp),
                )
                BasicText(
                    "Open ${app.label}",
                    style = Dot.label.copy(fontSize = 15.sp, color = if (left > 0) Dot.Muted else Color.Black),
                    modifier = Modifier.background(if (left > 0) Dot.Surface else accent, RoundedCornerShape(50))
                        .clickable(enabled = left == 0, onClick = onOpen)
                        .testTag("focusOpen").padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
    }
}
