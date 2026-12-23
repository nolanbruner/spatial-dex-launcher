package com.spatialdex.launcher.ui.controller

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spatialdex.launcher.domain.ConnectionPhase
import androidx.compose.ui.platform.LocalContext
import com.spatialdex.launcher.spatial.DisplayDiscovery

@Composable
fun ControllerScreen(viewModel: ControllerViewModel) {
    val context = LocalContext.current
    val conn by viewModel.connection.collectAsState()
    val pose by viewModel.pose.collectAsState()
    val brightness by viewModel.brightness.collectAsState()
    val targetDisplay = DisplayDiscovery.findPresentationDisplay(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Spatial DeX — Milestone 1", style = MaterialTheme.typography.headlineSmall)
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