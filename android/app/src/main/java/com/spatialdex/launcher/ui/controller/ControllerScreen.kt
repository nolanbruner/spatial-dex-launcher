package com.spatialdex.launcher.ui.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import com.spatialdex.launcher.spatial.DisplayDiscovery
import com.spatialdex.launcher.ui.theme.XrTokens
import com.spatialdex.privilege.InputInjector
import com.spatialdex.privilege.PrivilegeTier

@Composable
fun ControllerScreen(viewModel: ControllerViewModel) {
    val context = LocalContext.current
    val conn by viewModel.connection.collectAsState()
    val pose by viewModel.pose.collectAsState()
    val brightness by viewModel.brightness.collectAsState()
    val media by viewModel.mediaPlayback.collectAsState()
    val resumeHint by viewModel.resumeVideoHint.collectAsState()
    val panelMode by viewModel.panelContentMode.collectAsState()
    val debugFlat by viewModel.debugFlatPanel.collectAsState()
    val spatialMode by viewModel.spatialMode.collectAsState()
    val privilege by viewModel.privilegeStatus.collectAsState()
    val apps by viewModel.launcherApps.collectAsState()
    val slots by viewModel.panelSlots.collectAsState()
    val desktopHint by viewModel.desktopLaunchHint.collectAsState()
    val focused by viewModel.focusedPanelId.collectAsState()
    val lastInject by viewModel.lastInject.collectAsState()
    val targetDisplay = DisplayDiscovery.findPresentationDisplay(context)

    LaunchedEffect(conn.isReady) {
        if (conn.isReady) {
            viewModel.onSessionReady(context)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(XrTokens.TargetGap + 12.dp),
    ) {
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(XrTokens.TargetGap + 12.dp),
    ) {
        Text("Spatial DeX — VR Desktop Prep", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Material XR: ≥56dp targets, ≥14sp text, surface containers for passthrough contrast.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("USB: ${conn.connectionPhase}  attached=${conn.usbAttached}  sdk=${conn.sdkHandleAlive}")
        Text("Display: ${if (conn.displayAvailable) "available" else "unavailable"}")
        Text(
            "Displays: ${DisplayDiscovery.summarizeDisplays(context)}",
            style = MaterialTheme.typography.bodySmall,
        )
        if (conn.isReady && conn.displayAvailable && targetDisplay != null) {
            Text(
                "Spatial output targets display ${targetDisplay.displayId} " +
                    "(${targetDisplay.name}, not id=0). Launch from the S23 screen. " +
                    "3D Desktop: bright pointer is drawn on the Filament panel (head-tracks). " +
                    "VD 1920×1080@240. Keep Cancel on DeX (steals HDMI). " +
                    "Phone-chrome Settings = remounted on display 0 after HDMI flap — relaunch Desktop.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!conn.displayAvailable && conn.isReady) {
            Text(
                "No secondary display — raise brightness; enable VITURE video/mirror mode.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (!conn.displayAvailable && conn.connectionPhase != ConnectionPhase.Disconnected) {
            Text("No Presentation display — spatial panel will not render in glasses.")
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = viewModel::onPlayPauseToggle,
                enabled = conn.displayAvailable || media.phase != MediaPlaybackPhase.Idle,
                modifier =
                    Modifier
                        .size(XrTokens.MinTarget)
                        .semantics {
                            contentDescription =
                                if (media.phase == MediaPlaybackPhase.Playing) "Pause media" else "Play media"
                        },
            ) {
                Icon(
                    imageVector =
                        if (media.phase == MediaPlaybackPhase.Playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(XrTokens.MinAffordance),
                )
            }
            Column {
                Text(
                    text =
                        if (media.title.isNotBlank()) "${media.title} — ${media.phase}" else "Media — ${media.phase}",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (resumeHint) {
                    Text("Tap play to resume video on the panel.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (media.phase == MediaPlaybackPhase.Error && media.errorMessage != null) {
            Text(media.errorMessage!!, color = MaterialTheme.colorScheme.error)
            Button(onClick = viewModel::onDismissPlaybackError) {
                Text("Dismiss")
            }
        }
        HorizontalDivider()
        Text("Media debug", style = MaterialTheme.typography.titleSmall)
        Text(
            "panelMode=$panelMode  phase=${media.phase}  pos=${media.positionMs}ms  dur=${media.durationMs}ms",
            style = MaterialTheme.typography.bodySmall,
        )
        val outputLabel =
            when {
                !spatialMode -> "2D"
                debugFlat -> "3D FlatDebug"
                else -> "3D Curved"
            }
        Text(
            "output=$outputLabel  hdmi=${targetDisplay?.displayId ?: "?"}",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("3D panel + head tracking")
            Switch(
                checked = spatialMode,
                onCheckedChange = viewModel::onSpatialModeChange,
            )
        }
        Text(
            if (spatialMode) {
                "Desktop apps render on the curved Filament panel."
            } else {
                "2D mode: Desktop apps fill HDMI fullscreen (no head tracking)."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (spatialMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Flat panel (A/B)")
                Switch(
                    checked = debugFlat,
                    onCheckedChange = viewModel::onDebugFlatPanelChange,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { viewModel.loadTestPattern(context) }) {
                Text("Load test pattern")
            }
            Button(onClick = { viewModel.loadSampleClip(context) }) {
                Text("Load sample clip")
            }
        }
        HorizontalDivider()
        Text("Desktop (VirtualDisplay)", style = MaterialTheme.typography.titleSmall)
        Text(
            "privilege=${privilege.tier} — ${privilege.message}",
            style = MaterialTheme.typography.bodySmall,
        )
        when (privilege.tier) {
            PrivilegeTier.ShizukuDenied -> {
                Button(onClick = viewModel::onRequestShizuku) {
                    Text("Grant Shizuku")
                }
            }
            PrivilegeTier.Unprivileged -> {
                Text(
                    "Foreign apps need Shizuku: install/start Shizuku (wireless debugging), " +
                        "then tap Refresh privilege / Grant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Button(onClick = viewModel::onRequestShizuku) {
                    Text("Refresh privilege")
                }
            }
            PrivilegeTier.ShizukuGranted -> Unit
        }
        Text(
            "slots=${slots.size}/2 focused=${focused ?: "none"}",
            style = MaterialTheme.typography.bodySmall,
        )
        desktopHint?.let { hint ->
            Text(hint, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            "panel mode: $panelMode",
            style = MaterialTheme.typography.bodySmall,
        )
        slots.forEach { slot ->
            TextButton(onClick = { viewModel.onFocusPanel(slot.id) }) {
                Text(
                    "${slot.id}: ${slot.label.ifBlank { "(empty)" }}" +
                        if (slot.focused) " ★" else "",
                )
            }
            slot.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
        Button(onClick = viewModel::onOpenSecondSlot, enabled = slots.size < 2) {
            Text("Reserve second panel slot")
        }
        Text("Launch on focused panel", style = MaterialTheme.typography.bodySmall)
        apps.take(12).forEach { app ->
            TextButton(onClick = { viewModel.onLaunchApp(app) }) {
                Text(app.label)
            }
        }
        if (apps.size > 12) {
            Text("+${apps.size - 12} more apps", style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
        Text(
            "roll ${"%.1f".format(pose.rollDeg)}°  pitch ${"%.1f".format(pose.pitchDeg)}°  " +
                "yaw ${"%.1f".format(pose.yawDeg)}°  [${pose.source}]",
            style = MaterialTheme.typography.bodyMedium,
        )
        FilledTonalButton(
            onClick = viewModel::onRecenter,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = XrTokens.MinTarget),
        ) {
            Text("Recenter view")
        }
        Text(
            "Brightness ${brightness.level}${if (brightness.pending) " …" else ""}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Slider(
            value = brightness.level.toFloat(),
            onValueChange = { viewModel.onBrightnessChange(it.toInt()) },
            valueRange = 0f..8f,
            steps = 7,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = XrTokens.MinTarget),
        )
        if (conn.connectionPhase == ConnectionPhase.AwaitingPermission) {
            Button(
                onClick = viewModel::onRequestUsbPermission,
                modifier = Modifier.defaultMinSize(minHeight = XrTokens.MinTarget),
            ) {
                Text("Grant USB permission")
            }
        }
        Spacer(Modifier.height(8.dp))
    }

        // Fixed trackpad — outside verticalScroll so parent can't steal drags.
        Text("Trackpad (inject to focused VirtualDisplay)", style = MaterialTheme.typography.bodyMedium)
        Text(
            "privilege=${privilege.tier}  slots=${slots.size}  focused=${focused ?: "none"}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            buildString {
                append("inject=")
                append(if (lastInject.delivered) "ok" else "no")
                append(" path=")
                append(lastInject.path.name)
                append(" display=")
                append(lastInject.displayId)
                if (lastInject.detail.isNotBlank()) {
                    append(" — ")
                    append(lastInject.detail)
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color =
                when (lastInject.path) {
                    InputInjector.InjectPath.Binder -> MaterialTheme.colorScheme.primary
                    InputInjector.InjectPath.Shell -> MaterialTheme.colorScheme.tertiary
                    InputInjector.InjectPath.LoggedOnly,
                    InputInjector.InjectPath.NoTarget,
                    -> MaterialTheme.colorScheme.error
                    InputInjector.InjectPath.Idle -> MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
        val padCursor by viewModel.cursorUv.collectAsState()
        var padPressed by remember { mutableStateOf(false) }
        val density = LocalDensity.current
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(XrTokens.TrackpadHeight)
                    .clip(RoundedCornerShape(XrTokens.PanelCorner))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(XrTokens.PanelCorner))
                    .semantics { contentDescription = "Spatial trackpad" }
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val h = size.height.coerceAtLeast(1).toFloat()
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            // Laptop trackpad: tap does NOT move cursor; drag moves relatively.
                            var lastPos = down.position
                            var maxDist = 0f
                            var oneFingerDrag = false
                            var twoFingerScroll = false
                            var sawSecondFinger = false
                            padPressed = true
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val pressed = event.changes.filter { it.pressed }
                                event.changes.forEach { it.consume() }

                                if (pressed.size >= 2) {
                                    sawSecondFinger = true
                                    twoFingerScroll = true
                                    oneFingerDrag = false
                                    val n = pressed.size.toFloat()
                                    val avg =
                                        pressed.fold(Offset.Zero) { acc, c -> acc + c.position } / n
                                    val prevAvg =
                                        pressed.fold(Offset.Zero) { acc, c ->
                                            acc + c.previousPosition
                                        } / n
                                    val ddy = avg.y - prevAvg.y
                                    val ddx = avg.x - prevAvg.x
                                    // Negative VSCROLL when finger moves down (content scrolls up).
                                    if (kotlin.math.abs(ddy) > 0.8f || kotlin.math.abs(ddx) > 0.8f) {
                                        viewModel.onTrackpadScroll(
                                            vScroll = -ddy / 48f,
                                            hScroll = -ddx / 48f,
                                        )
                                    }
                                    lastPos = avg
                                } else if (pressed.size == 1 && !sawSecondFinger) {
                                    val change = pressed.first()
                                    val dx = change.position.x - lastPos.x
                                    val dy = change.position.y - lastPos.y
                                    val fromDown = (change.position - down.position).getDistance()
                                    maxDist = maxOf(maxDist, fromDown)
                                    if (maxDist > slop) {
                                        oneFingerDrag = true
                                        // Relative cursor move only — no touch inject / no scroll.
                                        viewModel.onTrackpadMoveRelative(dx / w, dy / h)
                                    }
                                    lastPos = change.position
                                }

                                val primaryUp =
                                    event.changes.any { it.id == down.id && it.changedToUp() }
                                val nonePressed = event.changes.none { it.pressed }
                                if (primaryUp || nonePressed) break
                            }
                            when {
                                twoFingerScroll -> Unit // scroll already injected
                                oneFingerDrag -> Unit // cursor already moved
                                else -> {
                                    // Tap: click where the cursor already is — do not relocate.
                                    viewModel.onTrackpadTapAtCursor()
                                }
                            }
                            padPressed = false
                        }
                    },
        ) {
            Text(
                "1-finger: move · tap: click · 2-finger: scroll",
                modifier = Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val cursorPx = with(density) { 18.dp.toPx() }
            val ox = (padCursor.first * constraints.maxWidth) - cursorPx / 2f
            val oy = (padCursor.second * constraints.maxHeight) - cursorPx / 2f
            Box(
                modifier =
                    Modifier
                        .offset { IntOffset(ox.roundToInt(), oy.roundToInt()) }
                        .size(if (padPressed) 22.dp else 18.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                padPressed -> MaterialTheme.colorScheme.primary
                                lastInject.delivered -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.tertiary
                            },
                        ),
            )
        }
    }
    }
}