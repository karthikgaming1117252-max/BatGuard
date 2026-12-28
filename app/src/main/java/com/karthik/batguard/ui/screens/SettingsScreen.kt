package com.karthik.batguard.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.karthik.batguard.data.settings.BatGuardSettings
import com.karthik.batguard.data.settings.ThemeMode
import com.karthik.batguard.dsp.FrequencySelector
import com.karthik.batguard.ui.theme.BatColors
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: BatGuardSettings,
    onSensitivityChange: (Float) -> Unit,
    onAlarmSoundChange: (Boolean) -> Unit,
    onAlarmVolumeChange: (Float) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onFlashlightChange: (Boolean) -> Unit,
    onSilentNotificationChange: (Boolean) -> Unit,
    onPhotoCaptureChange: (Boolean) -> Unit,
    onUseFrontCameraChange: (Boolean) -> Unit,
    onCalibrationDurationChange: (Int) -> Unit,
    onCooldownDurationChange: (Int) -> Unit,
    onToneVolumeChange: (Float) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onRerunFrequencyTest: () -> Unit,
    onRecalibrate: () -> Unit
) {
    val context = LocalContext.current
    var showCameraRationale by remember { mutableStateOf(false) }
    var cameraDeniedHint by remember { mutableStateOf(false) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraDeniedHint = false
            onPhotoCaptureChange(true)
        } else {
            cameraDeniedHint = true
            onPhotoCaptureChange(false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Detection & Sensitivity
        SettingsSection(title = "Detection") {
            SliderSetting(
                title = "Motion Sensitivity",
                valueLabel = "${(settings.sensitivity * 100).roundToInt()}%",
                value = settings.sensitivity,
                range = 0.1f..1.0f,
                onValueChange = onSensitivityChange
            )
            SliderSetting(
                title = "Ultrasonic Tone Volume",
                valueLabel = "${(settings.toneVolume * 100).roundToInt()}%",
                value = settings.toneVolume,
                range = 0.05f..0.9f,
                onValueChange = onToneVolumeChange
            )
            SliderSetting(
                title = "Calibration Duration",
                valueLabel = "${settings.calibrationDurationSec}s",
                value = settings.calibrationDurationSec.toFloat(),
                range = 3f..15f,
                steps = 11,
                onValueChange = { onCalibrationDurationChange(it.roundToInt()) }
            )
            SliderSetting(
                title = "Alert Cooldown",
                valueLabel = "${settings.cooldownDurationSec}s",
                value = settings.cooldownDurationSec.toFloat(),
                range = 3f..60f,
                onValueChange = { onCooldownDurationChange(it.roundToInt()) }
            )
        }

        // Ultrasonic Calibration & Frequency
        SettingsSection(title = "Ultrasonic Frequency") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Selected Frequency",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = settings.selectedFrequencyHz?.let { FrequencySelector.formatKhz(it) }
                        ?: "Not tested yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRerunFrequencyTest,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Outlined.GraphicEq, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Re-run frequency test")
                }
                OutlinedButton(
                    onClick = onRecalibrate,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Recalibrate")
                }
            }
        }

        // Alert Actions
        SettingsSection(title = "Alert Type & Response") {
            SwitchSetting(
                title = "Alarm Sound",
                subtitle = "Play an audible security siren on detection",
                checked = settings.alarmSoundEnabled,
                onCheckedChange = onAlarmSoundChange
            )
            if (settings.alarmSoundEnabled) {
                SliderSetting(
                    title = "Alarm Volume",
                    valueLabel = "${(settings.alarmVolume * 100).roundToInt()}%",
                    value = settings.alarmVolume,
                    range = 0.1f..1.0f,
                    onValueChange = onAlarmVolumeChange
                )
            }
            SwitchSetting(
                title = "Vibration",
                subtitle = "Pulse device vibration on alert",
                checked = settings.vibrationEnabled,
                onCheckedChange = onVibrationChange
            )
            SwitchSetting(
                title = "Flashlight Strobe",
                subtitle = "Pulse camera torch during alert",
                checked = settings.flashlightEnabled,
                onCheckedChange = onFlashlightChange
            )
            SwitchSetting(
                title = "Notification Alert",
                subtitle = "Post an event notification on detection",
                checked = settings.silentNotificationEnabled,
                onCheckedChange = onSilentNotificationChange
            )
        }

        // Camera Capture
        SettingsSection(title = "Photo Capture") {
            SwitchSetting(
                title = "Capture Photo on Alert",
                subtitle = "Take one photo when motion is confirmed",
                checked = settings.photoCaptureEnabled,
                onCheckedChange = { enable ->
                    if (!enable) {
                        onPhotoCaptureChange(false)
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            onPhotoCaptureChange(true)
                        } else {
                            showCameraRationale = true
                        }
                    }
                }
            )
            if (cameraDeniedHint) {
                Text(
                    text = "Camera permission was denied. Photo capture remains disabled.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BatColors.WarningAmber
                )
            }
            if (settings.photoCaptureEnabled) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Camera Lens",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !settings.useFrontCamera,
                        onClick = { onUseFrontCameraChange(false) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text("Back")
                    }
                    SegmentedButton(
                        selected = settings.useFrontCamera,
                        onClick = { onUseFrontCameraChange(true) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text("Front")
                    }
                }
            }
        }

        // Theme
        SettingsSection(title = "Appearance") {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                val modes = listOf(
                    ThemeMode.DARK to "Dark",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.SYSTEM to "System"
                )
                modes.forEachIndexed { idx, (mode, label) ->
                    SegmentedButton(
                        selected = settings.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = modes.size)
                    ) {
                        Text(label)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Designed and developed by KARTHIK",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        )
    }

    if (showCameraRationale) {
        AlertDialog(
            onDismissRequest = { showCameraRationale = false },
            title = { Text("Camera Permission Needed") },
            text = {
                Text("Camera access is used only to capture a single photo when motion is confirmed. Photos are stored locally on your device.")
            },
            confirmButton = {
                Button(onClick = {
                    showCameraRationale = false
                    cameraLauncher.launch(Manifest.permission.CAMERA)
                }) {
                    Text("Allow Camera")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCameraRationale = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderSetting(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}
