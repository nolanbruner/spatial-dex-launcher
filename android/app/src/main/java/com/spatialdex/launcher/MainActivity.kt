package com.spatialdex.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.spatialdex.launcher.device.GlassesRepository
import com.spatialdex.launcher.media.PanelVideoPlayer
import com.spatialdex.launcher.spatial.FilamentInit
import com.spatialdex.launcher.spatial.SpatialSession
import com.spatialdex.launcher.ui.controller.ControllerScreen
import com.spatialdex.launcher.ui.controller.ControllerViewModel
import com.spatialdex.launcher.ui.theme.ControllerTheme

class MainActivity : ComponentActivity() {

    private val repository by lazy { GlassesRepository(applicationContext, lifecycleScope) }
    private val panelVideoPlayer by lazy { PanelVideoPlayer(applicationContext) }
    private val spatialSession by lazy {
        SpatialSession(this, repository, lifecycleScope, panelVideoPlayer)
    }

    private val viewModel: ControllerViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ControllerViewModel(repository, spatialSession, panelVideoPlayer) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        FilamentInit.ensureLoaded()
        super.onCreate(savedInstanceState)
        spatialSession.start()
        setContent {
            ControllerTheme {
                Surface(Modifier.fillMaxSize()) {
                    ControllerScreen(viewModel)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        spatialSession.onResume()
    }

    override fun onPause() {
        spatialSession.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        spatialSession.stop()
        repository.stop()
        panelVideoPlayer.release()
        super.onDestroy()
    }
}