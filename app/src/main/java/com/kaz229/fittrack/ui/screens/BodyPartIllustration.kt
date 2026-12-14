package com.kaz229.fittrack.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.kaz229.fittrack.data.Labels

/** Les zones de la silhouette, dessinées chacune en sourdine ou en couleur. */
private enum class Zone { HEAD, NECK, SHOULDERS, CHEST, WAIST, UPPER_ARMS, FOREARMS, HIPS, THIGHS, CALVES }

/** Quelle zone allumer pour chaque partie du corps du catalogue. */
private fun zonesFor(bodyPart: String?): Set<Zone> = when (bodyPart) {
    "neck" -> setOf(Zone.NECK)
    "shoulders" -> setOf(Zone.SHOULDERS)
    "chest" -> setOf(Zone.CHEST)
    "back" -> setOf(Zone.CHEST, Zone.WAIST)
    "waist" -> setOf(Zone.WAIST)
    "upper arms" -> setOf(Zone.UPPER_ARMS)
    "lower arms" -> setOf(Zone.FOREARMS)
    "upper legs" -> setOf(Zone.THIGHS)
    "lower legs" -> setOf(Zone.CALVES)
    else -> emptySet()
}

/**
 * Une silhouette de face, géométrique, où la partie travaillée ressort dans la
 * couleur forte. Le dos se distingue des pectoraux par la colonne tracée au milieu ;
 * le cardio, par un cœur posé sur la poitrine.
 *
 * Dessinée sur une grille de 40 × 64 : elle garde ses proportions à toutes les tailles.
 */
@Composable
fun BodyPartIllustration(
    bodyPart: String?,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary,
    muted: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
) {
    val lit = zonesFor(bodyPart)
    val gap = MaterialTheme.colorScheme.surface
    Canvas(
        modifier = modifier.semantics {
            contentDescription = bodyPart?.let { "Silhouette : ${Labels.bodyPart(it)}" } ?: "Silhouette"
        },
    ) {
        // Mise à l'échelle de la grille 40 × 64, centrée dans la zone disponible
        val unit = minOf(size.width / 40f, size.height / 64f)
        val left = (size.width - 40f * unit) / 2f
        val top = (size.height - 64f * unit) / 2f
        fun x(v: Float) = left + v * unit
        fun y(v: Float) = top + v * unit
        fun color(zone: Zone) = if (zone in lit) accent else muted

        fun block(zone: Zone, x0: Float, y0: Float, x1: Float, y1: Float, r: Float = 1.6f) =
            drawRoundRect(
                color = color(zone),
                topLeft = Offset(x(x0), y(y0)),
                size = Size((x1 - x0) * unit, (y1 - y0) * unit),
                cornerRadius = CornerRadius(r * unit),
            )

        drawCircle(color(Zone.HEAD), radius = 4.6f * unit, center = Offset(x(20f), y(6f)))
        block(Zone.NECK, 18.2f, 10.2f, 21.8f, 13.4f, 0.8f)
        drawCircle(color(Zone.SHOULDERS), radius = 3.4f * unit, center = Offset(x(11.4f), y(16.4f)))
        drawCircle(color(Zone.SHOULDERS), radius = 3.4f * unit, center = Offset(x(28.6f), y(16.4f)))
        block(Zone.CHEST, 13.4f, 13.6f, 26.6f, 22.4f, 2.4f)
        block(Zone.WAIST, 14.6f, 23.2f, 25.4f, 32.2f)
        block(Zone.UPPER_ARMS, 7.4f, 19f, 11.2f, 28.4f)
        block(Zone.UPPER_ARMS, 28.8f, 19f, 32.6f, 28.4f)
        block(Zone.FOREARMS, 6.4f, 29.2f, 10.2f, 38.6f)
        block(Zone.FOREARMS, 29.8f, 29.2f, 33.6f, 38.6f)
        block(Zone.HIPS, 14.2f, 33f, 25.8f, 36.4f)
        block(Zone.THIGHS, 14.2f, 37.2f, 19.5f, 49.4f, 2f)
        block(Zone.THIGHS, 20.5f, 37.2f, 25.8f, 49.4f, 2f)
        block(Zone.CALVES, 14.8f, 50.2f, 19.1f, 62.4f, 2f)
        block(Zone.CALVES, 20.9f, 50.2f, 25.2f, 62.4f, 2f)

        when (bodyPart) {
            // La colonne : on lit un dos, pas un torse vu de face
            "back" -> drawLine(
                color = gap,
                start = Offset(x(20f), y(14.6f)),
                end = Offset(x(20f), y(31.4f)),
                strokeWidth = 1.2f * unit,
            )
            // Le sillon entre les deux pectoraux
            "chest" -> drawLine(
                color = gap,
                start = Offset(x(20f), y(14.4f)),
                end = Offset(x(20f), y(21.6f)),
                strokeWidth = 0.9f * unit,
            )
            "cardio" -> heart(Offset(x(20f), y(18.6f)), 5.2f * unit, accent, gap, unit)
        }
    }
}

/** Un cœur plein cerné du fond, pour qu'il se détache de la poitrine. */
private fun DrawScope.heart(center: Offset, w: Float, fill: Color, ring: Color, unit: Float) {
    val path = Path().apply {
        moveTo(center.x, center.y + w * 0.62f)
        cubicTo(center.x - w * 1.1f, center.y - w * 0.05f, center.x - w * 0.55f, center.y - w * 0.85f, center.x, center.y - w * 0.32f)
        cubicTo(center.x + w * 0.55f, center.y - w * 0.85f, center.x + w * 1.1f, center.y - w * 0.05f, center.x, center.y + w * 0.62f)
        close()
    }
    drawPath(path, ring, style = Stroke(width = 1.4f * unit))
    drawPath(path, fill)
}
