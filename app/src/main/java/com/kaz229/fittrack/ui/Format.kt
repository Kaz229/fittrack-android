package com.kaz229.fittrack.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** « 62,5 kg » mais « 60 kg » : on n'affiche la décimale que si elle existe. */
fun formatWeight(weightKg: Double): String =
    if (weightKg % 1.0 == 0.0) {
        "${weightKg.toInt()} kg"
    } else {
        String.format(Locale.FRENCH, "%.1f kg", weightKg)
    }

/** « 12,5 g » mais « 12 g » : mêmes règles que les poids, pour les macros et les portions. */
fun formatGrams(grams: Double): String =
    if (grams % 1.0 == 0.0) {
        "${grams.toInt()} g"
    } else {
        String.format(Locale.FRENCH, "%.1f g", grams)
    }

/** Le volume se compte vite en tonnes : au-delà de 1000 kg on bascule. */
fun formatVolume(volumeKg: Double): String = when {
    volumeKg >= 1000 -> String.format(Locale.FRENCH, "%.1f t", volumeKg / 1000)
    else -> "${volumeKg.roundToInt()} kg"
}

/** « Aujourd'hui », « Hier », sinon « lun. 12/05 ». */
fun formatDay(epochDay: Long, today: LocalDate = LocalDate.now()): String {
    val date = LocalDate.ofEpochDay(epochDay)
    return when (date) {
        today -> "Aujourd'hui"
        today.minusDays(1) -> "Hier"
        else -> {
            val weekday = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.FRENCH)
            "$weekday ${date.dayOfMonth}/${date.monthValue}"
        }
    }
}

/**
 * Le sélecteur de date de Material compte en millisecondes UTC, minuit pile : la
 * conversion passe par UTC, sinon un fuseau à l'ouest décale tout d'un jour.
 */
fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun pickerMillisToDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
