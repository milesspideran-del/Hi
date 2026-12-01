package com.example

import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.AppScreen
import com.example.ui.GamePlayScreen
import com.example.ui.SonicVrViewModel
import com.example.ui.ZoneHubScreen
import com.example.ui.theme.SonicVrTheme

class MainActivity : ComponentActivity() {

    private val viewModel: SonicVrViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SonicVrTheme {
                val screen by viewModel.screen.collectAsStateWithLifecycle()
                val comfortSettings by viewModel.comfortSettings.collectAsStateWithLifecycle()
                val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                val isPaused by viewModel.isPaused.collectAsStateWithLifecycle()
                val showComfortDrawer by viewModel.showComfortDrawer.collectAsStateWithLifecycle()
                val customGlbLabel by viewModel.customGlbLabel.collectAsStateWithLifecycle()

                when (screen) {
                    AppScreen.Hub -> {
                        ZoneHubScreen(
                            comfortSettings = comfortSettings,
                            glbModelLabel = customGlbLabel,
                            onImportGlb = viewModel::importCustomGlb,
                            onResetGlb = viewModel::resetCustomGlb,
                            onLaunchZone = { zoneId -> viewModel.startZone(zoneId) },
                            onUpdateSettings = { transform -> viewModel.updateComfortSettings(transform) }
                        )
                    }
                    is AppScreen.Playing -> {
                        GamePlayScreen(
                            telemetry = telemetry,
                            comfortSettings = comfortSettings,
                            isPaused = isPaused,
                            showComfortDrawer = showComfortDrawer,
                            inputTracker = viewModel.inputTracker,
                            snapshotProvider = viewModel::currentRenderSnapshot,
                            stereoProvider = viewModel::isStereoVrMode,
                            customGlbProvider = viewModel::currentCustomGlb,
                            onRailCollisionMeasured = viewModel::setRailCollisionBounds,
                            onFrameTick = viewModel::onRenderFrameTick,
                            onTogglePause = viewModel::togglePause,
                            onToggleComfortDrawer = viewModel::toggleComfortDrawer,
                            onRecenterHead = viewModel::recenterHead,
                            onUpdateSettings = viewModel::updateComfortSettings,
                            onRestartZone = viewModel::restartZone,
                            onNextZone = viewModel::startNextZone,
                            onExitToHub = viewModel::exitToHub
                        )
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (viewModel.handleKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (viewModel.handleGenericMotionEvent(event)) {
            return true
        }
        return super.onGenericMotionEvent(event)
    }
}
