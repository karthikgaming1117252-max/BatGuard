package com.karthik.batguard.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.karthik.batguard.audio.GuardRuntimeState
import com.karthik.batguard.audio.GuardStatus
import com.karthik.batguard.data.db.MotionEventEntity
import com.karthik.batguard.data.settings.BatGuardSettings
import com.karthik.batguard.dsp.FrequencySelector
import com.karthik.batguard.ui.components.SonarVisual
import com.karthik.batguard.ui.theme.BatColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    guardState: GuardRuntimeState,
    settings: BatGuardSettings,
    latestEvent: MotionEventEntity?,
    isAlarmActive: Boolean,
    onStartGuard: () -> Unit,
    onStopGuard: () -> Unit,
    onRecalibrate: () -> Unit,
    onStopAlarm: () -> Unit,
    onOpenEvents: () -> Unit
) {
    val context = LocalContext.current
    var showMicRationale by remember { mutableStateOf(false) }
    var micDeniedBanner by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            micDeniedBanner = false
            onStartGuard()
        } else {
            micDeniedBanner = true
        }
    }

    fun requestPermissionsAndStart() {
        val micGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!micGranted) {
            showMicRationale = true
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                return
            }
        }
        onStartGuard()
    }

    val isRunning = guardState.status != GuardStatus.IDLE && guardState.status != GuardStatus.ERROR

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header + Status Chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "BatGuard",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Ultrasonic Room Motion Guard",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusPill(status = guardState.status)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Big Stop Alarm button when alarm is active
        if (isAlarmActive || guardState.status == GuardStatus.ALARM) {
            Button(
                onClick = onStopAlarm,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BatColors.AlertRed,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Icon(Icons.Outlined.NotificationsOff, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "STOP ALARM",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Error or Calibration warning banners
        if (micDeniedBanner) {
            WarningCard(
                title = "Microphone Permission Required",
                message = "BatGuard needs microphone access to listen for ultrasonic reflections. Grant RECORD_AUDIO in system settings to enable guarding."
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (guardState.status == GuardStatus.ERROR && guardState.errorMessage != null) {
            WarningCard(
                title = "Detection Stopped",
                message = guardState.errorMessage
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (guardState.status == GuardStatus.CALIBRATION_FAILED && guardState.calibrationWarning != null) {
            WarningCard(
                title = "Calibration Failed",
                message = guardState.calibrationWarning,
                actionLabel = "Retry Calibration",
                onAction = onRecalibrate
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (settings.weakUltrasonicWarning || guardState.telemetry.weakUltrasonicWarning) {
            WarningCard(
                title = "Weak Ultrasonic Support",
                message = "This device's speaker or microphone has low sensitivity above 17 kHz (best SNR: ${
                    String.format(Locale.US, "%.1f", guardState.telemetry.snrDb)
                } dB). Detection range may be reduced; try a lower frequency in Settings."
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Calm Sonar Visual driven by real telemetry
        SonarVisual(
            status = guardState.status,
            motionScore = guardState.telemetry.motionScore,
            threshold = guardState.telemetry.threshold,
            calibrationRemainingSec = guardState.calibrationRemainingSec,
            sweepProgress = guardState.sweepProgress,
            cooldownRemainingSec = guardState.cooldownRemainingSec
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Key metrics row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard(
                label = "Frequency",
                value = if (settings.selectedFrequencyHz != null || isRunning) {
                    val hz = if (isRunning) guardState.selectedFrequencyHz else (settings.selectedFrequencyHz ?: 18500)
                    FrequencySelector.formatKhz(hz)
                } else {
                    "Auto-sweep"
                },
                modifier = Modifier.weight(1f)
            )
            MetricCard(
                label = "Live Motion",
                value = String.format(
                    Locale.US,
                    "%.2f / %.2f",
                    guardState.telemetry.motionScore,
                    guardState.telemetry.threshold
                ),
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Last Event card
        Card(
            onClick = onOpenEvents,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Last Event",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (latestEvent == null) {
                    Text(
                        text = "No motion events recorded yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    val dateStr = SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault())
                        .format(Date(latestEvent.timestampMs))
                    Text(
                        text = "$dateStr • Score ${String.format(Locale.US, "%.2f", latestEvent.motionScore)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${FrequencySelector.formatKhz(latestEvent.frequencyHz)} • Sensitivity ${(latestEvent.sensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Primary Start / Stop Guard button
        Button(
            onClick = {
                if (isRunning) onStopGuard() else requestPermissionsAndStart()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                contentColor = if (isRunning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(
                imageVector = if (isRunning) Icons.Outlined.Stop else Icons.Outlined.Shield,
                contentDescription = null
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isRunning) "Stop Guard" else "Start Guard",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Recalibrate button
        OutlinedButton(
            onClick = {
                if (isRunning) {
                    onRecalibrate()
                } else {
                    requestPermissionsAndStart()
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Recalibrate Room")
        }
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            title = { Text("Microphone Access Needed") },
            text = {
                Text(
                    "BatGuard emits a near-ultrasonic tone from your speaker and listens with the microphone to detect changes in room reflections. Audio is processed locally in real time and is never recorded or uploaded."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showMicRationale = false
                    val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        perms.add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    permissionLauncher.launch(perms.toTypedArray())
                }) {
                    Text("Allow & Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun StatusPill(status: GuardStatus) {
    val (label, color) = when (status) {
        GuardStatus.IDLE -> "Idle" to MaterialTheme.colorScheme.onSurfaceVariant
        GuardStatus.TESTING_FREQUENCY -> "Testing Frequency" to BatColors.WarningAmber
        GuardStatus.CALIBRATING -> "Calibrating" to BatColors.WarningAmber
        GuardStatus.CALIBRATION_FAILED -> "Calibration Failed" to BatColors.AlertRed
        GuardStatus.GUARDING -> "Guarding" to BatColors.SuccessGreen
        GuardStatus.MOTION_DETECTED -> "Motion Detected" to BatColors.AlertRed
        GuardStatus.ALARM -> "Alarm" to BatColors.AlertRed
        GuardStatus.COOLDOWN -> "Cooldown" to BatColors.AccentTeal
        GuardStatus.ERROR -> "Error" to BatColors.AlertRed
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun MetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun WarningCard(
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = BatColors.WarningAmber.copy(alpha = 0.10f)
        ),
        border = BorderStroke(1.dp, BatColors.WarningAmber.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = BatColors.WarningAmber
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onAction,
                    border = BorderStroke(1.dp, BatColors.WarningAmber.copy(alpha = 0.6f))
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
