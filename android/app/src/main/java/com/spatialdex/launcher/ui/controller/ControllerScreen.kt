package com.spatialdex.launcher.ui.controller

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spatialdex.launcher.domain.ConnectionPhase
import com.spatialdex.launcher.domain.MediaPlaybackPhase
import androidx.compose.ui.platform.LocalContext
import com.spatialdex.launcher.spatial.DisplayDiscovery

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
    val targetDisplay = DisplayDiscovery.findPresentationDisplay(context)

    LaunchedEffect(conn.isReady) {
        if (conn.isReady) {
            viewModel.onSessionReady(context)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Spatial DeX — Milestone 2", style = MaterialTheme.typography.headlineSmall)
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
                    "If Samsung asks to open DeX, tap Cancel — DeX can steal HDMI and crash spatial mode. " +
                    "Prefer DeX off; keep this app in the foreground on the phone. " +
                    "Faint app icons in a corner are usually Samsung/VITURE phone mirroring—not this scene.",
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
            ) {
                Icon(
                    imageVector =
                        if (media.phase == MediaPlaybackPhase.Playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (media.phase == MediaPlaybackPhase.Playing) "Pause" else "Play",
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
            Text("3D panel + head tracking (experimental)")
            Switch(
                checked = spatialMode,
                onCheckedChange = viewModel::onSpatialModeChange,
            )
        }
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
        Text(
            "roll ${"%.1f".format(pose.rollDeg)}°  pitch ${"%.1f".format(pose.pitchDeg)}°  " +
                "yaw ${"%.1f".format(pose.yawDeg)}°  [${pose.source}]",
        )
        Button(onClick = viewModel::onRecenter) {
            Text("Recenter View")
        }
        Text("Brightness ${brightness.level}${if (brightness.pending) " …" else ""}")
        Slider(
            value = brightness.level.toFloat(),
            onValueChange = { viewModel.onBrightnessChange(it.toInt()) },
            valueRange = 0f..8f,
            steps = 7,
            modifier = Modifier.fillMaxWidth(),
        )
        if (conn.connectionPhase == ConnectionPhase.AwaitingPermission) {
            Button(onClick = viewModel::onRequestUsbPermission) {
                Text("Grant USB permission")
            }
        }
    }
}