package com.karthik.batguard

import android.app.Application
import com.karthik.batguard.alerts.AlertManager
import com.karthik.batguard.audio.GuardRuntimeState
import com.karthik.batguard.audio.UltrasonicEngine
import com.karthik.batguard.data.db.BatGuardDatabase
import com.karthik.batguard.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BatGuardApp : Application() {

    lateinit var database: BatGuardDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var alertManager: AlertManager
        private set

    private val _guardState = MutableStateFlow(GuardRuntimeState())
    val guardState: StateFlow<GuardRuntimeState> = _guardState.asStateFlow()

    var activeEngine: UltrasonicEngine? = null

    fun publishGuardState(state: GuardRuntimeState) {
        _guardState.value = state
    }

    override fun onCreate() {
        super.onCreate()
        database = BatGuardDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        alertManager = AlertManager(this)
    }
}
