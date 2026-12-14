package com.kaz229.fittrack.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaz229.fittrack.data.treadmill.PaceAnalysis
import com.kaz229.fittrack.data.treadmill.Split
import com.kaz229.fittrack.ui.formatDistance
import com.kaz229.fittrack.ui.formatDuration
import com.kaz229.fittrack.ui.formatPace
import com.kaz229.fittrack.ui.formatSpeed
import java.util.Locale

/** Le bilan d'allure d'une séance sur tapis connecté : chiffres clés, kilomètres, courbe. */
@Composable
fun PaceAnalysisCard(analysis: PaceAnalysis, modifier: Modifier = Modifier) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Allure",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PaceStat("Distance", formatDistance(analysis.distanceM))
                PaceStat("Temps", formatDuration(analysis.movingSeconds))
                PaceStat("Moyenne", formatPace(analysis.averagePaceSecondsPerKm))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                PaceStat("Meilleure (1 min)", formatPace(analysis.bestPaceSecondsPerKm))
                PaceStat("Vitesse max", formatSpeed(analysis.maxSpeedKmh))
                PaceStat(
                    "FC moyenne",
                    analysis.averageHeartRate?.let { "$it bpm" } ?: "–",
                )
            }
            analysis.averageInclinePercent?.takeIf { it > 0 }?.let {
                Text(
                    text = String.format(Locale.FRENCH, "Inclinaison moyenne : %.1f %%", it),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (analysis.curve.size >= 2) {
                Text(text = "Vitesse au fil de la séance", style = MaterialTheme.typography.labelMedium)
                SpeedCurve(
                    curve = analysis.curve,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                )
            }

            if (analysis.splits.isNotEmpty()) {
                HorizontalDivider()
                Text(text = "Kilomètre par kilomètre", style = MaterialTheme.typography.labelMedium)
                val fastest = analysis.splits.minOf { it.paceSecondsPerKm }
                analysis.splits.forEach { SplitRow(it, isFastest = it.paceSecondsPerKm == fastest) }
            }
        }
    }
}

@Composable
private fun PaceStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SplitRow(split: Split, isFastest: Boolean) {
    val label = if (split.distanceM >= 999.0) {
        "Km ${split.index}"
    } else {
        "Km ${split.index} (${formatDistance(split.distanceM)})"
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            text = formatPace(split.paceSecondsPerKm),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isFastest) FontWeight.Bold else FontWeight.Medium,
            color = if (isFastest) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** La vitesse lissée, en ligne : plus haut = plus vite. */
@Composable
fun SpeedCurve(curve: List<Pair<Int, Double>>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val minSpeed = curve.minOf { it.second }
    val maxSpeed = curve.maxOf { it.second }
    val description = String.format(
        Locale.FRENCH,
        "Courbe de vitesse, de %.1f à %.1f km/h",
        minSpeed,
        maxSpeed,
    )
    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        val lastSecond = curve.last().first.coerceAtLeast(1)
        // Un peu de marge pour qu'une séance à vitesse constante ne colle pas au bord
        val low = (minSpeed - 0.5).coerceAtLeast(0.0)
        val high = maxSpeed + 0.5
        fun x(second: Int) = second.toFloat() / lastSecond * size.width
        fun y(speed: Double) = (size.height - (speed - low) / (high - low) * size.height).toFloat()

        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        val path = Path().apply {
            moveTo(x(curve.first().first), y(curve.first().second))
            curve.drop(1).forEach { (second, speed) -> lineTo(x(second), y(speed)) }
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
    }
}
