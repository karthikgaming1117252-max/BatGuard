package com.karthik.batguard.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.karthik.batguard.audio.GuardStatus
import com.karthik.batguard.ui.theme.BatColors
import java.util.Locale

@Composable
fun SonarVisual(
    status: GuardStatus,
    motionScore: Double,
    threshold: Double,
    calibrationRemainingSec: Int,
    sweepProgress: Float,
    cooldownRemainingSec: Int,
    modifier: Modifier = Modifier
) {
    val ratio = if (threshold > 0.0) (motionScore / threshold).toFloat().coerceIn(0f, 1.35f) else 0f
    val animatedRatio by animateFloatAsState(
        targetValue = if (status == GuardStatus.IDLE || status == GuardStatus.ERROR) 0.12f else ratio,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "sonarRatio"
    )

    val ringColor = when (status) {
        GuardStatus.ALARM, GuardStatus.MOTION_DETECTED -> BatColors.AlertRed
        GuardStatus.CALIBRATING, GuardStatus.TESTING_FREQUENCY -> BatColors.WarningAmber
        GuardStatus.COOLDOWN -> BatColors.AccentTeal
        GuardStatus.ERROR, GuardStatus.CALIBRATION_FAILED -> BatColors.AlertRed
        GuardStatus.GUARDING -> MaterialTheme.colorScheme.primary
        GuardStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }

    Box(
        modifier = modifier.size(220.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(220.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f - 10.dp.toPx()

            // Outer threshold reference ring
            drawCircle(
                color = ringColor.copy(alpha = 0.16f),
                radius = maxRadius,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Middle reference ring
            drawCircle(
                color = ringColor.copy(alpha = 0.12f),
                radius = maxRadius * 0.68f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            // Live data-driven expansion ring
            val liveRadius = (maxRadius * (0.28f + 0.68f * animatedRatio.coerceIn(0f, 1.05f)))
            drawCircle(
                color = ringColor.copy(alpha = (0.12f + 0.22f * animatedRatio).coerceIn(0.08f, 0.40f)),
                radius = liveRadius,
                center = center
            )
            drawCircle(
                color = ringColor.copy(alpha = (0.45f + 0.50f * animatedRatio).coerceIn(0.3f, 1f)),
                radius = liveRadius,
                center = center,
                style = Stroke(width = 2.5.dp.toPx())
            )

            // Progress arc during frequency sweep or calibration
            if (status == GuardStatus.TESTING_FREQUENCY) {
                val arcSize = Size(maxRadius * 2f, maxRadius * 2f)
                val topLeft = Offset(center.x - maxRadius, center.y - maxRadius)
                drawArc(
                    color = BatColors.WarningAmber,
                    startAngle = -90f,
                    sweepAngle = 360f * sweepProgress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Center emitter dot
            drawCircle(
                color = ringColor,
                radius = 7.dp.toPx(),
                center = center
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val mainValue = when (status) {
                GuardStatus.CALIBRATING -> "${calibrationRemainingSec}s"
                GuardStatus.TESTING_FREQUENCY -> "${(sweepProgress * 100).toInt()}%"
                GuardStatus.COOLDOWN -> "${cooldownRemainingSec}s"
                GuardStatus.IDLE -> "IDLE"
                GuardStatus.ERROR -> "ERR"
                GuardStatus.CALIBRATION_FAILED -> "RETRY"
                else -> String.format(Locale.US, "%.2f", motionScore)
            }
            val subLabel = when (status) {
                GuardStatus.CALIBRATING -> "Stay still"
                GuardStatus.TESTING_FREQUENCY -> "Sweeping"
                GuardStatus.COOLDOWN -> "Cooldown"
                GuardStatus.IDLE -> "Standby"
                GuardStatus.ERROR -> "Stopped"
                GuardStatus.CALIBRATION_FAILED -> "Too noisy"
                else -> "Motion score"
            }
            Text(
                text = mainValue,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
