package com.karthik.batguard.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "batguard_settings")

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

data class BatGuardSettings(
    val sensitivity: Float = 0.6f,
    val alarmSoundEnabled: Boolean = true,
    val alarmVolume: Float = 0.7f,
    val vibrationEnabled: Boolean = true,
    val flashlightEnabled: Boolean = false,
    val silentNotificationEnabled: Boolean = true,
    val photoCaptureEnabled: Boolean = false,
    val useFrontCamera: Boolean = false,
    val calibrationDurationSec: Int = 5,
    val cooldownDurationSec: Int = 10,
    val toneVolume: Float = 0.35f,
    val selectedFrequencyHz: Int? = null,
    val weakUltrasonicWarning: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.DARK
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val ALARM_SOUND_ENABLED = booleanPreferencesKey("alarm_sound_enabled")
        val ALARM_VOLUME = floatPreferencesKey("alarm_volume")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val FLASHLIGHT_ENABLED = booleanPreferencesKey("flashlight_enabled")
        val SILENT_NOTIFICATION_ENABLED = booleanPreferencesKey("silent_notification_enabled")
        val PHOTO_CAPTURE_ENABLED = booleanPreferencesKey("photo_capture_enabled")
        val USE_FRONT_CAMERA = booleanPreferencesKey("use_front_camera")
        val CALIBRATION_DURATION_SEC = intPreferencesKey("calibration_duration_sec")
        val COOLDOWN_DURATION_SEC = intPreferencesKey("cooldown_duration_sec")
        val TONE_VOLUME = floatPreferencesKey("tone_volume")
        val SELECTED_FREQUENCY_HZ = intPreferencesKey("selected_frequency_hz")
        val WEAK_ULTRASONIC_WARNING = booleanPreferencesKey("weak_ultrasonic_warning")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val settings: Flow<BatGuardSettings> = context.dataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        val theme = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.DARK)
        BatGuardSettings(
            sensitivity = prefs[Keys.SENSITIVITY] ?: 0.6f,
            alarmSoundEnabled = prefs[Keys.ALARM_SOUND_ENABLED] ?: true,
            alarmVolume = prefs[Keys.ALARM_VOLUME] ?: 0.7f,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            flashlightEnabled = prefs[Keys.FLASHLIGHT_ENABLED] ?: false,
            silentNotificationEnabled = prefs[Keys.SILENT_NOTIFICATION_ENABLED] ?: true,
            photoCaptureEnabled = prefs[Keys.PHOTO_CAPTURE_ENABLED] ?: false,
            useFrontCamera = prefs[Keys.USE_FRONT_CAMERA] ?: false,
            calibrationDurationSec = prefs[Keys.CALIBRATION_DURATION_SEC] ?: 5,
            cooldownDurationSec = prefs[Keys.COOLDOWN_DURATION_SEC] ?: 10,
            toneVolume = prefs[Keys.TONE_VOLUME] ?: 0.35f,
            selectedFrequencyHz = prefs[Keys.SELECTED_FREQUENCY_HZ],
            weakUltrasonicWarning = prefs[Keys.WEAK_ULTRASONIC_WARNING] ?: false,
            themeMode = theme
        )
    }

    suspend fun setSensitivity(value: Float) {
        context.dataStore.edit { it[Keys.SENSITIVITY] = value.coerceIn(0.05f, 1.0f) }
    }

    suspend fun setAlarmSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALARM_SOUND_ENABLED] = enabled }
    }

    suspend fun setAlarmVolume(volume: Float) {
        context.dataStore.edit { it[Keys.ALARM_VOLUME] = volume.coerceIn(0.1f, 1.0f) }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setFlashlightEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FLASHLIGHT_ENABLED] = enabled }
    }

    suspend fun setSilentNotificationEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SILENT_NOTIFICATION_ENABLED] = enabled }
    }

    suspend fun setPhotoCaptureEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PHOTO_CAPTURE_ENABLED] = enabled }
    }

    suspend fun setUseFrontCamera(front: Boolean) {
        context.dataStore.edit { it[Keys.USE_FRONT_CAMERA] = front }
    }

    suspend fun setCalibrationDurationSec(sec: Int) {
        context.dataStore.edit { it[Keys.CALIBRATION_DURATION_SEC] = sec.coerceIn(3, 15) }
    }

    suspend fun setCooldownDurationSec(sec: Int) {
        context.dataStore.edit { it[Keys.COOLDOWN_DURATION_SEC] = sec.coerceIn(3, 60) }
    }

    suspend fun setToneVolume(volume: Float) {
        context.dataStore.edit { it[Keys.TONE_VOLUME] = volume.coerceIn(0.05f, 0.9f) }
    }

    suspend fun saveSelectedFrequency(freqHz: Int, weakWarning: Boolean) {
        context.dataStore.edit {
            it[Keys.SELECTED_FREQUENCY_HZ] = freqHz
            it[Keys.WEAK_ULTRASONIC_WARNING] = weakWarning
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }
}
