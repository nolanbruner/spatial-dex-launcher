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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.spatial.DisplayDiscovery
import com.spatialdex.launcher.ui.HiddenPointerIcon
import com.spatialdex.launcher.ui.theme.XrTokens
import com.spatialdex.privilege.DesktopLimits
import com.spatialdex.privilege.PrivilegeTier
import kotlin.math.roundToInt

@Composable
fun ControllerScreen(viewModel: ControllerViewModel) {
    val context = LocalContext.current
    val conn by viewModel.connection.collectAsState()
    val privilege by viewModel.privilegeStatus.collectAsState()
    val slots by viewModel.panelSlots.collectAsState()
    val desktopHint by viewModel.desktopLaunchHint.collectAsState()
    val spatialMode by viewModel.spatialMode.collectAsState()
    val debugFlat by viewModel.debugFlatPanel.collectAsState()
    val focused by viewModel.focusedPanelId.collectAsState()
    val lastInject by viewModel.lastInject.collectAsState()
    val homeVisible by viewModel.desktopHomeVisible.collectAsState()
    val searchQuery by viewModel.desktopSearchQuery.collectAsState()
    val searchActive by viewModel.desktopSearchActive.collectAsState()
    val targetDisplay = DisplayDiscovery.findPresentationDisplay(context)
    var settingsOpen by remember { mutableStateOf(false) }
    val hiddenPointer = remember(context) { HiddenPointerIcon.compose(context) }
    val hideSystemPointer = conn.displayAvailable
    val glassesReady = conn.displayAvailable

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
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Spatial DeX",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Phone companion",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(XrTokens.PanelCorner),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (glassesReady) "Glasses ready" else "Waiting for glasses",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        buildString {
                            append(privilege.tier.name)
                            append(" · ")
                            append(if (homeVisible) "Spatial home" else "App panel")
                            if (targetDisplay != null) {
                                append(" · HDMI ")
                                append(targetDisplay.displayId)
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    desktopHint?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!glassesReady) {
                        Text(
                            "Connect VITURE glasses to open the spatial home. App launching lives on the glasses.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (privilege.tier != PrivilegeTier.ShizukuGranted) {
                Button(
                    onClick = viewModel::onRequestShizuku,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(XrTokens.MinTarget),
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
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(XrTokens.MinTarget),
                ) {
                    Text("Grant USB permission")
                }
            }

            if (glassesReady && homeVisible) {
                CompanionSearchField(
                    query = searchQuery,
                    active = searchActive,
                    onQueryChange = viewModel::onDesktopSearchQuery,
                    onActivated = viewModel::onDesktopSearchActivated,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompanionAction("Back", viewModel::onDesktopBack, Modifier.weight(1f))
                CompanionAction("Home", {
                    viewModel.refreshAppCatalog(context)
                    viewModel.onDesktopHome()
                }, Modifier.weight(1f))
                CompanionAction("Recenter", viewModel::onRecenter, Modifier.weight(1f))
            }

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { settingsOpen = !settingsOpen }
                        .padding(horizontal = 4.dp, vertical = 8.dp)
                        .semantics { contentDescription = "Settings" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Settings", style = MaterialTheme.typography.titleMedium)
                Icon(
                    imageVector = if (settingsOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (settingsOpen) "Hide settings" else "Show settings",
                )
            }
            if (settingsOpen) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsSwitch("3D", spatialMode, viewModel::onSpatialModeChange)
                        SettingsSwitch(
                            "3D panel",
                            spatialMode && debugFlat,
                            viewModel::onDebugFlatPanelChange,
                        )
                        Text(
                            "View · ${viewModel.desktopViewLabel()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = viewModel::onCycleDesktopView,
                            modifier = Modifier.fillMaxWidth().height(XrTokens.MinTarget),
                        ) {
                            Text("Cycle view")
                        }
                        Text(
                            "Panels ${slots.size}/${DesktopLimits.MAX_LIVE_PANELS} · focus=${focused ?: "home"} · inject=${if (lastInject.delivered) "ok" else "idle"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            PhoneTrackpad(viewModel)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CompanionSearchField(
    query: String,
    active: Boolean,
    onQueryChange: (String) -> Unit,
    onActivated: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(active) {
        if (active) {
            focusRequester.requestFocus()
            keyboard?.show()
            val imm = context.getSystemService(InputMethodManager::class.java)
            view.post {
                imm?.showSoftInput(view.findFocus() ?: view, InputMethodManager.SHOW_IMPLICIT)
            }
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                    if (state.isFocused) onActivated()
                }
                .semantics { contentDescription = "Search apps on glasses" },
        singleLine = true,
        label = { Text("Search glasses apps") },
        placeholder = { Text("Type here to filter the glasses launcher") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
            KeyboardActions(
                onSearch = {
                    keyboard?.hide()
                    focusManager.clearFocus()
                },
            ),
    )
}

@Composable
private fun CompanionAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(XrTokens.MinTarget),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PhoneTrackpad(viewModel: ControllerViewModel) {
    val padCursor by viewModel.cursorUv.collectAsState()
    var padPressed by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Trackpad", style = MaterialTheme.typography.titleMedium)
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(XrTokens.TrackpadHeight)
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
}
