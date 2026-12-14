package com.kaz229.fittrack.data.treadmill

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** Les autorisations Bluetooth à demander, qui dépendent de la version d'Android. */
object BlePermissions {
    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            // Avant Android 12, la recherche Bluetooth passe par la localisation
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun granted(context: Context): Boolean = required().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

/**
 * La liaison Bluetooth avec un tapis FTMS : recherche, connexion, abonnement aux
 * mesures et envoi des commandes.
 *
 * Android n'accepte qu'une opération GATT à la fois : lectures, abonnements et
 * écritures passent par une file, chacune attendant la confirmation de la précédente.
 * Le décodage des octets, lui, vit dans [TreadmillDataParser] et ses voisins.
 *
 * Les appels supposent les autorisations de [BlePermissions] accordées : l'écran ne
 * propose rien tant qu'elles ne le sont pas.
 */
@SuppressLint("MissingPermission")
class TreadmillBle(private val context: Context) {

    /** Un appareil trouvé à la recherche. [ftms] : il s'annonce comme machine de fitness. */
    data class Found(val address: String, val name: String, val ftms: Boolean, val rssi: Int)

    enum class Link { IDLE, SCANNING, CONNECTING, READY, RECONNECTING, DISCONNECTED }

    /** Ce que le tapis a dit de lui à la connexion. */
    data class Info(
        val name: String,
        val features: FtmsFeatures? = null,
        val speedRange: SettingRange? = null,
        val inclinationRange: SettingRange? = null,
        val hasControlPoint: Boolean = false,
        val hasHeartRate: Boolean = false,
    )

    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter get() = manager?.adapter
    private val handler = Handler(Looper.getMainLooper())

    val isSupported: Boolean
        get() = adapter != null &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    val isEnabled: Boolean get() = adapter?.isEnabled == true

    private val _devices = MutableStateFlow<List<Found>>(emptyList())
    val devices: StateFlow<List<Found>> = _devices

    private val _link = MutableStateFlow(Link.IDLE)
    val link: StateFlow<Link> = _link

    private val _info = MutableStateFlow<Info?>(null)
    val info: StateFlow<Info?> = _info

    private val _data = MutableSharedFlow<TreadmillData>(extraBufferCapacity = 64)
    val data: SharedFlow<TreadmillData> = _data

    private val _heartRate = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val heartRate: SharedFlow<Int> = _heartRate

    /** Messages pour l'écran : état du tapis, réponses aux commandes, erreurs. */
    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events: SharedFlow<String> = _events

    private val _controlGranted = MutableStateFlow(false)
    val controlGranted: StateFlow<Boolean> = _controlGranted

    /** Les dernières trames reçues, en hexadécimal : de quoi ajuster le décodage. */
    private val _rawLog = MutableStateFlow<List<String>>(emptyList())
    val rawLog: StateFlow<List<String>> = _rawLog

    // --- Recherche -----------------------------------------------------------

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name ?: return
            val advertisesFtms = result.scanRecord?.serviceUuids
                ?.any { it.uuid == FtmsUuids.FITNESS_MACHINE } == true
            // Les tapis FitShow (« FS-xxxxxx ») n'annoncent pas toujours le service
            val found = Found(
                address = result.device.address,
                name = name,
                ftms = advertisesFtms || name.startsWith("FS-"),
                rssi = result.rssi,
            )
            _devices.update { list ->
                (list.filterNot { it.address == found.address } + found)
                    .sortedWith(compareByDescending<Found> { it.ftms }.thenByDescending { it.rssi })
            }
        }

        override fun onScanFailed(errorCode: Int) {
            _events.tryEmit("Recherche Bluetooth impossible (code $errorCode)")
            _link.value = Link.IDLE
        }
    }

    fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        _devices.value = emptyList()
        _link.value = Link.SCANNING
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, scanCallback)
    }

    fun stopScan() {
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        if (_link.value == Link.SCANNING) _link.value = Link.IDLE
    }

    // --- Connexion -----------------------------------------------------------

    private var gatt: BluetoothGatt? = null
    private var device: BluetoothDevice? = null
    private var userDisconnect = false
    private var reconnectAttempts = 0

    fun connect(address: String) {
        stopScan()
        val target = adapter?.getRemoteDevice(address) ?: return
        device = target
        userDisconnect = false
        reconnectAttempts = 0
        _controlGranted.value = false
        _link.value = Link.CONNECTING
        openGatt(target)
    }

    private fun openGatt(target: BluetoothDevice) {
        gatt?.close()
        gatt = target.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    /** Coupe la liaison. Le tapis, lui, continue de tourner : seul lui peut s'arrêter. */
    fun disconnect() {
        userDisconnect = true
        handler.removeCallbacksAndMessages(null)
        clearQueue()
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
        _controlGranted.value = false
        _link.value = Link.IDLE
    }

    // --- Commandes -----------------------------------------------------------

    /**
     * Envoie une commande au tapis. La première demande d'abord la main : un tapis FTMS
     * refuse toute consigne tant qu'on ne l'a pas obtenue.
     */
    fun send(command: ByteArray) {
        val controlPoint = gatt?.getService(FtmsUuids.FITNESS_MACHINE)
            ?.getCharacteristic(FtmsUuids.CONTROL_POINT)
        if (controlPoint == null) {
            _events.tryEmit("Ce tapis ne se pilote pas depuis l'application")
            return
        }
        if (!_controlGranted.value) enqueue(Op.Write(controlPoint, FtmsControl.requestControl()))
        enqueue(Op.Write(controlPoint, command))
    }

    // --- File des opérations GATT -------------------------------------------

    private sealed interface Op {
        class Read(val characteristic: BluetoothGattCharacteristic) : Op
        class Subscribe(val characteristic: BluetoothGattCharacteristic, val indicate: Boolean) : Op
        class Write(val characteristic: BluetoothGattCharacteristic, val value: ByteArray) : Op
        data object Ready : Op
    }

    private val queue = ArrayDeque<Op>()
    private var busy = false

    private fun enqueue(op: Op) {
        synchronized(queue) { queue.addLast(op) }
        drive()
    }

    private fun clearQueue() = synchronized(queue) {
        queue.clear()
        busy = false
    }

    private fun drive() {
        val current = gatt ?: return
        val op = synchronized(queue) {
            if (busy || queue.isEmpty()) return
            busy = true
            queue.removeFirst()
        }
        val started = runCatching { execute(current, op) }.getOrDefault(false)
        // Une opération qui n'a pas pu partir n'aura pas de rappel : on passe à la suivante
        if (!started) completeOp()
    }

    private fun completeOp() {
        synchronized(queue) { busy = false }
        drive()
    }

    @Suppress("DEPRECATION")
    private fun execute(gatt: BluetoothGatt, op: Op): Boolean = when (op) {
        is Op.Read -> gatt.readCharacteristic(op.characteristic)
        is Op.Subscribe -> {
            gatt.setCharacteristicNotification(op.characteristic, true)
            val descriptor = op.characteristic.getDescriptor(FtmsUuids.CLIENT_CONFIG)
            val value = if (op.indicate) {
                BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            } else {
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            }
            when {
                descriptor == null -> false
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                    gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
                else -> {
                    descriptor.value = value
                    gatt.writeDescriptor(descriptor)
                }
            }
        }
        is Op.Write -> {
            log(op.characteristic.uuid, "→", op.value)
            val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(op.characteristic, op.value, type) == BluetoothStatusCodes.SUCCESS
            } else {
                op.characteristic.writeType = type
                op.characteristic.value = op.value
                gatt.writeCharacteristic(op.characteristic)
            }
        }
        Op.Ready -> {
            _link.value = Link.READY
            false
        }
    }

    // --- Rappels du Bluetooth -----------------------------------------------

    private val callback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    reconnectAttempts = 0
                    handler.post { gatt.discoverServices() }
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    gatt.close()
                    if (this@TreadmillBle.gatt === gatt) this@TreadmillBle.gatt = null
                    clearQueue()
                    _controlGranted.value = false
                    val target = device
                    if (!userDisconnect && target != null && reconnectAttempts < MAX_RECONNECTS) {
                        reconnectAttempts++
                        _link.value = Link.RECONNECTING
                        handler.postDelayed({ if (!userDisconnect) openGatt(target) }, RECONNECT_DELAY_MS)
                    } else if (!userDisconnect) {
                        _link.value = Link.DISCONNECTED
                        _events.tryEmit("Connexion au tapis perdue")
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val ftms = gatt.getService(FtmsUuids.FITNESS_MACHINE)
            if (ftms == null) {
                _events.tryEmit("Cet appareil ne propose pas le service Fitness Machine")
                disconnect()
                return
            }
            val heartRate = gatt.getService(FtmsUuids.HEART_RATE)
                ?.getCharacteristic(FtmsUuids.HEART_RATE_MEASUREMENT)
            val controlPoint = ftms.getCharacteristic(FtmsUuids.CONTROL_POINT)
            _info.value = Info(
                name = gatt.device.name ?: "Tapis",
                hasControlPoint = controlPoint != null,
                hasHeartRate = heartRate != null,
            )

            fun characteristic(uuid: UUID) = ftms.getCharacteristic(uuid)
            characteristic(FtmsUuids.FEATURE)?.let { enqueue(Op.Read(it)) }
            characteristic(FtmsUuids.SPEED_RANGE)?.let { enqueue(Op.Read(it)) }
            characteristic(FtmsUuids.INCLINATION_RANGE)?.let { enqueue(Op.Read(it)) }
            characteristic(FtmsUuids.TREADMILL_DATA)?.let { enqueue(Op.Subscribe(it, indicate = false)) }
            characteristic(FtmsUuids.MACHINE_STATUS)?.let { enqueue(Op.Subscribe(it, indicate = false)) }
            controlPoint?.let { enqueue(Op.Subscribe(it, indicate = true)) }
            heartRate?.let { enqueue(Op.Subscribe(it, indicate = false)) }
            enqueue(Op.Ready)
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS) onRead(characteristic.uuid, value)
            completeOp()
        }

        @Deprecated("Remplacé à partir d'Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            if (status == BluetoothGatt.GATT_SUCCESS) onRead(characteristic.uuid, characteristic.value ?: ByteArray(0))
            completeOp()
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) _events.tryEmit("Commande non transmise au tapis")
            completeOp()
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            completeOp()
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            onChanged(characteristic.uuid, value)
        }

        @Deprecated("Remplacé à partir d'Android 13")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            onChanged(characteristic.uuid, characteristic.value ?: return)
        }
    }

    private fun onRead(uuid: UUID, value: ByteArray) {
        log(uuid, "lu", value)
        when (uuid) {
            FtmsUuids.FEATURE -> _info.update { it?.copy(features = FtmsFeatures.parse(value)) }
            FtmsUuids.SPEED_RANGE -> _info.update { it?.copy(speedRange = SettingRange.parseSpeed(value)) }
            FtmsUuids.INCLINATION_RANGE ->
                _info.update { it?.copy(inclinationRange = SettingRange.parseInclination(value)) }
        }
    }

    private fun onChanged(uuid: UUID, value: ByteArray) {
        when (uuid) {
            FtmsUuids.TREADMILL_DATA -> {
                log(uuid, "←", value)
                TreadmillDataParser.parse(value)?.let { _data.tryEmit(it) }
            }
            FtmsUuids.HEART_RATE_MEASUREMENT -> parseHeartRate(value)?.let { _heartRate.tryEmit(it) }
            FtmsUuids.MACHINE_STATUS -> {
                log(uuid, "←", value)
                describeMachineStatus(value)?.let { _events.tryEmit(it) }
                // 0xFF : le tapis a repris la main, il faudra la redemander
                if (value.isNotEmpty() && (value[0].toInt() and 0xFF) == 0xFF) _controlGranted.value = false
            }
            FtmsUuids.CONTROL_POINT -> {
                log(uuid, "←", value)
                val response = ControlResponse.parse(value) ?: return
                when {
                    response.requestOpCode == FtmsControl.REQUEST_CONTROL ->
                        _controlGranted.value = response.result == ControlResult.SUCCESS
                    response.result != ControlResult.SUCCESS -> _events.tryEmit(response.result.message)
                }
                if (response.result == ControlResult.NOT_PERMITTED) _controlGranted.value = false
                if (response.requestOpCode == FtmsControl.REQUEST_CONTROL &&
                    response.result != ControlResult.SUCCESS
                ) {
                    _events.tryEmit("Le tapis refuse d'être piloté : ${response.result.message.lowercase()}")
                }
            }
        }
    }

    private fun log(uuid: UUID, direction: String, value: ByteArray) {
        val time = LocalTime.now().format(TIME)
        val short = uuid.toString().substring(4, 8).uppercase()
        val line = "$time  $short $direction ${value.toHex()}"
        _rawLog.update { (it + line).takeLast(RAW_LOG_SIZE) }
    }

    companion object {
        private const val MAX_RECONNECTS = 5
        private const val RECONNECT_DELAY_MS = 2_000L
        private const val RAW_LOG_SIZE = 40
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
    }
}
