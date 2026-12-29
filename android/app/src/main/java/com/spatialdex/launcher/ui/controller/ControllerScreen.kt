package com.spatialdex.launcher.ui.controller

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.spatialdex.launcher.ui.HiddenPointerIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.spatial.DisplayDiscovery
import com.spatialdex.launcher.ui.desktop.DesktopHomeScreen
import com.spatialdex.launcher.ui.theme.XrTokens
import com.spatialdex.privilege.DesktopLimits
import com.spatialdex.privilege.PrivilegeTier
import kotlin.math.roundToInt

// TODO: improve desktop UI/UX. The phone controller still mixes the app grid
// with 3D toggles, inject status, and privilege/debug controls.
@Composable
fun ControllerScreen(viewModel: ControllerViewModel) {
    val context = LocalContext.current
    val conn by viewModel.connection.collectAsState()
    val privilege by viewModel.privilegeStatus.collectAsState()
    val apps by viewModel.launcherApps.collectAsState()
    val slots by viewModel.panelSlots.collectAsState()
    val desktopHint by viewModel.desktopLaunchHint.collectAsState()
    val spatialMode by viewModel.spatialMode.collectAsState()
    val debugFlat by viewModel.debugFlatPanel.collectAsState()
    val focused by viewModel.focusedPanelId.collectAsState()
    val lastInject by viewModel.lastInject.collectAsState()
    val targetDisplay = DisplayDiscovery.findPresentationDisplay(context)
    var trackpadOpen by remember { mutableStateOf(false) }
    val hiddenPointer = remember(context) { HiddenPointerIcon.compose(context) }
    val hideSystemPointer = conn.displayAvailable

    LaunchedEffect(conn.isReady) {
        if (conn.isReady) {
            viewModel.onSessionReady(context)
        }
    }
    LaunchedEffect(Unit) {
        viewModel.refreshAppCatalog(context)
    }

    Surface(
        modifier =
            Modifier
                .fillMaxSize()
                .then(
                    if (hideSystemPointer) {
                        Modifier.pointerHoverIcon(hiddenPointer, overrideDescendants = true)
                    } else {
                        Modifier
                    },
                ),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            val status =
                buildString {
                    append(if (conn.displayAvailable) "Glasses ready" else "Waiting for glasses")
                    append(" · ")
                    append(privilege.tier.name)
                    append(" · panels ")
                    append(slots.size)
                    append("/")
                    append(DesktopLimits.MAX_LIVE_PANELS)
                    if (targetDisplay != null) {
                        append(" · HDMI ")
                        append(targetDisplay.displayId)
                    }
                    desktopHint?.let {
                        append(" · ")
                        append(it)
                    }
                }
            DesktopHomeScreen(
                apps = apps,
                onLaunchApp = viewModel::onLaunchApp,
                onHome = viewModel::onDesktopHome,
                onApps = viewModel::onDesktopHome,
                onRecenter = viewModel::onRecenter,
                onBack = viewModel::onDesktopBack,
                onCloseLauncher = viewModel::onDesktopCloseLauncher,
                canCloseLauncher = true,
                modifier = Modifier.weight(1f),
                statusLine = status,
                showLauncher = true,
                hideSystemPointer = hideSystemPointer,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("3D", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = spatialMode,
                    onCheckedChange = viewModel::onSpatialModeChange,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("3D panel", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = spatialMode && debugFlat,
                    onCheckedChange = viewModel::onDebugFlatPanelChange,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = viewModel::onDesktopBack) {
                    Text("Back")
                }
                Button(onClick = {
                    viewModel.refreshAppCatalog(context)
                    viewModel.onDesktopHome()
                }) {
                    Text("Home")
                }
                Button(onClick = viewModel::onRecenter) {
                    Text("Recenter")
                }
            }
            if (privilege.tier != PrivilegeTier.ShizukuGranted) {
                Button(
                    onClick = viewModel::onRequestShizuku,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Text(
                        if (privilege.tier == PrivilegeTier.ShizukuDenied) {
                            "Grant Shizuku"
                        } else {
                            "Refresh privilege"
                        },
                    )
                }
            }
            if (conn.connectionPhase == ConnectionPhase.AwaitingPermission) {
                Button(
                    onClick = viewModel::onRequestUsbPermission,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Text("Grant USB permission")
                }
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { trackpadOpen = !trackpadOpen }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { contentDescription = "Trackpad menu" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Trackpad · focus=${focused ?: "desktop"} · inject=${if (lastInject.delivered) "ok" else "idle"}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Icon(
                    imageVector = if (trackpadOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (trackpadOpen) "Hide trackpad" else "Show trackpad",
                )
            }
            if (trackpadOpen) {
                PhoneTrackpad(viewModel)
            }
        }
    }
}

@Composable
private fun PhoneTrackpad(viewModel: ControllerViewModel) {
    val padCursor by viewModel.cursorUv.collectAsState()
    var padPressed by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(112.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(XrTokens.PanelCorner))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(XrTokens.PanelCorner),
                )
                .semantics { contentDescription = "Spatial trackpad" }
                .pointerInput(Unit) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val w = size.width.coerceAtLeast(1).toFloat()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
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
                                    viewModel.onTrackpadMoveRelative(dx / w, dy / h)
                                }
                                lastPos = change.position
                            }
                            val primaryUp =
                                event.changes.any { it.id == down.id && it.changedToUp() }
                            val nonePressed = event.changes.none { it.pressed }
                            if (primaryUp || nonePressed) break
                        }
                        if (!twoFingerScroll && !oneFingerDrag) {
                            viewModel.onTrackpadTapAtCursor()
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
                    .background(MaterialTheme.colorScheme.primary),
        )
    }
}
