package com.kaz229.fittrack.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaz229.fittrack.data.ExerciseSet
import com.kaz229.fittrack.data.Progress
import com.kaz229.fittrack.data.ProgressMetric
import com.kaz229.fittrack.data.WeekVolume
import com.kaz229.fittrack.ui.formatVolume
import com.kaz229.fittrack.ui.formatWeight
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)

/** « +7,5 kg », « −2 kg », « = » : le signe d'abord, c'est lui qu'on cherche. */
fun formatGain(kg: Double): String = when {
    kg > 0.0 -> "+${formatWeight(kg)}"
    kg < 0.0 -> "−${formatWeight(-kg)}"
    else -> "stable"
}

/**
 * Courbe de progression d'un exercice : la meilleure valeur de chaque séance, avec
 * le choix entre charge max et 1RM estimé.
 */
@Composable
fun ExerciseProgressCard(history: List<ExerciseSet>, modifier: Modifier = Modifier) {
    var metricName by rememberSaveable { mutableStateOf(ProgressMetric.ONE_REP_MAX.name) }
    val metric = ProgressMetric.valueOf(metricName)
    val points = remember(history, metric) { Progress.exerciseCurve(history, metric) }
    if (points.isEmpty()) return
    val gain = Progress.gain(points)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = metric.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatWeight(points.last().value),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
                if (gain != null) {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        Text(
                            text = formatGain(gain),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (gain >= 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                        Text(
                            text = "en ${points.size} séances",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (points.size >= 2) {
                LineChart(
                    points = points.map { it.value },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .semantics {
                            contentDescription = "${metric.label} : de " +
                                "${formatWeight(points.first().value)} à " +
                                "${formatWeight(points.last().value)}"
                        },
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = LocalDate.ofEpochDay(points.first().epochDay).format(shortDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = LocalDate.ofEpochDay(points.last().epochDay).format(shortDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "La courbe apparaît à la deuxième séance sur cet exercice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressMetric.entries.forEach { option ->
                    FilterChip(
                        selected = option == metric,
                        onClick = { metricName = option.name },
                        label = { Text(option.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * Une ligne sur fond de trois repères, l'aire dessous en dégradé de l'accent et
 * le dernier point marqué : c'est lui qu'on regarde.
 */
@Composable
private fun LineChart(points: List<Double>, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surface
    Canvas(modifier = modifier) {
        val min = points.min()
        val max = points.max()
        // Une courbe plate reste au milieu au lieu de coller au bord
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val padY = 8.dp.toPx()
        val usable = size.height - 2 * padY
        fun x(i: Int) = if (points.size == 1) size.width / 2 else i * size.width / (points.size - 1)
        fun y(v: Double) = padY + usable - ((v - min) / span * usable).toFloat()

        repeat(3) { row ->
            val yy = padY + usable * row / 2f
            drawLine(
                color = grid,
                start = Offset(0f, yy),
                end = Offset(size.width, yy),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
            )
        }

        val line = Path().apply {
            points.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(x(points.lastIndex), size.height)
            lineTo(x(0), size.height)
            close()
        }
        drawPath(
            path = area,
            brush = Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0f))),
        )
        drawPath(
            path = line,
            color = accent,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val last = Offset(x(points.lastIndex), y(points.last()))
        drawCircle(color = accent, radius = 6.dp.toPx(), center = last)
        drawCircle(color = surface, radius = 2.5.dp.toPx(), center = last)
    }
}

/**
 * Volume soulevé semaine par semaine. La semaine en cours est pleine d'accent ; les
 * autres en sourdine, pour qu'on la compare d'un coup d'œil.
 */
@Composable
fun WeeklyVolumeCard(weeks: List<WeekVolume>, modifier: Modifier = Modifier) {
    if (weeks.isEmpty() || weeks.all { it.volumeKg == 0.0 }) return
    // Un lundi matin, la semaine en cours est vide : « 0 kg » ne dirait rien d'utile,
    // on parle de la précédente jusqu'à la première série.
    val focus = if (weeks.last().volumeKg > 0 || weeks.size < 2) weeks.lastIndex else weeks.lastIndex - 1
    val shown = weeks[focus]
    val before = weeks.take(focus).filter { it.volumeKg > 0 }
    val average = before.takeIf { it.isNotEmpty() }?.map { it.volumeKg }?.average()

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (focus == weeks.lastIndex) {
                            "Volume cette semaine"
                        } else {
                            "Volume la semaine dernière"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = formatVolume(shown.volumeKg),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                }
                if (average != null) {
                    val ratio = (shown.volumeKg / average * 100).roundToInt()
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                        Text(
                            text = "$ratio %",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "de ta moyenne d'avant (${formatVolume(average)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            WeekBars(
                values = weeks.map { it.volumeKg },
                highlighted = focus,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .semantics {
                        contentDescription = "Volume des ${weeks.size} dernières semaines"
                    },
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "sem. du ${weeks.first().monday.format(shortDate)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "cette semaine",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WeekBars(values: List<Double>, highlighted: Int, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val track = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier) {
        val max = values.max().takeIf { it > 0 } ?: 1.0
        val gap = 6.dp.toPx()
        val barWidth = (size.width - gap * (values.size - 1)) / values.size
        val radius = CornerRadius(4.dp.toPx())
        values.forEachIndexed { i, v ->
            val left = i * (barWidth + gap)
            val isCurrent = i == highlighted
            if (v == 0.0) {
                // Semaine sans séance : un trait au sol plutôt que rien
                drawRoundRect(
                    color = track,
                    topLeft = Offset(left, size.height - 3.dp.toPx()),
                    size = Size(barWidth, 3.dp.toPx()),
                    cornerRadius = radius,
                )
            } else {
                val h = (v / max * size.height).toFloat().coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = if (isCurrent) accent else muted,
                    topLeft = Offset(left, size.height - h),
                    size = Size(barWidth, h),
                    cornerRadius = radius,
                )
            }
        }
    }
}
