package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.game.model.ComfortSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.comfortDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sonic_vr_comfort_prefs"
)

class ComfortSettingsRepository(private val context: Context) {

    private object Keys {
        val STEREO_VR_MODE = booleanPreferencesKey("stereo_vr_mode")
        val VIGNETTE_STRENGTH = floatPreferencesKey("vignette_strength")
        val HORIZON_LOCK = booleanPreferencesKey("horizon_lock")
        val HEAD_STEER_SENSITIVITY = floatPreferencesKey("head_steer_sensitivity")
        val GYRO_TRACKING = booleanPreferencesKey("gyro_tracking")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val THIRD_PERSON_GLB = booleanPreferencesKey("third_person_glb")
    }

    val settingsFlow: Flow<ComfortSettings> = context.comfortDataStore.data.map { prefs ->
        ComfortSettings(
            stereoVrMode = prefs[Keys.STEREO_VR_MODE] ?: false,
            vignetteStrength = prefs[Keys.VIGNETTE_STRENGTH] ?: 0.72f,
            horizonLockEnabled = prefs[Keys.HORIZON_LOCK] ?: true,
            headSteeringSensitivity = prefs[Keys.HEAD_STEER_SENSITIVITY] ?: 1.15f,
            gyroTrackingEnabled = prefs[Keys.GYRO_TRACKING] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            thirdPersonGlb = prefs[Keys.THIRD_PERSON_GLB] ?: true
        )
    }

    suspend fun update(transform: (ComfortSettings) -> ComfortSettings) {
        context.comfortDataStore.edit { prefs ->
            val current = ComfortSettings(
                stereoVrMode = prefs[Keys.STEREO_VR_MODE] ?: false,
                vignetteStrength = prefs[Keys.VIGNETTE_STRENGTH] ?: 0.72f,
                horizonLockEnabled = prefs[Keys.HORIZON_LOCK] ?: true,
                headSteeringSensitivity = prefs[Keys.HEAD_STEER_SENSITIVITY] ?: 1.15f,
                gyroTrackingEnabled = prefs[Keys.GYRO_TRACKING] ?: true,
                soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
                hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
                thirdPersonGlb = prefs[Keys.THIRD_PERSON_GLB] ?: true
            )
            val next = transform(current)
            prefs[Keys.STEREO_VR_MODE] = next.stereoVrMode
            prefs[Keys.VIGNETTE_STRENGTH] = next.vignetteStrength
            prefs[Keys.HORIZON_LOCK] = next.horizonLockEnabled
            prefs[Keys.HEAD_STEER_SENSITIVITY] = next.headSteeringSensitivity
            prefs[Keys.GYRO_TRACKING] = next.gyroTrackingEnabled
            prefs[Keys.SOUND_ENABLED] = next.soundEnabled
            prefs[Keys.HAPTICS_ENABLED] = next.hapticsEnabled
            prefs[Keys.THIRD_PERSON_GLB] = next.thirdPersonGlb
        }
    }
}
