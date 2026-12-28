package com.karthik.batguard

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.karthik.batguard.ui.BatGuardViewModel
import com.karthik.batguard.ui.screens.EventsScreen
import com.karthik.batguard.ui.screens.HomeScreen
import com.karthik.batguard.ui.screens.HowItWorksScreen
import com.karthik.batguard.ui.screens.LiveMonitorScreen
import com.karthik.batguard.ui.screens.SettingsScreen
import com.karthik.batguard.ui.theme.BatGuardTheme

private enum class BatTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Outlined.Shield),
    MONITOR("monitor", "Monitor", Icons.Outlined.GraphicEq),
    EVENTS("events", "Events", Icons.Outlined.History),
    SETTINGS("settings", "Settings", Icons.Outlined.Settings),
    HOW_IT_WORKS("guide", "Guide", Icons.Outlined.HelpOutline)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BatGuardRoot()
        }
    }
}

@Composable
private fun BatGuardRoot(vm: BatGuardViewModel = viewModel()) {
    val guardState by vm.guardState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val events by vm.events.collectAsStateWithLifecycle()
    val latestEvent by vm.latestEvent.collectAsStateWithLifecycle()
    val isAlarmActive by vm.isAlarmActive.collectAsStateWithLifecycle()

    BatGuardTheme(themeMode = settings.themeMode) {
        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    BatTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavHost(
                    navController = navController,
                    startDestination = BatTab.HOME.route
                ) {
                    composable(BatTab.HOME.route) {
                        HomeScreen(
                            guardState = guardState,
                            settings = settings,
                            latestEvent = latestEvent,
                            isAlarmActive = isAlarmActive,
                            onStartGuard = { vm.startGuard(forceSweep = false) },
                            onStopGuard = { vm.stopGuard() },
                            onRecalibrate = { vm.recalibrate() },
                            onStopAlarm = { vm.stopAlarm() },
                            onOpenEvents = {
                                navController.navigate(BatTab.EVENTS.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                    composable(BatTab.MONITOR.route) {
                        LiveMonitorScreen(
                            guardState = guardState,
                            settings = settings,
                            onSensitivityChange = vm::setSensitivity
                        )
                    }
                    composable(BatTab.EVENTS.route) {
                        EventsScreen(
                            events = events,
                            onDeleteEvent = vm::deleteEvent,
                            onClearAll = vm::clearAllEvents
                        )
                    }
                    composable(BatTab.SETTINGS.route) {
                        SettingsScreen(
                            settings = settings,
                            onSensitivityChange = vm::setSensitivity,
                            onAlarmSoundChange = vm::setAlarmSoundEnabled,
                            onAlarmVolumeChange = vm::setAlarmVolume,
                            onVibrationChange = vm::setVibrationEnabled,
                            onFlashlightChange = vm::setFlashlightEnabled,
                            onSilentNotificationChange = vm::setSilentNotificationEnabled,
                            onPhotoCaptureChange = vm::setPhotoCaptureEnabled,
                            onUseFrontCameraChange = vm::setUseFrontCamera,
                            onCalibrationDurationChange = vm::setCalibrationDurationSec,
                            onCooldownDurationChange = vm::setCooldownDurationSec,
                            onToneVolumeChange = vm::setToneVolume,
                            onThemeModeChange = vm::setThemeMode,
                            onRerunFrequencyTest = { vm.rerunFrequencyTest() },
                            onRecalibrate = { vm.recalibrate() }
                        )
                    }
                    composable(BatTab.HOW_IT_WORKS.route) {
                        HowItWorksScreen()
                    }
                }
            }
        }
    }
}
