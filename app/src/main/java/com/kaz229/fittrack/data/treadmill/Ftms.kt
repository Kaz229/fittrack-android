package com.kaz229.fittrack.data.treadmill

import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Le protocole Bluetooth FTMS (Fitness Machine Service), tel que le parlent les tapis.
 *
 * Tout ce fichier est du Kotlin pur : il ne connaît ni Android ni le Bluetooth, il
 * transforme des octets en valeurs et des commandes en octets. C'est ce qui permet de
 * le tester sans tapis, et de le corriger à partir d'une simple trame recopiée.
 *
 * Référence : Bluetooth SIG, « Fitness Machine Service 1.0 ». Les valeurs sont en
 * little-endian, avec les résolutions indiquées champ par champ.
 */
object FtmsUuids {
    private fun short(id: Int): UUID =
        UUID.fromString(String.format(Locale.ROOT, "0000%04x-0000-1000-8000-00805f9b34fb", id))

    val FITNESS_MACHINE: UUID = short(0x1826)
    val FEATURE: UUID = short(0x2ACC)
    val TREADMILL_DATA: UUID = short(0x2ACD)
    val TRAINING_STATUS: UUID = short(0x2AD3)
    val SPEED_RANGE: UUID = short(0x2AD4)
    val INCLINATION_RANGE: UUID = short(0x2AD5)
    val CONTROL_POINT: UUID = short(0x2AD9)
    val MACHINE_STATUS: UUID = short(0x2ADA)

    val HEART_RATE: UUID = short(0x180D)
    val HEART_RATE_MEASUREMENT: UUID = short(0x2A37)

    /** Le descripteur qu'on écrit pour s'abonner aux notifications d'une caractéristique. */
    val CLIENT_CONFIG: UUID = short(0x2902)
}

/** Lecture séquentielle d'une trame little-endian. */
internal class LeReader(private val bytes: ByteArray) {
    private var pos = 0

    val remaining: Int get() = bytes.size - pos

    fun has(count: Int): Boolean = remaining >= count

    fun u8(): Int = bytes[pos++].toInt() and 0xFF

    fun u16(): Int = u8() or (u8() shl 8)

    fun s16(): Int = u16().toShort().toInt()

    fun u24(): Int = u16() or (u8() shl 16)

    fun u32(): Long = u16().toLong() or (u16().toLong() shl 16)

    fun skip(count: Int) {
        pos += count
    }
}

/** « 00-20-F4-01 » : la forme sous laquelle nRF Connect affiche les trames. */
fun ByteArray.toHex(): String = joinToString("-") { String.format(Locale.ROOT, "%02X", it) }

/** L'inverse de [toHex], pour écrire les tests à partir d'une trame recopiée. */
fun hexToBytes(hex: String): ByteArray =
    hex.replace("-", "").replace(" ", "").replace("0x", "").chunked(2)
        .map { it.toInt(16).toByte() }.toByteArray()

/**
 * Une notification « Treadmill Data » (0x2ACD) décodée.
 *
 * Chaque champ est null quand la trame ne le porte pas : un tapis peut répartir ses
 * mesures sur plusieurs notifications, et c'est [TreadmillSnapshot] qui les recolle.
 */
data class TreadmillData(
    val flags: Int,
    val speedKmh: Double? = null,
    val averageSpeedKmh: Double? = null,
    val totalDistanceM: Int? = null,
    val inclinePercent: Double? = null,
    val rampAngleDeg: Double? = null,
    val elevationGainM: Double? = null,
    val elevationLossM: Double? = null,
    val totalEnergyKcal: Int? = null,
    val heartRate: Int? = null,
    val met: Double? = null,
    val elapsedSeconds: Int? = null,
    val remainingSeconds: Int? = null,
    val forceOnBeltN: Int? = null,
    val powerW: Int? = null,
    /** Indicateurs que la norme réserve, mais que certains tapis (FitShow) allument quand même. */
    val reservedFlags: Int = 0,
    /** Octets restés en fin de trame après les champs connus : souvent un champ propriétaire. */
    val trailingBytes: Int = 0,
    /** Vrai si la trame s'arrête avant la fin des champs annoncés par ses indicateurs. */
    val truncated: Boolean = false,
)

object TreadmillDataParser {

    private const val MORE_DATA = 1 shl 0
    private const val AVERAGE_SPEED = 1 shl 1
    private const val TOTAL_DISTANCE = 1 shl 2
    private const val INCLINATION = 1 shl 3
    private const val ELEVATION_GAIN = 1 shl 4
    private const val INSTANT_PACE = 1 shl 5
    private const val AVERAGE_PACE = 1 shl 6
    private const val EXPENDED_ENERGY = 1 shl 7
    private const val HEART_RATE = 1 shl 8
    private const val MET = 1 shl 9
    private const val ELAPSED_TIME = 1 shl 10
    private const val REMAINING_TIME = 1 shl 11
    private const val FORCE_AND_POWER = 1 shl 12
    private const val KNOWN_FLAGS = (1 shl 13) - 1

    /** Valeurs que la norme utilise pour dire « non disponible ». */
    private const val S16_UNAVAILABLE = 0x7FFF
    private const val U16_UNAVAILABLE = 0xFFFF

    /**
     * Décode une notification. Ne lève jamais d'exception : une trame courte donne les
     * champs qu'elle contient et [TreadmillData.truncated] à vrai, une trame vide donne null.
     *
     * L'ordre des champs est fixé par la norme ; seul le bit 0 est inversé : à 0, la
     * vitesse instantanée est présente.
     */
    fun parse(bytes: ByteArray): TreadmillData? {
        if (bytes.size < 2) return null
        val reader = LeReader(bytes)
        val flags = reader.u16()
        var data = TreadmillData(flags = flags, reservedFlags = flags and KNOWN_FLAGS.inv() and 0xFFFF)

        fun present(bit: Int) = flags and bit != 0

        // Chaque bloc vérifie qu'il a assez d'octets : sinon on s'arrête là.
        if (!present(MORE_DATA)) {
            if (!reader.has(2)) return data.copy(truncated = true)
            data = data.copy(speedKmh = reader.u16() / 100.0)
        }
        if (present(AVERAGE_SPEED)) {
            if (!reader.has(2)) return data.copy(truncated = true)
            data = data.copy(averageSpeedKmh = reader.u16() / 100.0)
        }
        if (present(TOTAL_DISTANCE)) {
            if (!reader.has(3)) return data.copy(truncated = true)
            data = data.copy(totalDistanceM = reader.u24())
        }
        if (present(INCLINATION)) {
            if (!reader.has(4)) return data.copy(truncated = true)
            val incline = reader.s16()
            val ramp = reader.s16()
            data = data.copy(
                inclinePercent = incline.takeIf { it != S16_UNAVAILABLE }?.let { it / 10.0 },
                rampAngleDeg = ramp.takeIf { it != S16_UNAVAILABLE }?.let { it / 10.0 },
            )
        }
        if (present(ELEVATION_GAIN)) {
            if (!reader.has(4)) return data.copy(truncated = true)
            data = data.copy(
                elevationGainM = reader.u16() / 10.0,
                elevationLossM = reader.u16() / 10.0,
            )
        }
        // Les allures FTMS (uint8, en dixièmes de km/min dans la version 1.0) sont trop
        // grossières pour servir : l'allure est recalculée à partir de la vitesse.
        if (present(INSTANT_PACE)) {
            if (!reader.has(1)) return data.copy(truncated = true)
            reader.skip(1)
        }
        if (present(AVERAGE_PACE)) {
            if (!reader.has(1)) return data.copy(truncated = true)
            reader.skip(1)
        }
        if (present(EXPENDED_ENERGY)) {
            if (!reader.has(5)) return data.copy(truncated = true)
            val total = reader.u16()
            reader.skip(3) // kcal par heure (uint16) et par minute (uint8)
            data = data.copy(totalEnergyKcal = total.takeIf { it != U16_UNAVAILABLE })
        }
        if (present(HEART_RATE)) {
            if (!reader.has(1)) return data.copy(truncated = true)
            data = data.copy(heartRate = reader.u8().takeIf { it > 0 })
        }
        if (present(MET)) {
            if (!reader.has(1)) return data.copy(truncated = true)
            data = data.copy(met = reader.u8() / 10.0)
        }
        if (present(ELAPSED_TIME)) {
            if (!reader.has(2)) return data.copy(truncated = true)
            data = data.copy(elapsedSeconds = reader.u16())
        }
        if (present(REMAINING_TIME)) {
            if (!reader.has(2)) return data.copy(truncated = true)
            data = data.copy(remainingSeconds = reader.u16())
        }
        if (present(FORCE_AND_POWER)) {
            if (!reader.has(4)) return data.copy(truncated = true)
            data = data.copy(forceOnBeltN = reader.s16(), powerW = reader.s16())
        }
        return data.copy(trailingBytes = reader.remaining)
    }
}

/**
 * L'état connu du tapis, recollé à partir de notifications successives.
 *
 * Un champ absent d'une trame garde sa dernière valeur : c'est ce qui permet aux tapis
 * qui découpent leurs mesures (bit « More Data ») d'être lus comme les autres.
 */
data class TreadmillSnapshot(
    val speedKmh: Double = 0.0,
    val totalDistanceM: Int? = null,
    val inclinePercent: Double? = null,
    val totalEnergyKcal: Int? = null,
    val heartRate: Int? = null,
    val elapsedSeconds: Int? = null,
) {
    fun update(data: TreadmillData): TreadmillSnapshot = copy(
        speedKmh = data.speedKmh ?: speedKmh,
        totalDistanceM = data.totalDistanceM ?: totalDistanceM,
        inclinePercent = data.inclinePercent ?: inclinePercent,
        totalEnergyKcal = data.totalEnergyKcal ?: totalEnergyKcal,
        heartRate = data.heartRate ?: heartRate,
        elapsedSeconds = data.elapsedSeconds ?: elapsedSeconds,
    )
}

/** Ce que le tapis déclare savoir mesurer et savoir régler (0x2ACC). */
data class FtmsFeatures(val machine: Long, val targets: Long) {
    private fun machineBit(bit: Int) = machine and (1L shl bit) != 0L
    private fun targetBit(bit: Int) = targets and (1L shl bit) != 0L

    val measuresDistance: Boolean get() = machineBit(2)
    val measuresInclination: Boolean get() = machineBit(3)
    val measuresEnergy: Boolean get() = machineBit(9)
    val measuresHeartRate: Boolean get() = machineBit(10)
    val measuresElapsedTime: Boolean get() = machineBit(12)

    val canSetSpeed: Boolean get() = targetBit(0)
    val canSetInclination: Boolean get() = targetBit(1)

    companion object {
        fun parse(bytes: ByteArray): FtmsFeatures? {
            if (bytes.size < 8) return null
            val reader = LeReader(bytes)
            return FtmsFeatures(machine = reader.u32(), targets = reader.u32())
        }
    }
}

/** Plage de réglage annoncée par le tapis : minimum, maximum et pas. */
data class SettingRange(val min: Double, val max: Double, val step: Double) {
    /** Ramène une consigne dans la plage, arrondie au pas du tapis. */
    fun clamp(value: Double): Double {
        val safeStep = if (step > 0) step else 0.1
        val stepped = ((value - min) / safeStep).roundToInt() * safeStep + min
        return (stepped.coerceIn(min, max) * 100).roundToInt() / 100.0
    }

    companion object {
        /** Supported Speed Range (0x2AD4) : trois uint16 en centièmes de km/h. */
        fun parseSpeed(bytes: ByteArray): SettingRange? {
            if (bytes.size < 6) return null
            val reader = LeReader(bytes)
            return SettingRange(reader.u16() / 100.0, reader.u16() / 100.0, reader.u16() / 100.0)
                .takeIf { it.max > it.min }
        }

        /** Supported Inclination Range (0x2AD5) : sint16, sint16, uint16 en dixièmes de %. */
        fun parseInclination(bytes: ByteArray): SettingRange? {
            if (bytes.size < 6) return null
            val reader = LeReader(bytes)
            return SettingRange(reader.s16() / 10.0, reader.s16() / 10.0, reader.u16() / 10.0)
                .takeIf { it.max > it.min }
        }

        /**
         * Plage de repli quand le tapis n'annonce rien : volontairement étroite. Piloter
         * un tapis au-delà de ce qu'on sait de lui serait dangereux.
         */
        val FALLBACK_SPEED = SettingRange(min = 1.0, max = 12.0, step = 0.1)
        val FALLBACK_INCLINATION = SettingRange(min = 0.0, max = 10.0, step = 1.0)
    }
}

/** Les commandes du « Fitness Machine Control Point » (0x2AD9) utiles à un tapis. */
object FtmsControl {
    const val REQUEST_CONTROL = 0x00
    const val RESET = 0x01
    const val SET_TARGET_SPEED = 0x02
    const val SET_TARGET_INCLINATION = 0x03
    const val START_OR_RESUME = 0x07
    const val STOP_OR_PAUSE = 0x08
    const val RESPONSE_CODE = 0x80

    fun requestControl(): ByteArray = byteArrayOf(REQUEST_CONTROL.toByte())

    fun reset(): ByteArray = byteArrayOf(RESET.toByte())

    fun start(): ByteArray = byteArrayOf(START_OR_RESUME.toByte())

    fun stop(): ByteArray = byteArrayOf(STOP_OR_PAUSE.toByte(), 0x01)

    fun pause(): ByteArray = byteArrayOf(STOP_OR_PAUSE.toByte(), 0x02)

    /** Vitesse cible en uint16, centièmes de km/h. */
    fun setSpeed(kmh: Double): ByteArray {
        val value = (kmh * 100).roundToInt().coerceIn(0, 0xFFFF)
        return byteArrayOf(SET_TARGET_SPEED.toByte(), (value and 0xFF).toByte(), (value shr 8).toByte())
    }

    /** Inclinaison cible en sint16, dixièmes de pourcent. */
    fun setInclination(percent: Double): ByteArray {
        val value = (percent * 10).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        return byteArrayOf(
            SET_TARGET_INCLINATION.toByte(),
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
        )
    }
}

enum class ControlResult(val code: Int, val message: String) {
    SUCCESS(0x01, "Commande acceptée"),
    NOT_SUPPORTED(0x02, "Le tapis ne prend pas en charge cette commande"),
    INVALID_PARAMETER(0x03, "Le tapis a refusé cette valeur"),
    FAILED(0x04, "Le tapis n'a pas pu exécuter la commande"),
    NOT_PERMITTED(0x05, "Le tapis n'a pas donné la main à l'application"),
    UNKNOWN(-1, "Réponse inconnue du tapis");

    companion object {
        fun of(code: Int): ControlResult = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/** Réponse du tapis à une commande : quelle commande, et avec quel résultat. */
data class ControlResponse(val requestOpCode: Int, val result: ControlResult) {
    companion object {
        fun parse(bytes: ByteArray): ControlResponse? {
            if (bytes.size < 3 || (bytes[0].toInt() and 0xFF) != FtmsControl.RESPONSE_CODE) return null
            return ControlResponse(
                requestOpCode = bytes[1].toInt() and 0xFF,
                result = ControlResult.of(bytes[2].toInt() and 0xFF),
            )
        }
    }
}

/**
 * Traduit une notification « Fitness Machine Status » (0x2ADA) en phrase, ou null
 * pour les événements sans intérêt à l'écran.
 */
fun describeMachineStatus(bytes: ByteArray): String? {
    if (bytes.isEmpty()) return null
    val reader = LeReader(bytes)
    return when (reader.u8()) {
        0x01 -> "Tapis réinitialisé"
        0x02 -> if (reader.has(1) && reader.u8() == 0x02) "Tapis en pause" else "Tapis arrêté"
        0x03 -> "Tapis arrêté par la clé de sécurité"
        0x04 -> "Tapis démarré"
        0x05 -> if (reader.has(2)) {
            String.format(Locale.FRENCH, "Vitesse cible : %.1f km/h", reader.u16() / 100.0)
        } else {
            null
        }
        0x06 -> if (reader.has(2)) {
            String.format(Locale.FRENCH, "Inclinaison cible : %.1f %%", reader.s16() / 10.0)
        } else {
            null
        }
        0xFF -> "Le tapis a repris la main"
        else -> null
    }
}

/** Heart Rate Measurement (0x2A37) : le bit 0 dit si la valeur tient sur 8 ou 16 bits. */
fun parseHeartRate(bytes: ByteArray): Int? {
    if (bytes.size < 2) return null
    val reader = LeReader(bytes)
    val flags = reader.u8()
    val value = if (flags and 0x01 == 0) {
        reader.u8()
    } else {
        if (!reader.has(2)) return null
        reader.u16()
    }
    return value.takeIf { it > 0 }
}
