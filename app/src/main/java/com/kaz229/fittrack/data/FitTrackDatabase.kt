package com.kaz229.fittrack.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Session::class,
        ExerciseSet::class,
        Meal::class,
        FoodProduct::class,
        TreadmillSample::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class FitTrackDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun exerciseSetDao(): ExerciseSetDao
    abstract fun mealDao(): MealDao
    abstract fun foodProductDao(): FoodProductDao
    abstract fun treadmillSampleDao(): TreadmillSampleDao

    companion object {
        @Volatile
        private var instance: FitTrackDatabase? = null

        /**
         * v1 → v2 : arrivée des macronutriments et du cache Open Food Facts.
         *
         * Migration explicite et non destructive : les repas déjà saisis gardent leurs
         * calories et se retrouvent simplement avec des macros à zéro.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE meals ADD COLUMN proteinG REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE meals ADD COLUMN carbsG REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE meals ADD COLUMN fatG REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE meals ADD COLUMN barcode TEXT")
                db.execSQL("ALTER TABLE meals ADD COLUMN grams REAL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS food_products (" +
                        "barcode TEXT NOT NULL PRIMARY KEY, " +
                        "name TEXT NOT NULL, " +
                        "brands TEXT NOT NULL, " +
                        "kcalPer100g REAL NOT NULL, " +
                        "proteinPer100g REAL NOT NULL, " +
                        "carbsPer100g REAL NOT NULL, " +
                        "fatPer100g REAL NOT NULL, " +
                        "servingSizeG REAL, " +
                        "fetchedAtEpochDay INTEGER NOT NULL)",
                )
            }
        }

        /**
         * v2 → v3 : les séances peuvent venir d'une autre application via Health Connect.
         * L'index unique sur l'identifiant d'origine empêche les doublons à l'import.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sessions ADD COLUMN externalId TEXT")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_sessions_externalId" +
                        " ON sessions (externalId)",
                )
            }
        }

        /**
         * v3 → v4 : le détail seconde par seconde des séances sur tapis connecté.
         * Simple ajout de table : rien d'existant n'est touché.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `treadmill_samples` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, " +
                        "`second` INTEGER NOT NULL, " +
                        "`speedKmh` REAL NOT NULL, " +
                        "`distanceM` REAL NOT NULL, " +
                        "`inclinePercent` REAL, " +
                        "`heartRate` INTEGER, " +
                        "`machineDistanceM` INTEGER, " +
                        "FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_treadmill_samples_sessionId`" +
                        " ON `treadmill_samples` (`sessionId`)",
                )
            }
        }

        fun get(context: Context): FitTrackDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                FitTrackDatabase::class.java,
                "fittrack.db",
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build().also { instance = it }
        }
    }
}
