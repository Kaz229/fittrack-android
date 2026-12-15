package com.kaz229.fittrack.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: Session): Long

    @Update
    suspend fun update(session: Session)

    @Delete
    suspend fun delete(session: Session)

    @Query("SELECT * FROM sessions WHERE id = :id")
    fun observeById(id: Long): Flow<Session?>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun findById(id: Long): Session?

    @Query("SELECT * FROM sessions ORDER BY epochDay DESC, id DESC")
    fun observeAll(): Flow<List<Session>>

    /** Instantané des séances d'une période, pour l'export vers Health Connect. */
    @Query("SELECT * FROM sessions WHERE epochDay >= :fromDay ORDER BY epochDay, id")
    suspend fun since(fromDay: Long): List<Session>

    /** Tout l'historique, pour la sauvegarde. */
    @Query("SELECT * FROM sessions ORDER BY id")
    suspend fun all(): List<Session>

    /** Les identifiants Health Connect déjà importés, pour ne pas les reprendre. */
    @Query("SELECT externalId FROM sessions WHERE externalId IS NOT NULL")
    suspend fun importedExternalIds(): List<String>

    /** Les séances importées d'une période, pour repérer celles qui n'ont plus lieu d'être. */
    @Query("SELECT * FROM sessions WHERE externalId IS NOT NULL AND epochDay >= :fromDay")
    suspend fun importedSince(fromDay: Long): List<Session>

    /** Réécrit les séances d'une restauration, identifiants d'origine compris. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<Session>)

    @Query("SELECT COALESCE(SUM(caloriesBurned), 0) FROM sessions WHERE epochDay = :epochDay")
    fun observeCaloriesForDay(epochDay: Long): Flow<Int>

    @Query(
        "SELECT epochDay, COALESCE(SUM(caloriesBurned), 0) AS total FROM sessions " +
            "WHERE epochDay >= :fromDay GROUP BY epochDay",
    )
    fun observeDailyTotals(fromDay: Long): Flow<List<DayTotal>>
}

@Dao
interface ExerciseSetDao {
    @Insert
    suspend fun insert(set: ExerciseSet): Long

    @Delete
    suspend fun delete(set: ExerciseSet)

    @Query("SELECT * FROM exercise_sets WHERE sessionId = :sessionId ORDER BY position, id")
    fun observeForSession(sessionId: Long): Flow<List<ExerciseSet>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM exercise_sets WHERE sessionId = :sessionId")
    suspend fun lastPosition(sessionId: Long): Int

    /** Historique d'un exercice, séance la plus récente d'abord. */
    @Query("SELECT * FROM exercise_sets WHERE exerciseId = :exerciseId ORDER BY epochDay DESC, id DESC")
    fun observeForExercise(exerciseId: String): Flow<List<ExerciseSet>>

    /** La série la plus lourde jamais réalisée sur un exercice (record personnel). */
    @Query(
        "SELECT * FROM exercise_sets WHERE exerciseId = :exerciseId " +
            "ORDER BY weightKg DESC, reps DESC, id DESC LIMIT 1",
    )
    fun observeBestSet(exerciseId: String): Flow<ExerciseSet?>

    /** Pour chaque exercice déjà fait, le nombre de séances qui l'ont vu passer. */
    @Query(
        "SELECT exerciseId, COUNT(DISTINCT sessionId) AS sessions FROM exercise_sets " +
            "GROUP BY exerciseId",
    )
    fun observeUsage(): Flow<List<ExerciseUsage>>

    /** Volume soulevé jour par jour depuis [fromDay], pour le graphique des semaines. */
    @Query(
        "SELECT epochDay, COALESCE(SUM(reps * weightKg), 0.0) AS volume FROM exercise_sets " +
            "WHERE epochDay >= :fromDay GROUP BY epochDay",
    )
    fun observeDailyVolumes(fromDay: Long): Flow<List<DayVolume>>

    /** Volume soulevé (répétitions × kilos) sur une journée. */
    @Query("SELECT COALESCE(SUM(reps * weightKg), 0.0) FROM exercise_sets WHERE epochDay = :epochDay")
    fun observeVolumeForDay(epochDay: Long): Flow<Double>

    @Query("SELECT COUNT(*) FROM exercise_sets WHERE epochDay = :epochDay")
    fun observeSetCountForDay(epochDay: Long): Flow<Int>

    /** Toutes les séries, pour la sauvegarde : c'est ce que rien d'autre ne conserve. */
    @Query("SELECT * FROM exercise_sets ORDER BY id")
    suspend fun all(): List<ExerciseSet>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sets: List<ExerciseSet>)
}

@Dao
interface MealDao {
    @Insert
    suspend fun insert(meal: Meal): Long

    @Update
    suspend fun update(meal: Meal)

    @Delete
    suspend fun delete(meal: Meal)

    @Query("SELECT * FROM meals WHERE epochDay = :epochDay ORDER BY id DESC")
    fun observeForDay(epochDay: Long): Flow<List<Meal>>

    /** Instantané des repas d'une période, pour l'export vers Health Connect. */
    @Query("SELECT * FROM meals WHERE epochDay >= :fromDay ORDER BY epochDay, id")
    suspend fun since(fromDay: Long): List<Meal>

    /** Tout le journal, pour la sauvegarde. */
    @Query("SELECT * FROM meals ORDER BY id")
    suspend fun all(): List<Meal>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(meals: List<Meal>)

    /**
     * Les aliments déjà saisis qui correspondent à la recherche, le plus récent d'abord.
     *
     * Un même aliment revenant souvent, on ne garde que sa dernière version : c'est
     * celle dont la quantité et les macros sont les plus à jour.
     */
    @Query(
        "SELECT * FROM meals WHERE name LIKE '%' || :query || '%' " +
            "GROUP BY LOWER(name) HAVING id = MAX(id) ORDER BY id DESC LIMIT :limit",
    )
    suspend fun searchHistory(query: String, limit: Int = 8): List<Meal>

    @Query("SELECT COALESCE(SUM(calories), 0) FROM meals WHERE epochDay = :epochDay")
    fun observeCaloriesForDay(epochDay: Long): Flow<Int>

    @Query(
        "SELECT epochDay, COALESCE(SUM(calories), 0) AS total FROM meals " +
            "WHERE epochDay >= :fromDay GROUP BY epochDay",
    )
    fun observeDailyTotals(fromDay: Long): Flow<List<DayTotal>>

    /** Somme des macros de la journée, en grammes. */
    @Query(
        "SELECT COALESCE(SUM(proteinG), 0.0) AS proteinG, " +
            "COALESCE(SUM(carbsG), 0.0) AS carbsG, " +
            "COALESCE(SUM(fatG), 0.0) AS fatG " +
            "FROM meals WHERE epochDay = :epochDay",
    )
    fun observeMacrosForDay(epochDay: Long): Flow<MacroTotals>
}

/** Cache local des produits Open Food Facts déjà scannés. */
@Dao
interface FoodProductDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(product: FoodProduct)

    @Query("SELECT * FROM food_products WHERE barcode = :barcode")
    suspend fun findByBarcode(barcode: String): FoodProduct?

    /** Produits déjà scannés qui correspondent à la recherche : disponibles hors ligne. */
    @Query(
        "SELECT * FROM food_products WHERE name LIKE '%' || :query || '%' " +
            "OR brands LIKE '%' || :query || '%' ORDER BY fetchedAtEpochDay DESC LIMIT :limit",
    )
    suspend fun search(query: String, limit: Int = 8): List<FoodProduct>
}

/** Le détail seconde par seconde des séances sur tapis connecté. */
@Dao
interface TreadmillSampleDao {
    @Insert
    suspend fun insertAll(samples: List<TreadmillSample>)

    @Query("SELECT * FROM treadmill_samples WHERE sessionId = :sessionId ORDER BY second")
    fun observeForSession(sessionId: Long): Flow<List<TreadmillSample>>
}
