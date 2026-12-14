package com.kaz229.fittrack.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaz229.fittrack.data.treadmill.BlePermissions
import com.kaz229.fittrack.data.treadmill.TreadmillBle
import com.kaz229.fittrack.data.treadmill.TreadmillSnapshot
import com.kaz229.fittrack.ui.RecordingStats
import com.kaz229.fittrack.ui.TreadmillTargets
import com.kaz229.fittrack.ui.TreadmillViewModel
import com.kaz229.fittrack.ui.formatDistance
import com.kaz229.fittrack.ui.formatDuration
import com.kaz229.fittrack.ui.formatPaceFromSpeed
import com.kaz229.fittrack.ui.formatSpeed
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Séance sur tapis connecté : on trouve le tapis, on s'y connecte, et la séance
 * s'enregistre seconde par seconde dès que la courroie tourne.
 */
@Composable
fun TreadmillScreen(
    viewModel: TreadmillViewModel,
    onSaved: (sessionId: Long?) -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val link by viewModel.ble.link.collectAsStateWithLifecycle()
    val devices by viewModel.ble.devices.collectAsStateWithLifecycle()
    val info by viewModel.ble.info.collectAsStateWithLifecycle()
    val controlGranted by viewModel.ble.controlGranted.collectAsStateWithLifecycle()
    val rawLog by viewModel.ble.rawLog.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val targets by viewModel.targets.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()

    var permissionsGranted by remember { mutableStateOf(BlePermissions.granted(context)) }
    var bluetoothOn by remember { mutableStateOf(viewModel.ble.isEnabled) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissionsGranted = BlePermissions.granted(context) }
    val enableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { bluetoothOn = viewModel.ble.isEnabled }

    var finishDialog by remember { mutableStateOf(false) }
    var leaveDialog by remember { mutableStateOf(false) }

    // L'écran reste allumé : on le regarde de loin, en courant
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Quitter en pleine séance perdrait l'enregistrement : on demande d'abord
    BackHandler(enabled = stats.started) { leaveDialog = true }

    val connected = link == TreadmillBle.Link.READY || link == TreadmillBle.Link.RECONNECTING

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        message?.let { text ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = text, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::dismissMessage) { Text("OK") }
                    }
                }
            }
        }

        when {
            !viewModel.ble.isSupported -> item {
                InfoCard("Ce téléphone n'a pas de Bluetooth basse consommation : impossible de se connecter au tapis.")
            }
            !permissionsGranted -> item {
                InfoCard(
                    text = "Pour trouver ton tapis, FitTrack a besoin d'accéder au Bluetooth. " +
                        "Rien d'autre que les mesures du tapis ne transite.",
                    action = "Autoriser le Bluetooth",
                    onAction = { permissionLauncher.launch(BlePermissions.required()) },
                )
            }
            !bluetoothOn && !connected -> item {
                InfoCard(
                    text = "Le Bluetooth est désactivé.",
                    action = "Activer le Bluetooth",
                    onAction = {
                        enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    },
                )
            }
            connected || stats.started -> {
                item { LiveCard(info?.name, link, snapshot, stats) }
                if (info?.hasControlPoint == true) {
                    item {
                        ControlCard(
                            snapshot = snapshot,
                            targets = targets,
                            controlGranted = controlGranted,
                            canIncline = info?.inclinationRange != null ||
                                info?.features?.canSetInclination == true,
                            onStart = viewModel::startBelt,
                            onPause = viewModel::pauseBelt,
                            onStop = viewModel::stopBelt,
                            onSpeedDelta = viewModel::changeSpeed,
                            onSpeedPreset = viewModel::setSpeed,
                            onInclineDelta = viewModel::changeInclination,
                        )
                    }
                }
                item {
                    Button(
                        onClick = { finishDialog = true },
                        enabled = stats.started && !saving,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Terminer et enregistrer") }
                }
                item {
                    OutlinedButton(
                        onClick = { if (stats.started) leaveDialog = true else onLeave() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (stats.started) "Abandonner la séance" else "Se déconnecter") }
                }
            }
            link == TreadmillBle.Link.CONNECTING -> item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 16.dp))
                    Text("Connexion au tapis…")
                }
            }
            else -> {
                item {
                    Text(
                        text = "Allume le tapis et ferme son application : il n'accepte qu'une " +
                            "connexion à la fois.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                item {
                    Button(
                        onClick = viewModel::startScan,
                        enabled = link != TreadmillBle.Link.SCANNING,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (link == TreadmillBle.Link.SCANNING) "Recherche en cours…" else "Rechercher le tapis",
                        )
                    }
                }
                items(devices, key = { it.address }) { device ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.connect(device.address) },
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(text = device.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (device.ftms) "Tapis compatible" else "Appareil Bluetooth",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (device.ftms) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
                if (link == TreadmillBle.Link.IDLE && devices.isEmpty()) {
                    item {
                        Text(
                            text = "Rien trouvé ? Sur Android 11 et moins, la localisation du " +
                                "téléphone doit être activée pour que la recherche Bluetooth marche.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (rawLog.isNotEmpty()) {
            item { RawLogCard(rawLog) }
        }
    }

    if (finishDialog) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { finishDialog = false },
            title = { Text("Enregistrer la séance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${formatDistance(stats.distanceM)} en ${formatDuration(stats.movingSeconds)}" +
                            " · ${stats.kcal.roundToInt()} kcal",
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Note (facultatif)") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        finishDialog = false
                        viewModel.save(note.trim(), onSaved)
                    },
                ) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { finishDialog = false }) { Text("Continuer") } },
        )
    }

    if (leaveDialog) {
        AlertDialog(
            onDismissRequest = { leaveDialog = false },
            title = { Text("Abandonner la séance ?") },
            text = { Text("Ce qui a été enregistré sera perdu. Le tapis, lui, continue de tourner.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        leaveDialog = false
                        onLeave()
                    },
                ) { Text("Abandonner") }
            },
            dismissButton = { TextButton(onClick = { leaveDialog = false }) { Text("Rester") } },
        )
    }
}

@Composable
private fun InfoCard(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text)
            action?.let { Button(onClick = onAction) { Text(it) } }
        }
    }
}

/** Ce qu'on regarde en courant : l'allure en gros, le reste autour. */
@Composable
private fun LiveCard(
    name: String?,
    link: TreadmillBle.Link,
    snapshot: TreadmillSnapshot,
    stats: RecordingStats,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = when {
                    link == TreadmillBle.Link.RECONNECTING -> "Connexion perdue, reconnexion…"
                    !stats.started -> "${name ?: "Tapis"} connecté · l'enregistrement démarre quand la courroie tourne"
                    snapshot.speedKmh <= 0.3 -> "En pause"
                    else -> "Enregistrement en cours"
                },
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = formatPaceFromSpeed(snapshot.speedKmh),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(text = formatSpeed(snapshot.speedKmh), style = MaterialTheme.typography.titleMedium)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                LiveStat("Distance", formatDistance(stats.distanceM))
                LiveStat("Temps", formatDuration(stats.movingSeconds))
                LiveStat("Calories", "${stats.kcal.roundToInt()} kcal")
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                LiveStat(
                    "Inclinaison",
                    snapshot.inclinePercent?.let { String.format(Locale.FRENCH, "%.1f %%", it) } ?: "–",
                )
                LiveStat("Cardio", snapshot.heartRate?.let { "$it bpm" } ?: "–")
            }
        }
    }
}

@Composable
private fun LiveStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelMedium)
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Piloter le tapis : marche / pause / arrêt, vitesse et inclinaison. */
@Composable
private fun ControlCard(
    snapshot: TreadmillSnapshot,
    targets: TreadmillTargets,
    controlGranted: Boolean,
    canIncline: Boolean,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onSpeedDelta: (Double) -> Unit,
    onSpeedPreset: (Double) -> Unit,
    onInclineDelta: (Double) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Piloter le tapis",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = onStart, modifier = Modifier.weight(1f)) { Text("Démarrer") }
                FilledTonalButton(onClick = onPause, modifier = Modifier.weight(1f)) { Text("Pause") }
                Button(
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text("Arrêt") }
            }

            StepperRow(
                label = "Vitesse",
                value = formatSpeed(targets.speedKmh ?: snapshot.speedKmh),
                onMinus = { onSpeedDelta(-0.5) },
                onPlus = { onSpeedDelta(0.5) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(4.0, 6.0, 8.0, 10.0).forEach { speed ->
                    OutlinedButton(
                        onClick = { onSpeedPreset(speed) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) { Text("${speed.toInt()}") }
                }
            }
            if (canIncline) {
                StepperRow(
                    label = "Inclinaison",
                    value = String.format(
                        Locale.FRENCH,
                        "%.0f %%",
                        targets.inclinePercent ?: snapshot.inclinePercent ?: 0.0,
                    ),
                    onMinus = { onInclineDelta(-1.0) },
                    onPlus = { onInclineDelta(1.0) },
                )
            }
            Text(
                text = (if (controlGranted) "" else "La première commande demande la main au tapis. ") +
                    "La clé de sécurité reste ton arrêt d'urgence : si la connexion est perdue, " +
                    "le tapis garde sa vitesse.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, modifier = Modifier.weight(1f))
        OutlinedButton(onClick = onMinus) { Text("−") }
        Text(
            text = value,
            modifier = Modifier.padding(horizontal = 12.dp),
            fontWeight = FontWeight.SemiBold,
        )
        OutlinedButton(onClick = onPlus) { Text("+") }
    }
}

/** Les trames brutes reçues du tapis, à copier pour ajuster le décodage. */
@Composable
private fun RawLogCard(lines: List<String>) {
    var expanded by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Diagnostic : trames du tapis",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Masquer" else "Voir") }
            }
            if (expanded) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(lines.joinToString("\n"))) }) {
                    Text("Copier")
                }
                lines.takeLast(15).forEach {
                    Text(
                        text = it,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
