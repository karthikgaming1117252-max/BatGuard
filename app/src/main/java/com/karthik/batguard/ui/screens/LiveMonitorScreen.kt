package com.karthik.batguard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.karthik.batguard.audio.GuardRuntimeState
import com.karthik.batguard.audio.SignalPoint
import com.karthik.batguard.data.settings.BatGuardSettings
import com.karthik.batguard.dsp.FrequencySelector
import com.karthik.batguard.ui.theme.BatColors
import java.util.Locale

@Composable
fun LiveMonitorScreen(
    guardState: GuardRuntimeState,
    settings: BatGuardSettings,
    onSensitivityChange: (Float) -> Unit
) {
    val t = guardState.telemetry

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Live Monitor",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Real-time Signal Graph Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Motion Score vs Threshold",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = FrequencySelector.formatKhz(guardState.selectedFrequencyHz),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                SignalGraph(
                    history = t.history,
                    currentThreshold = t.threshold,
                    currentBaseline = t.baselineLevel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Line: Motion Score",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Dashed: Threshold",
                        style = MaterialTheme.typography.labelMedium,
                        color = BatColors.AlertRed
                    )
                    Text(
                        text = "Baseline: ${String.format(Locale.US, "%.2f", t.baselineLevel)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = BatColors.AccentTeal
                    )
                }
            }
        }

        // Motion Score Meter
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Motion Meter",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${String.format(Locale.US, "%.2f", t.motionScore)} / ${
                            String.format(Locale.US, "%.2f", t.threshold)
                        }",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (t.motionScore >= t.threshold) BatColors.AlertRed else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                val progress = if (t.threshold > 0.0) {
                    (t.motionScore / t.threshold).toFloat().coerceIn(0f, 1f)
                } else 0f
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp),
                    color = if (progress >= 0.95f) BatColors.AlertRed else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }
        }

        // Live Sensitivity Slider
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Live Sensitivity",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${(settings.sensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = settings.sensitivity,
                    onValueChange = onSensitivityChange,
                    valueRange = 0.1f..1.0f
                )
                Text(
                    text = "Higher sensitivity lowers the detection threshold multiplier.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Signal Telemetry Grid
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Signal Telemetry",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TelemetryRow("Signal Strength", String.format(Locale.US, "%.5f", t.signalStrength))
                TelemetryRow("Noise Floor", String.format(Locale.US, "%.5f", t.noiseLevel))
                TelemetryRow("SNR", String.format(Locale.US, "%.1f dB", t.snrDb))
                TelemetryRow("Baseline Level", String.format(Locale.US, "%.2f", t.baselineLevel))
                TelemetryRow("Threshold", String.format(Locale.US, "%.2f", t.threshold))
            }
        }

        // Audio Hardware & Effects Debug Info
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Audio Pipeline Diagnostics",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TelemetryRow("Audio Source", t.audioSourceUsed)
                TelemetryRow("Sample Rate", "${t.sampleRateHz} Hz")
                TelemetryRow(
                    "Effects Status",
                    if (t.disabledEffects.isEmpty()) "Not initialized" else t.disabledEffects.joinToString(", ")
                )
            }
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SignalGraph(
    history: List<SignalPoint>,
    currentThreshold: Double,
    currentBaseline: Double,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outline
    val thresholdColor = BatColors.AlertRed
    val baselineColor = BatColors.AccentTeal

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val maxDataVal = history.maxOfOrNull { maxOf(it.motionScore, it.threshold) } ?: currentThreshold
        val yMax = maxOf(maxDataVal, currentThreshold * 1.25, 4.0).toFloat()

        // Horizontal grid lines
        for (i in 1..3) {
            val y = h * (i / 4f)
            drawLine(
                color = gridColor.copy(alpha = 0.5f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Baseline reference line
        val baseY = (h - (currentBaseline.toFloat() / yMax) * h).coerceIn(0f, h)
        drawLine(
            color = baselineColor.copy(alpha = 0.65f),
            start = Offset(0f, baseY),
            end = Offset(w, baseY),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
        )

        // Threshold reference line
        val threshY = (h - (currentThreshold.toFloat() / yMax) * h).coerceIn(0f, h)
        drawLine(
            color = thresholdColor.copy(alpha = 0.85f),
            start = Offset(0f, threshY),
            end = Offset(w, threshY),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
        )

        if (history.size >= 2) {
            val path = Path()
            val stepX = w / (history.size - 1).coerceAtLeast(1)
            history.forEachIndexed { idx, pt ->
                val x = idx * stepX
                val y = (h - (pt.motionScore.toFloat() / yMax) * h).coerceIn(0f, h)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
