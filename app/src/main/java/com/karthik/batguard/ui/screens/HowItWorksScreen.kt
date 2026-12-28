package com.karthik.batguard.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.karthik.batguard.ui.theme.BatColors

@Composable
fun HowItWorksScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "How It Works",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Geometric Diagram Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Ultrasonic Reflection Principle",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                AcousticDiagram(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Your phone emits a continuous near-ultrasonic tone (17–20 kHz) and listens for its echo using the microphone. When a room is still, the reflected amplitude and phase remain steady. Movement changes the acoustic path, causing measurable fluctuations above the calibrated baseline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        InfoCard(
            title = "Placement Tips",
            bullets = listOf(
                "Place the phone on a stable surface facing into the open room.",
                "Best detection range is about 1 to 3 meters in a small or medium enclosed room.",
                "Leave the room or stay completely still during the 5-second calibration.",
                "Point the bottom/main speaker and microphone toward the monitored area, unobstructed."
            )
        )

        InfoCard(
            title = "Pet & Animal Notice",
            bullets = listOf(
                "Dogs, cats, and small animals can hear higher frequencies than humans (above 17 kHz).",
                "Keep tone volume moderate and avoid placing the device right next to pets."
            ),
            accentBorder = true
        )

        InfoCard(
            title = "Honest Limitations",
            bullets = listOf(
                "Best range is 1–3 meters in a small room; large open spaces reduce echo strength.",
                "BatGuard detects acoustic movement disturbance only — it cannot identify a person or distinguish pets from people.",
                "Ceiling fans, oscillating fans, air vents, or curtains moving in a draft can cause false alerts.",
                "Phone speaker and microphone frequency response varies by model; some hardware attenuates frequencies above 18 kHz."
            )
        )
    }
}

@Composable
private fun AcousticDiagram(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val teal = BatColors.AccentTeal
    val outline = MaterialTheme.colorScheme.outline
    val textMuted = MaterialTheme.colorScheme.onSurfaceVariant

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Phone rectangle on the left
        val phoneW = 28.dp.toPx()
        val phoneH = 54.dp.toPx()
        val phoneX = 18.dp.toPx()
        val phoneY = (h - phoneH) / 2f
        drawRoundRect(
            color = primary,
            topLeft = Offset(phoneX, phoneY),
            size = Size(phoneW, phoneH),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )
        // Speaker dot
        drawCircle(
            color = primary,
            radius = 3.dp.toPx(),
            center = Offset(phoneX + phoneW / 2f, phoneY + phoneH * 0.78f)
        )

        // Emitted ultrasonic arcs
        val origin = Offset(phoneX + phoneW + 6.dp.toPx(), h / 2f)
        for (i in 1..3) {
            val r = (i * 22).dp.toPx()
            drawArc(
                color = primary.copy(alpha = 0.85f - i * 0.2f),
                startAngle = -42f,
                sweepAngle = 84f,
                useCenter = false,
                topLeft = Offset(origin.x - r, origin.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Moving object / person silhouette (simple geometric circle + rounded body)
        val objX = w * 0.62f
        val objY = h * 0.5f
        drawCircle(
            color = teal,
            radius = 10.dp.toPx(),
            center = Offset(objX, objY - 18.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )
        drawRoundRect(
            color = teal,
            topLeft = Offset(objX - 13.dp.toPx(), objY - 4.dp.toPx()),
            size = Size(26.dp.toPx(), 32.dp.toPx()),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = Stroke(width = 2.dp.toPx())
        )

        // Reflected dashed wave returning to phone
        drawLine(
            color = teal.copy(alpha = 0.8f),
            start = Offset(objX - 18.dp.toPx(), objY + 8.dp.toPx()),
            end = Offset(phoneX + phoneW + 10.dp.toPx(), phoneY + phoneH * 0.25f),
            strokeWidth = 1.8.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        )

        // Wall line on the right
        val wallX = w - 18.dp.toPx()
        drawLine(
            color = textMuted.copy(alpha = 0.6f),
            start = Offset(wallX, 14.dp.toPx()),
            end = Offset(wallX, h - 14.dp.toPx()),
            strokeWidth = 3.dp.toPx()
        )

        // Bounding room floor line
        drawLine(
            color = outline,
            start = Offset(12.dp.toPx(), h - 14.dp.toPx()),
            end = Offset(wallX, h - 14.dp.toPx()),
            strokeWidth = 1.dp.toPx()
        )
    }
}

@Composable
private fun InfoCard(
    title: String,
    bullets: List<String>,
    accentBorder: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (accentBorder) BatColors.WarningAmber.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            bullets.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
