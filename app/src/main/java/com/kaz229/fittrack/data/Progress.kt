package com.kaz229.fittrack.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/** Un point d'une courbe de progression : un jour, une valeur en kilos. */
data class ProgressPoint(val epochDay: Long, val value: Double)

/** Ce que trace la courbe d'un exercice. */
enum class ProgressMetric(val label: String) {
    /** La charge la plus lourde soulevée ce jour-là, quel que soit le nombre de reps. */
    MAX_WEIGHT("Charge max"),

    /** Le 1RM estimé : compare une série de 5 et une série de 10 sur la même échelle. */
    ONE_REP_MAX("1RM estimé"),
}

/** Une semaine de volume : son lundi et le total soulevé. */
data class WeekVolume(val monday: LocalDate, val volumeKg: Double)

/** Volume soulevé sur une journée, tel que le renvoie la base. */
data class DayVolume(val epochDay: Long, val volume: Double)

object Progress {

    /**
     * 1RM estimé par la formule d'Epley : charge × (1 + reps / 30).
     *
     * Au-delà de 12 reps la formule surestime franchement ; on plafonne pour qu'une
     * série d'échauffement à 25 reps ne passe pas pour un record.
     */
    fun estimatedOneRepMax(reps: Int, weightKg: Double): Double = when {
        reps <= 0 || weightKg <= 0.0 -> 0.0
        reps == 1 -> weightKg
        else -> weightKg * (1 + reps.coerceAtMost(12) / 30.0)
    }

    /**
     * Une valeur par jour d'entraînement, la meilleure de la journée, du plus ancien
     * au plus récent. Les séries au poids du corps (0 kg) n'ont rien à tracer.
     */
    fun exerciseCurve(sets: List<ExerciseSet>, metric: ProgressMetric): List<ProgressPoint> =
        sets.filter { it.weightKg > 0 }
            .groupBy { it.epochDay }
            .map { (day, daySets) ->
                val best = daySets.maxOf { set ->
                    when (metric) {
                        ProgressMetric.MAX_WEIGHT -> set.weightKg
                        ProgressMetric.ONE_REP_MAX -> estimatedOneRepMax(set.reps, set.weightKg)
                    }
                }
                ProgressPoint(day, (best * 10).roundToInt() / 10.0)
            }
            .sortedBy { it.epochDay }

    /** Écart entre la première et la dernière valeur, en kilos ; null sous deux points. */
    fun gain(points: List<ProgressPoint>): Double? =
        if (points.size < 2) null else points.last().value - points.first().value

    /** Lundi de la semaine qui contient [date]. */
    fun mondayOf(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Le volume des [weeks] dernières semaines, semaine en cours comprise. Les semaines
     * sans séance valent zéro plutôt que de disparaître : un trou se voit.
     */
    fun weeklyVolume(days: List<DayVolume>, today: LocalDate, weeks: Int): List<WeekVolume> {
        val thisMonday = mondayOf(today)
        val byWeek = days.groupBy { mondayOf(LocalDate.ofEpochDay(it.epochDay)) }
            .mapValues { (_, list) -> list.sumOf { it.volume } }
        return (weeks - 1 downTo 0).map { back ->
            val monday = thisMonday.minusWeeks(back.toLong())
            WeekVolume(monday, byWeek[monday] ?: 0.0)
        }
    }
}
