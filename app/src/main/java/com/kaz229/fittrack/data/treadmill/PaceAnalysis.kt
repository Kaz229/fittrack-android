package com.kaz229.fittrack.data.treadmill

import kotlin.math.roundToInt

/**
 * Un point de séance : à la seconde [second] de course (pauses exclues), la vitesse
 * et la distance cumulée. Indépendant de Room, pour que l'analyse se teste seule.
 */
data class PacePoint(
    val second: Int,
    val speedKmh: Double,
    val distanceM: Double,
    val inclinePercent: Double? = null,
    val heartRate: Int? = null,
)

/** Un kilomètre de la séance (le dernier peut être partiel). */
data class Split(
    val index: Int,
    val distanceM: Double,
    val seconds: Double,
) {
    /** Allure en secondes par kilomètre. */
    val paceSecondsPerKm: Double get() = seconds / (distanceM / 1000.0)
}

data class PaceAnalysis(
    val movingSeconds: Int,
    val distanceM: Double,
    val averagePaceSecondsPerKm: Double?,
    /** Meilleure allure tenue sur [BEST_WINDOW_SECONDS] : un pic d'une seconde ne compte pas. */
    val bestPaceSecondsPerKm: Double?,
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val averageHeartRate: Int?,
    val averageInclinePercent: Double?,
    val splits: List<Split>,
    /** Vitesse lissée sur [CURVE_WINDOW_SECONDS], un point par fenêtre, pour la courbe. */
    val curve: List<Pair<Int, Double>>,
)

object PaceAnalyzer {

    const val BEST_WINDOW_SECONDS = 60
    const val CURVE_WINDOW_SECONDS = 15

    /** Un dernier kilomètre plus court que ça ne vaut pas une ligne. */
    private const val MIN_PARTIAL_SPLIT_M = 100.0

    /**
     * Analyse une séance enregistrée seconde par seconde.
     *
     * [calibration] corrige la vitesse annoncée par le tapis (1.0 = on la croit) : la
     * courroie d'un tapis grand public peut tourner quelques pourcents plus lentement
     * que ce qu'affiche la console, et c'est ce qui fausse la comparaison avec la rue.
     */
    fun analyze(points: List<PacePoint>, calibration: Double = 1.0): PaceAnalysis? {
        if (points.size < 2) return null
        val sorted = points.sortedBy { it.second }
        val scaled = sorted.map {
            it.copy(speedKmh = it.speedKmh * calibration, distanceM = it.distanceM * calibration)
        }
        val start = scaled.first()
        val end = scaled.last()
        val seconds = end.second - start.second
        val distance = end.distanceM - start.distanceM
        if (seconds <= 0) return null

        return PaceAnalysis(
            movingSeconds = seconds,
            distanceM = distance,
            averagePaceSecondsPerKm = if (distance > 0) seconds / (distance / 1000.0) else null,
            bestPaceSecondsPerKm = bestPace(scaled),
            averageSpeedKmh = distance / seconds * 3.6,
            maxSpeedKmh = scaled.maxOf { it.speedKmh },
            averageHeartRate = scaled.mapNotNull { it.heartRate }.takeIf { it.isNotEmpty() }
                ?.average()?.roundToInt(),
            averageInclinePercent = scaled.mapNotNull { it.inclinePercent }.takeIf { it.isNotEmpty() }
                ?.average(),
            splits = splits(scaled),
            curve = curve(scaled),
        )
    }

    /**
     * Découpe la séance en kilomètres. Le passage de chaque borne est interpolé entre
     * les deux points qui l'encadrent : à 1 point par seconde, l'erreur reste sous la seconde.
     */
    fun splits(points: List<PacePoint>): List<Split> {
        val result = mutableListOf<Split>()
        val origin = points.first()
        var lastBoundaryTime = origin.second.toDouble()
        var lastBoundaryDistance = origin.distanceM
        var nextBoundary = origin.distanceM + 1000.0

        for (i in 1 until points.size) {
            val previous = points[i - 1]
            val current = points[i]
            while (current.distanceM >= nextBoundary && current.distanceM > previous.distanceM) {
                val ratio = (nextBoundary - previous.distanceM) / (current.distanceM - previous.distanceM)
                val crossing = previous.second + ratio * (current.second - previous.second)
                result += Split(result.size + 1, 1000.0, crossing - lastBoundaryTime)
                lastBoundaryTime = crossing
                lastBoundaryDistance = nextBoundary
                nextBoundary += 1000.0
            }
        }
        val last = points.last()
        val remainder = last.distanceM - lastBoundaryDistance
        if (remainder >= MIN_PARTIAL_SPLIT_M) {
            result += Split(result.size + 1, remainder, last.second - lastBoundaryTime)
        }
        return result
    }

    /** La meilleure allure moyenne tenue sur une fenêtre glissante d'une minute. */
    private fun bestPace(points: List<PacePoint>): Double? {
        var best: Double? = null
        var startIndex = 0
        for (endIndex in points.indices) {
            while (points[endIndex].second - points[startIndex].second > BEST_WINDOW_SECONDS) startIndex++
            val window = points[endIndex].second - points[startIndex].second
            if (window < BEST_WINDOW_SECONDS) continue
            val distance = points[endIndex].distanceM - points[startIndex].distanceM
            if (distance <= 0) continue
            val pace = window / (distance / 1000.0)
            if (best == null || pace < best) best = pace
        }
        return best
    }

    private fun curve(points: List<PacePoint>): List<Pair<Int, Double>> =
        points.groupBy { (it.second - points.first().second) / CURVE_WINDOW_SECONDS }
            .toSortedMap()
            .map { (bucket, bucketPoints) ->
                bucket * CURVE_WINDOW_SECONDS to bucketPoints.map { it.speedKmh }.average()
            }
}

/**
 * Dépense énergétique sur tapis, d'après les équations de l'ACSM.
 *
 * Plus juste que le MET fixe « tapis de course » : une marche à 5 km/h et une course à
 * 12 km/h ne coûtent pas pareil, et l'inclinaison compte beaucoup.
 */
object TreadmillEnergy {

    /** En dessous, on considère qu'on marche ; au-dessus, qu'on court. */
    const val RUN_THRESHOLD_KMH = 7.0

    fun met(speedKmh: Double, inclinePercent: Double): Double {
        if (speedKmh <= 0) return 1.0
        val metersPerMinute = speedKmh * 1000.0 / 60.0
        val grade = (inclinePercent / 100.0).coerceAtLeast(0.0)
        val vo2 = if (speedKmh < RUN_THRESHOLD_KMH) {
            0.1 * metersPerMinute + 1.8 * metersPerMinute * grade + 3.5
        } else {
            0.2 * metersPerMinute + 0.9 * metersPerMinute * grade + 3.5
        }
        return vo2 / 3.5
    }

    /** Calories d'une seconde d'effort : même formule MET que le reste de l'app. */
    fun kcalPerSecond(speedKmh: Double, inclinePercent: Double, weightKg: Double): Double =
        met(speedKmh, inclinePercent) * 3.5 * weightKg / 200.0 / 60.0
}

/**
 * Enregistre une séance à partir de l'état du tapis, une fois par seconde.
 *
 * Une seconde ne compte que si la courroie tourne et que le tapis a donné des nouvelles
 * récemment : une pause, ou une connexion perdue, ne fausse ni l'allure ni les calories.
 */
class TreadmillRecorder(private val weightKg: Double) {

    private val _points = mutableListOf<PacePoint>()
    val points: List<PacePoint> get() = _points

    private val machineDistances = mutableListOf<Int?>()

    var distanceM: Double = 0.0
        private set
    var movingSeconds: Int = 0
        private set
    var kcal: Double = 0.0
        private set

    /** Vrai dès la première seconde de mouvement. */
    val started: Boolean get() = movingSeconds > 0

    /** Distance affichée par le tapis pour chaque point, quand il l'envoie. */
    fun machineDistanceAt(index: Int): Int? = machineDistances.getOrNull(index)

    /**
     * Une seconde s'est écoulée. [secondsSinceLastFrame] dit depuis quand le tapis n'a
     * rien envoyé : au-delà de [STALE_AFTER_SECONDS], on ne compte pas.
     * Renvoie vrai si la seconde a été comptée.
     */
    fun tick(snapshot: TreadmillSnapshot, secondsSinceLastFrame: Double): Boolean {
        if (secondsSinceLastFrame > STALE_AFTER_SECONDS) return false
        val speed = snapshot.speedKmh
        if (speed < MOVING_THRESHOLD_KMH) return false
        val incline = snapshot.inclinePercent ?: 0.0
        if (_points.isEmpty()) {
            // Le point de départ : sans lui, la première seconde manquerait à l'analyse
            _points += PacePoint(0, speed, 0.0, snapshot.inclinePercent, snapshot.heartRate)
            machineDistances += snapshot.totalDistanceM
        }
        movingSeconds++
        distanceM += speed / 3.6
        kcal += TreadmillEnergy.kcalPerSecond(speed, incline, weightKg)
        _points += PacePoint(
            second = movingSeconds,
            speedKmh = speed,
            distanceM = distanceM,
            inclinePercent = snapshot.inclinePercent,
            heartRate = snapshot.heartRate,
        )
        machineDistances += snapshot.totalDistanceM
        return true
    }

    companion object {
        const val MOVING_THRESHOLD_KMH = 0.3
        const val STALE_AFTER_SECONDS = 5.0
    }
}
