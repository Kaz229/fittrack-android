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

/** Allure de course : « 5'32" /km ». */
fun formatPace(secondsPerKm: Double?): String {
    if (secondsPerKm == null || secondsPerKm.isNaN() || secondsPerKm.isInfinite() || secondsPerKm <= 0) {
        return "–"
    }
    val total = secondsPerKm.roundToInt()
    return String.format(Locale.FRENCH, "%d'%02d\" /km", total / 60, total % 60)
}

/** Allure déduite d'une vitesse : 12 km/h donnent 5'00" /km. */
fun formatPaceFromSpeed(speedKmh: Double): String =
    if (speedKmh <= 0) "–" else formatPace(3600.0 / speedKmh)

/** « 850 m » sous le kilomètre, « 5,24 km » au-delà. */
fun formatDistance(meters: Double): String = when {
    meters < 1000 -> "${meters.roundToInt()} m"
    else -> String.format(Locale.FRENCH, "%.2f km", meters / 1000)
}

/** Durée d'effort : « 4:05 », ou « 1:02:30 » au-delà d'une heure. */
fun formatDuration(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) {
        String.format(Locale.FRENCH, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.FRENCH, "%d:%02d", m, s)
    }
}

/** « 8,5 km/h ». */
fun formatSpeed(speedKmh: Double): String = String.format(Locale.FRENCH, "%.1f km/h", speedKmh)
