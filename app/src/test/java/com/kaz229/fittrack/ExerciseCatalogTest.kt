package com.kaz229.fittrack

import com.kaz229.fittrack.data.Exercise
import com.kaz229.fittrack.data.ExerciseCatalog
import com.kaz229.fittrack.data.ExerciseSet
import com.kaz229.fittrack.data.Labels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseCatalogTest {

    private val benchPress = exercise(
        id = "0001",
        name = "barbell bench press",
        bodyPart = "chest",
        equipment = "barbell",
        target = "pectorals",
    )
    private val lateralRaise = exercise(
        id = "0002",
        name = "dumbbell lateral raise",
        bodyPart = "shoulders",
        equipment = "dumbbell",
        target = "delts",
    )
    private val pullUp = exercise(
        id = "0003",
        name = "pull-up",
        bodyPart = "back",
        equipment = "body weight",
        target = "lats",
    )
    private val catalog = listOf(benchPress, lateralRaise, pullUp)

    private val curl = exercise(
        id = "0004",
        name = "Curl à la barre EZ",
        nameEn = "ez barbell curl",
        bodyPart = "upper arms",
        equipment = "ez barbell",
        target = "biceps",
    )
    private val frenchCatalog = catalog + curl

    @Test
    fun `search matches the french name, with or without accents`() {
        assertEquals(listOf(curl), ExerciseCatalog.filter(frenchCatalog, query = "à la barre EZ"))
        assertEquals(listOf(curl), ExerciseCatalog.filter(frenchCatalog, query = "A LA BARRE ez"))
    }

    @Test
    fun `search still matches the english name of a translated exercise`() {
        assertEquals(listOf(curl), ExerciseCatalog.filter(frenchCatalog, query = "ez barbell curl"))
    }

    @Test
    fun `every catalogue entry carries a french name and its english original`() {
        // org.json n'est qu'un bouchon en test JVM : on relève les champs à la main
        val json = java.io.File("src/main/assets/exercises.json").readText()
        val names = Regex("\"name\":\"([^\"]+)\"").findAll(json).count()
        val namesEn = Regex("\"nameEn\":\"([^\"]+)\"").findAll(json).count()
        assertEquals(1324, names)
        assertEquals(names, namesEn)
    }

    @Test
    fun `search matches the english name`() {
        val results = ExerciseCatalog.filter(catalog, query = "bench")
        assertEquals(listOf(benchPress), results)
    }

    @Test
    fun `search ignores case and accents`() {
        // « épaules » est le libellé français de "shoulders"
        val results = ExerciseCatalog.filter(catalog, query = "EPAULES")
        assertEquals(listOf(lateralRaise), results)
    }

    @Test
    fun `filters combine with the query`() {
        val results = ExerciseCatalog.filter(catalog, query = "", equipment = "dumbbell")
        assertEquals(listOf(lateralRaise), results)

        val none = ExerciseCatalog.filter(catalog, query = "bench", equipment = "dumbbell")
        assertTrue(none.isEmpty())
    }

    @Test
    fun `empty query returns everything`() {
        assertEquals(catalog, ExerciseCatalog.filter(catalog))
    }

    @Test
    fun `labels are translated to french`() {
        assertEquals("Pectoraux", Labels.bodyPart("chest"))
        assertEquals("Poids du corps", Labels.equipment("body weight"))
        assertEquals("grand dorsal", Labels.muscle("lats"))
    }

    @Test
    fun `unknown label falls back to the raw value`() {
        assertEquals("Trampoline", Labels.equipment("trampoline"))
    }

    @Test
    fun `set volume is reps times weight`() {
        val set = ExerciseSet(
            sessionId = 1,
            exerciseId = "0001",
            position = 0,
            reps = 10,
            weightKg = 60.0,
            epochDay = 20_000,
        )
        assertEquals(600.0, set.volume, 0.001)
    }

    @Test
    fun `most used come first, then those with a photo, catalog order otherwise`() {
        fun ex(id: String, photo: String? = null) =
            exercise(id, id, "chest", "barbell", "pectorals").copy(photo = photo)
        val ranked = ExerciseCatalog.rank(
            listOf(ex("a"), ex("b", photo = "b"), ex("c"), ex("d", photo = "d"), ex("e")),
            usage = mapOf("e" to 5, "c" to 2),
        )
        assertEquals(listOf("e", "c", "b", "d", "a"), ranked.map { it.id })
    }

    private fun exercise(
        id: String,
        name: String,
        bodyPart: String,
        equipment: String,
        target: String,
        nameEn: String = name,
    ) = Exercise(
        id = id,
        name = name,
        nameEn = nameEn,
        bodyPart = bodyPart,
        equipment = equipment,
        target = target,
        secondaryMuscles = emptyList(),
        steps = emptyList(),
    )
}
