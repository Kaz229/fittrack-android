package com.kaz229.fittrack.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Nature d'une séance : salle de musculation ou activité cardio / sport. */
enum class SessionKind(val id: String, val label: String) {
    GYM("gym", "Salle"),
    CARDIO("cardio", "Cardio / sport");

    companion object {
        fun byId(id: String): SessionKind = entries.firstOrNull { it.id == id } ?: GYM
    }
}

/**
 * Une séance d'entraînement.
 *
 * Pour une séance salle, le détail vit dans [ExerciseSet] ; pour une séance cardio,
 * [activityId] renvoie au catalogue [Activities]. Les calories brûlées sont figées
 * à l'enregistrement (formule MET) pour que l'historique reste stable si le poids change.
 */
@Entity(
    tableName = "sessions",
    indices = [Index(value = ["externalId"], unique = true)],
)
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val epochDay: Long,
    val activityId: String? = null,
    val durationMinutes: Int = 0,
    val caloriesBurned: Int = 0,
    val note: String = "",
    val finished: Boolean = false,
    /**
     * Identifiant Health Connect quand la séance vient d'une autre application.
     * L'index unique empêche de la réimporter à chaque synchronisation.
     */
    val externalId: String? = null,
)

/**
 * Une série réalisée pendant une séance salle : tant de répétitions à tant de kilos.
 * [exerciseId] est l'identifiant du catalogue d'exercices (`assets/exercises.json`).
 */
@Entity(
    tableName = "exercise_sets",
    foreignKeys = [
        ForeignKey(
            entity = Session::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class ExerciseSet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val position: Int,
    val reps: Int,
    val weightKg: Double,
    val epochDay: Long,
) {
    /** Volume soulevé par la série, en kilos. */
    val volume: Double get() = reps * weightKg
}

/**
 * Une ligne du journal alimentaire : un aliment ou un plat, ses calories et ses macros.
 *
 * Un « repas » au sens courant est l'ensemble des lignes qui partagent le même
 * [mealType] sur la même journée — pas besoin d'une table de regroupement.
 * [barcode] et [grams] ne sont renseignés que pour un produit scanné ; une saisie
 * libre les laisse à null et peut n'avoir que des calories.
 */
@Entity(tableName = "meals")
data class Meal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val calories: Int,
    val mealType: String,
    val epochDay: Long,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
    val barcode: String? = null,
    val grams: Double? = null,
) {
    /** Vrai dès qu'au moins une macro est connue : sert à ne pas afficher « 0 g » partout. */
    val hasMacros: Boolean get() = proteinG > 0 || carbsG > 0 || fatG > 0
}

/** Bilan d'une journée : ingéré, brûlé, et solde net. */
data class DailySummary(
    val epochDay: Long,
    val caloriesIn: Int,
    val caloriesOut: Int,
) {
    val net: Int get() = caloriesIn - caloriesOut
}

/** Nombre de séances où un exercice a été fait, pour remonter les habituels en tête. */
data class ExerciseUsage(val exerciseId: String, val sessions: Int)

/** Ligne agrégée « un jour, un total » renvoyée par les requêtes GROUP BY. */
data class DayTotal(
    val epochDay: Long,
    val total: Int,
)

/** Les séries d'un même exercice au sein d'une séance, regroupées pour l'affichage. */
data class ExerciseBlock(
    val exerciseId: String,
    val sets: List<ExerciseSet>,
) {
    val volume: Double get() = sets.sumOf { it.volume }
    val bestWeight: Double get() = sets.maxOfOrNull { it.weightKg } ?: 0.0
}

/**
 * Une seconde d'une séance sur tapis connecté : vitesse, distance cumulée, inclinaison
 * et fréquence cardiaque si le tapis les envoie.
 *
 * [second] ne compte que le temps où la courroie tourne : une pause n'apparaît pas.
 * [distanceM] est intégrée à partir de la vitesse ; [machineDistanceM] est celle que
 * le tapis affiche, gardée pour comparer les deux.
 */
@Entity(
    tableName = "treadmill_samples",
    foreignKeys = [
        ForeignKey(
            entity = Session::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId")],
)
data class TreadmillSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val second: Int,
    val speedKmh: Double,
    val distanceM: Double,
    val inclinePercent: Double? = null,
    val heartRate: Int? = null,
    val machineDistanceM: Int? = null,
)
