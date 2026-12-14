package com.kaz229.fittrack.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kaz229.fittrack.data.FitTrackRepository
import com.kaz229.fittrack.data.treadmill.FtmsControl
import com.kaz229.fittrack.data.treadmill.SettingRange
import com.kaz229.fittrack.data.treadmill.TreadmillBle
import com.kaz229.fittrack.data.treadmill.TreadmillRecorder
import com.kaz229.fittrack.data.treadmill.TreadmillSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Ce que l'enregistrement en cours a compté jusqu'ici. */
data class RecordingStats(
    val started: Boolean = false,
    val movingSeconds: Int = 0,
    val distanceM: Double = 0.0,
    val kcal: Double = 0.0,
)

/** Les consignes envoyées au tapis, pour que les boutons + / − partent de la bonne valeur. */
data class TreadmillTargets(
    val speedKmh: Double? = null,
    val inclinePercent: Double? = null,
)

/**
 * La séance sur tapis connecté : liaison Bluetooth, enregistrement et pilotage.
 *
 * Il vit le temps de l'écran du tapis. L'enregistrement démarre tout seul dès que la
 * courroie tourne, et ne compte que les secondes où elle tourne.
 */
class TreadmillViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FitTrackRepository.get(application)
    val ble = TreadmillBle(application)

    private val _snapshot = MutableStateFlow(TreadmillSnapshot())
    val snapshot: StateFlow<TreadmillSnapshot> = _snapshot

    private val _stats = MutableStateFlow(RecordingStats())
    val stats: StateFlow<RecordingStats> = _stats

    private val _targets = MutableStateFlow(TreadmillTargets())
    val targets: StateFlow<TreadmillTargets> = _targets

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving

    private var recorder: TreadmillRecorder? = null
    private var lastFrameAt = 0L

    init {
        viewModelScope.launch {
            ble.data.collect { data ->
                _snapshot.update { it.update(data) }
                lastFrameAt = SystemClock.elapsedRealtime()
            }
        }
        viewModelScope.launch {
            ble.heartRate.collect { bpm -> _snapshot.update { it.copy(heartRate = bpm) } }
        }
        viewModelScope.launch { ble.events.collect { _message.value = it } }
        viewModelScope.launch {
            recorder = TreadmillRecorder(repository.currentWeightKg())
            while (isActive) {
                delay(1_000)
                tick()
            }
        }
    }

    private fun tick() {
        val current = recorder ?: return
        if (lastFrameAt == 0L) return
        val silence = (SystemClock.elapsedRealtime() - lastFrameAt) / 1000.0
        if (current.tick(_snapshot.value, silence)) {
            _stats.value = RecordingStats(
                started = true,
                movingSeconds = current.movingSeconds,
                distanceM = current.distanceM,
                kcal = current.kcal,
            )
        }
    }

    // --- Liaison -------------------------------------------------------------

    fun startScan() {
        ble.startScan()
        // Une recherche qui ne s'arrête pas vide la batterie : 15 secondes suffisent
        viewModelScope.launch {
            delay(SCAN_DURATION_MS)
            ble.stopScan()
        }
    }

    fun connect(address: String) = ble.connect(address)

    fun dismissMessage() {
        _message.value = null
    }

    // --- Pilotage ------------------------------------------------------------

    private val speedRange: SettingRange
        get() = ble.info.value?.speedRange ?: SettingRange.FALLBACK_SPEED

    private val inclinationRange: SettingRange
        get() = ble.info.value?.inclinationRange ?: SettingRange.FALLBACK_INCLINATION

    fun startBelt() = ble.send(FtmsControl.start())

    fun pauseBelt() = ble.send(FtmsControl.pause())

    fun stopBelt() = ble.send(FtmsControl.stop())

    /** Règle la vitesse, ramenée dans ce que le tapis accepte. */
    fun setSpeed(kmh: Double) {
        val target = speedRange.clamp(kmh)
        _targets.update { it.copy(speedKmh = target) }
        ble.send(FtmsControl.setSpeed(target))
    }

    /** + / − : part de la dernière consigne, ou de la vitesse réelle s'il n'y en a pas. */
    fun changeSpeed(delta: Double) {
        val base = _targets.value.speedKmh ?: _snapshot.value.speedKmh
        setSpeed(base + delta)
    }

    fun changeInclination(delta: Double) {
        val base = _targets.value.inclinePercent ?: _snapshot.value.inclinePercent ?: 0.0
        val target = inclinationRange.clamp(base + delta)
        _targets.update { it.copy(inclinePercent = target) }
        ble.send(FtmsControl.setInclination(target))
    }

    // --- Fin de séance -------------------------------------------------------

    /** Enregistre la séance, coupe la liaison, puis rappelle [onSaved]. */
    fun save(note: String, onSaved: (Long?) -> Unit) {
        val current = recorder ?: return onSaved(null)
        if (_saving.value) return
        _saving.value = true
        viewModelScope.launch {
            val id = repository.saveTreadmillSession(current, note)
            ble.disconnect()
            _saving.value = false
            onSaved(id)
        }
    }

    override fun onCleared() {
        ble.disconnect()
    }

    companion object {
        private const val SCAN_DURATION_MS = 15_000L
    }
}
