package com.kaz229.fittrack.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kaz229.fittrack.data.RestTimer
import kotlinx.coroutines.delay

/** « 1:30 », « 0:05 » : minutes sans zéro devant, secondes sur deux chiffres. */
fun formatRest(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/**
 * Le repos en cours, collé en bas de la séance : le temps qui reste en grand, une
 * barre qui se remplit, et de quoi l'allonger, le raccourcir ou le passer.
 */
@Composable
fun RestTimerBar(
    timer: RestTimer,
    onAdjust: (deltaSeconds: Int) -> Unit,
    onSkip: () -> Unit,
    onOver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer) {
        while (true) {
            now = System.currentTimeMillis()
            if (timer.isOver(now)) {
                onOver()
                break
            }
            delay(200)
        }
    }
    val remaining = timer.remainingSeconds(now)
    val onAccent = MaterialTheme.colorScheme.onPrimaryContainer

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = onAccent,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "REPOS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                    )
                    Text(
                        text = formatRest(remaining),
                        // Chiffres tabulaires : le compteur ne danse pas d'une seconde à l'autre
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-1).sp,
                        ),
                        modifier = Modifier.semantics {
                            contentDescription = "Repos, ${remaining} secondes restantes"
                        },
                    )
                }
                val buttonColors = ButtonDefaults.outlinedButtonColors(contentColor = onAccent)
                val border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                    brush = androidx.compose.ui.graphics.SolidColor(onAccent.copy(alpha = 0.4f)),
                )
                OutlinedButton(
                    onClick = { onAdjust(-RestTimer.STEP_SECONDS) },
                    colors = buttonColors,
                    border = border,
                ) { Text("−15") }
                OutlinedButton(
                    onClick = { onAdjust(RestTimer.STEP_SECONDS) },
                    colors = buttonColors,
                    border = border,
                    modifier = Modifier.padding(start = 6.dp),
                ) { Text("+15") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(onAccent.copy(alpha = 0.2f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(timer.elapsedFraction(now))
                            .background(onAccent),
                    )
                }
                TextButton(
                    onClick = onSkip,
                    colors = ButtonDefaults.textButtonColors(contentColor = onAccent),
                ) { Text("Passer") }
            }
        }
    }
}
