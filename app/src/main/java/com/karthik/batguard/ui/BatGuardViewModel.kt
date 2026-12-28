package com.karthik.batguard.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.karthik.batguard.BatGuardApp
import com.karthik.batguard.audio.GuardRuntimeState
import com.karthik.batguard.data.db.MotionEventEntity
import com.karthik.batguard.data.settings.BatGuardSettings
import com.karthik.batguard.data.settings.ThemeMode
import com.karthik.batguard.service.BatGuardService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class BatGuardViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BatGuardApp
    private val settingsRepo = app.settingsRepository
    private val eventDao = app.database.motionEventDao()

    val guardState: StateFlow<GuardRuntimeState> = app.guardState

    val isAlarmActive: StateFlow<Boolean> = app.alertManager.isAlarmActive

    val settings: StateFlow<BatGuardSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BatGuardSettings())

    val events: StateFlow<List<MotionEventEntity>> = eventDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val latestEvent: StateFlow<MotionEventEntity?> = eventDao.observeLatest()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun startGuard(forceSweep: Boolean = false) {
        BatGuardService.startGuard(app, forceSweep = forceSweep)
    }

    fun stopGuard() {
        BatGuardService.stopGuard(app)
    }

    fun recalibrate() {
        BatGuardService.recalibrate(app)
    }

    fun rerunFrequencyTest() {
        BatGuardService.startGuard(app, forceSweep = true)
    }

    fun stopAlarm() {
        BatGuardService.stopAlarm(app)
    }

    fun deleteEvent(event: MotionEventEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            event.photoPath?.let { path ->
                runCatching { File(path).delete() }
            }
            eventDao.deleteById(event.id)
        }
    }

    fun clearAllEvents() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = events.value
            all.forEach { ev ->
                ev.photoPath?.let { path -> runCatching { File(path).delete() } }
            }
            eventDao.deleteAll()
        }
    }

    fun setSensitivity(value: Float) {
        viewModelScope.launch { settingsRepo.setSensitivity(value) }
    }

    fun setAlarmSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAlarmSoundEnabled(enabled) }
    }

    fun setAlarmVolume(volume: Float) {
        viewModelScope.launch { settingsRepo.setAlarmVolume(volume) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setVibrationEnabled(enabled) }
    }

    fun setFlashlightEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setFlashlightEnabled(enabled) }
    }

    fun setSilentNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setSilentNotificationEnabled(enabled) }
    }

    fun setPhotoCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setPhotoCaptureEnabled(enabled) }
    }

    fun setUseFrontCamera(front: Boolean) {
        viewModelScope.launch { settingsRepo.setUseFrontCamera(front) }
    }

    fun setCalibrationDurationSec(sec: Int) {
        viewModelScope.launch { settingsRepo.setCalibrationDurationSec(sec) }
    }

    fun setCooldownDurationSec(sec: Int) {
        viewModelScope.launch { settingsRepo.setCooldownDurationSec(sec) }
    }

    fun setToneVolume(volume: Float) {
        viewModelScope.launch { settingsRepo.setToneVolume(volume) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    }
}
