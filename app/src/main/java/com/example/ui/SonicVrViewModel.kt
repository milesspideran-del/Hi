package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ComfortSettingsRepository
import com.example.game.audio.SonicSynthAudio
import com.example.game.input.QuestInputTracker
import com.example.game.model.ComfortSettings
import com.example.game.model.MotionTelemetry
import com.example.game.model.ZoneCatalog
import com.example.game.physics.RenderSnapshot
import com.example.game.physics.SonicWorldEngine
import com.example.game.render.GlbModelLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface AppScreen {
    data object Hub : AppScreen
    data class Playing(val zoneId: String) : AppScreen
}

class SonicVrViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = ComfortSettingsRepository(application)
    val inputTracker = QuestInputTracker(application)
    private val audio = SonicSynthAudio()
    private val engine = SonicWorldEngine("sakura_forest")

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (application.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        application.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    val comfortSettings: StateFlow<ComfortSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, ComfortSettings())

    private val _screen = MutableStateFlow<AppScreen>(AppScreen.Hub)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _telemetry = MutableStateFlow(MotionTelemetry())
    val telemetry: StateFlow<MotionTelemetry> = _telemetry.asStateFlow()

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _showComfortDrawer = MutableStateFlow(false)
    val showComfortDrawer: StateFlow<Boolean> = _showComfortDrawer.asStateFlow()

    private val _customGlbLabel = MutableStateFlow("Bundled: sonic_character.glb")
    val customGlbLabel: StateFlow<String> = _customGlbLabel.asStateFlow()

    @Volatile
    private var customGlbVersion: Int = 0
    @Volatile
    private var customGlbBytes: ByteArray? = null

    private var hudSyncAccum = 0f

    init {
        inputTracker.start()
        viewModelScope.launch {
            comfortSettings.collect { settings ->
                audio.enabled = settings.soundEnabled
            }
        }
    }

    fun startZone(zoneId: String) {
        engine.loadZone(zoneId)
        _isPaused.value = false
        _showComfortDrawer.value = false
        _telemetry.value = engine.telemetry
        _screen.value = AppScreen.Playing(zoneId)
    }

    fun restartZone() {
        engine.resetRun()
        _isPaused.value = false
        _telemetry.value = engine.telemetry
    }

    fun startNextZone() {
        val currentId = (_screen.value as? AppScreen.Playing)?.zoneId ?: "sakura_forest"
        val idx = ZoneCatalog.zones.indexOfFirst { it.id == currentId }
        val next = ZoneCatalog.zones[(idx + 1) % ZoneCatalog.zones.size]
        startZone(next.id)
    }

    fun exitToHub() {
        _isPaused.value = false
        _showComfortDrawer.value = false
        _screen.value = AppScreen.Hub
    }

    fun togglePause() {
        _isPaused.value = !_isPaused.value
    }

    fun toggleComfortDrawer() {
        _showComfortDrawer.value = !_showComfortDrawer.value
    }

    fun recenterHead() {
        inputTracker.recenterHead()
    }

    fun updateComfortSettings(transform: (ComfortSettings) -> ComfortSettings) {
        viewModelScope.launch {
            settingsRepo.update(transform)
        }
    }

    fun currentRenderSnapshot(): RenderSnapshot = engine.renderSnapshot

    fun setRailCollisionBounds(halfWidth: Float, height: Float) {
        engine.setRailCollisionBounds(halfWidth, height)
    }

    fun isStereoVrMode(): Boolean = comfortSettings.value.stereoVrMode

    fun currentCustomGlb(): Pair<Int, ByteArray?> = customGlbVersion to customGlbBytes

    fun importCustomGlb(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val bytes = runCatching {
                app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null || !GlbModelLoader.isValidGlbHeader(bytes)) {
                _customGlbLabel.value = "Invalid file — choose a binary .glb (glTF 2.0) model"
                return@launch
            }
            val parsed = GlbModelLoader.loadFromBytes(bytes, 1.48f, "custom.glb")
            if (parsed == null) {
                _customGlbLabel.value = "Could not read meshes from .glb file"
                return@launch
            }
            val fileName = resolveFileName(uri) ?: "custom_model.glb"
            customGlbBytes = bytes
            customGlbVersion++
            _customGlbLabel.value = "Custom: $fileName (${parsed.totalTriangles} tris)"
        }
    }

    fun resetCustomGlb() {
        customGlbBytes = null
        customGlbVersion++
        _customGlbLabel.value = "Bundled: sonic_character.glb"
    }

    private fun resolveFileName(uri: Uri): String? {
        return runCatching {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }

    fun onRenderFrameTick(dt: Float) {
        if (_screen.value !is AppScreen.Playing || _isPaused.value) return
        val settings = comfortSettings.value
        val inputs = inputTracker.sample(dt, useGyro = settings.gyroTrackingEnabled)

        val events = engine.step(
            leftHand = inputs.leftHand,
            rightHand = inputs.rightHand,
            headYawDeg = inputs.headYawDeg,
            headPitchDeg = inputs.headPitchDeg,
            comfort = settings,
            quickJumpPulse = inputs.jumpPulse,
            quickBoostHold = inputs.boostHeld,
            quickSpinHold = inputs.spinHeld,
            quickHomingPulse = inputs.homingPulse,
            quickStompPulse = inputs.stompPulse,
            dt = dt,
            quickGripHold = inputs.gripHeld,
            quickBrakeHold = inputs.brakeHeld,
            triggersHeld = inputs.triggersHeld
        )

        if (events.ringCollected) audio.playRing()
        if (events.railGrindTick) {
            audio.playGrindTick()
            pulseHaptic(12L, 85)
        }
        events.footstepSurface?.let { audio.playFootstep(it) }
        if (events.lightDashActivated) {
            audio.playLightDash()
            pulseHaptic(28L, 160)
        }
        if (events.jumped) {
            audio.playJump()
            pulseHaptic(18L, 110)
        }
        if (events.boostActivated) {
            audio.playBoost()
            pulseHaptic(45L, 210)
        }
        if (events.spinDashLaunched) {
            audio.playSpinDash()
            pulseHaptic(40L, 220)
        }
        if (events.homingTriggered) {
            audio.playHoming()
            pulseHaptic(22L, 170)
        }
        if (events.stompTriggered) {
            audio.playStomp()
            pulseHaptic(55L, 240)
        }
        if (events.targetSmashed) {
            audio.playSmash()
            pulseHaptic(32L, 200)
        }
        if (events.springBounced) {
            audio.playSpring()
            pulseHaptic(25L, 160)
        }
        if (events.hazardHit) {
            audio.playHazard()
            pulseHaptic(75L, 255)
        }
        if (events.goalReached) {
            audio.playGoal()
            pulseHaptic(90L, 255)
        }

        hudSyncAccum += dt
        if (hudSyncAccum >= 0.032f || events.goalReached) {
            hudSyncAccum = 0f
            _telemetry.value = engine.telemetry
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean = inputTracker.onKeyEvent(event)

    fun handleGenericMotionEvent(event: MotionEvent): Boolean = inputTracker.onGenericMotionEvent(event)

    private fun pulseHaptic(durationMs: Long, amplitude: Int) {
        if (!comfortSettings.value.hapticsEnabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        inputTracker.stop()
        audio.release()
    }
}
