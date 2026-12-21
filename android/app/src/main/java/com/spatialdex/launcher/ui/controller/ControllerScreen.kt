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

@Composable
fun ControllerScreen(viewModel: ControllerViewModel) {
    val conn by viewModel.connection.collectAsState()
    val pose by viewModel.pose.collectAsState()
    val brightness by viewModel.brightness.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Spatial DeX — Milestone 1", style = MaterialTheme.typography.headlineSmall)
        Text("USB: ${conn.connectionPhase}  attached=${conn.usbAttached}  sdk=${conn.sdkHandleAlive}")
        Text("Display: ${if (conn.displayAvailable) "available" else "unavailable"}")
        if (!conn.displayAvailable && conn.connectionPhase != ConnectionPhase.Disconnected) {
            Text("Glasses display not detected on Presentation path.")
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