package dev.rahmanfaizur.dotline.ui.panel

import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rahmanfaizur.dotline.data.AppEntry
import dev.rahmanfaizur.dotline.notify.NotifItem
import dev.rahmanfaizur.dotline.ui.AppIcon
import dev.rahmanfaizur.dotline.ui.common.Caption
import dev.rahmanfaizur.dotline.ui.common.Gap
import dev.rahmanfaizur.dotline.ui.theme.Dot
import dev.rahmanfaizur.dotline.ui.theme.LocalAccent
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** One round toggle at the top of the panel. */
class PanelToggle(val label: String, val glyph: String, val on: Boolean, val onClick: () -> Unit)

/**
 * Dotline's own pull-down: quick toggles, then notifications grouped by app. Tap one to open it,
 * swipe it sideways to clear it. Pull the top down again for Android's own panel; swipe up or
 * press Back to close.
 */
@Composable
fun NotificationPanel(
    items: List<NotifItem>,
    appFor: (String) -> AppEntry?,
    toggles: List<PanelToggle>,
    onOpen: (NotifItem) -> Unit,
    onDismiss: (NotifItem) -> Unit,
    onClearAll: () -> Unit,
    onSystemPanel: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalAccent.current
    var pull by remember { mutableFloatStateOf(0f) }
    Column(
        modifier
            .fillMaxSize()
            .background(Dot.Black)
            .testTag("notificationPanel")
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // The top: drag down for Android's panel, up to close.
        Column(
            Modifier
                .fillMaxWidth()
                .draggable(
                    rememberDraggableState { pull += it },
                    Orientation.Vertical,
                    onDragStarted = { pull = 0f },
                    onDragStopped = {
                        when {
                            pull > 140f -> onSystemPanel()
                            pull < -100f -> onClose()
                        }
                        pull = 0f
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText("NOTIFICATIONS", style = Dot.dots(20), modifier = Modifier.weight(1f))
                if (items.any { it.clearable }) {
                    BasicText(
                        "Clear all",
                        style = Dot.label.copy(color = accent, fontSize = 13.sp),
                        modifier = Modifier.clickable(onClick = onClearAll).testTag("clearAll").padding(8.dp),
                    )
                }
            }
            Gap(14.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                toggles.forEach { t ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable(onClickLabel = t.label, onClick = t.onClick).testTag("toggle:${t.label}").padding(4.dp),
                    ) {
                        Box(
                            Modifier.size(52.dp).background(if (t.on) accent else Dot.SurfaceHigh, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { BasicText(t.glyph, style = Dot.label.copy(color = if (t.on) Color.Black else Dot.Ink, fontSize = 20.sp)) }
                        Gap(6.dp)
                        BasicText(t.label, style = Dot.label.copy(color = Dot.Muted, fontSize = 11.sp))
                    }
                }
            }
            Gap(6.dp)
            Caption("Pull down: Android's panel · up: close", color = Dot.Faint, modifier = Modifier.align(Alignment.CenterHorizontally))
        }

        if (items.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText("ALL CLEAR", style = Dot.dots(26, Dot.Faint))
                    Gap(6.dp)
                    Caption("No notifications", color = Dot.Faint)
                }
            }
        } else {
            val groups = remember(items) { items.groupBy { it.packageName }.entries.toList() }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                groups.forEach { (pkg, list) ->
                    item(key = "app:$pkg") {
                        val app = appFor(pkg)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) {
                            if (app != null) AppIcon(app, 20.dp) else Box(Modifier.size(20.dp).background(Dot.SurfaceHigh, CircleShape))
                            Gap(8.dp)
                            Caption(app?.label ?: pkg.substringAfterLast('.'))
                            if (list.size > 1) { Gap(6.dp); Caption("${list.size}", color = accent) }
                        }
                    }
                    items(list, key = { it.key }) { n -> NotifCard(n, onOpen, onDismiss) }
                }
            }
        }

        // A handle to swipe up on, like the system's.
        Box(
            Modifier
                .fillMaxWidth()
                .draggable(rememberDraggableState { pull += it }, Orientation.Vertical, onDragStarted = { pull = 0f }, onDragStopped = { if (pull < -60f) onClose(); pull = 0f })
                .clickable(onClickLabel = "Close", onClick = onClose)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.width(44.dp).size(width = 44.dp, height = 4.dp).background(Dot.SurfaceHigh, RoundedCornerShape(50))) }
    }
}

/** One notification. Swipe sideways past a third of its width to clear it. */
@Composable
private fun NotifCard(n: NotifItem, onOpen: (NotifItem) -> Unit, onDismiss: (NotifItem) -> Unit) {
    val offset = remember(n.key) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(1f) }
    Column(
        Modifier
            .fillMaxWidth()
            .offset { IntOffset(offset.value.roundToInt(), 0) }
            .graphicsLayer { alpha = 1f - (abs(offset.value) / width).coerceIn(0f, 0.8f) }
            .background(Dot.Surface, RoundedCornerShape(18.dp))
            .then(
                if (n.clearable) Modifier.pointerInput(n.key) {
                    width = size.width.toFloat()
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (abs(offset.value) > size.width / 3f) {
                                    offset.animateTo(if (offset.value > 0) size.width.toFloat() else -size.width.toFloat())
                                    onDismiss(n)
                                } else offset.animateTo(0f)
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { _, dx -> scope.launch { offset.snapTo(offset.value + dx) } }
                } else Modifier,
            )
            .clickable(onClickLabel = "Open") { onOpen(n) }
            .testTag("notif:${n.title}")
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(n.title.ifBlank { n.text }, style = Dot.label.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Gap(8.dp)
            val now = System.currentTimeMillis()
            Caption(
                if (now - n.postTime < 60_000) "now"
                else DateUtils.getRelativeTimeSpanString(n.postTime, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString(),
                color = Dot.Faint,
            )
        }
        if (n.title.isNotBlank() && n.text.isNotBlank()) {
            Gap(3.dp)
            BasicText(n.text, style = Dot.label.copy(color = Dot.Muted, fontSize = 13.sp), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
