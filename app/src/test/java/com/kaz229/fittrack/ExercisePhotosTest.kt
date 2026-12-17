package com.kaz229.fittrack

import com.kaz229.fittrack.data.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExercisePhotosTest {

    private val assets = File("src/main/assets")

    @Test
    fun `an exercise without photo has no path`() {
        assertTrue(exercise(photo = null).photoPaths.isEmpty())
    }

    @Test
    fun `photos come as start then end position`() {
        assertEquals(
            listOf("photos/barbell_full_squat_0.webp", "photos/barbell_full_squat_1.webp"),
            exercise(photo = "barbell_full_squat").photoPaths,
        )
    }

    @Test
    fun `every photo named in the catalogue is shipped`() {
        // org.json n'est qu'un bouchon en test JVM : on relève les noms à la main
        val json = File(assets, "exercises.json").readText()
        val names = Regex("\"photo\":\"([a-z0-9_]+)\"").findAll(json).map { it.groupValues[1] }.toList()
        assertTrue("le catalogue devrait référencer des photos", names.size > 300)
        val missing = names.filterNot { File(assets, "photos/${it}_0.webp").exists() }
        assertEquals(emptyList<String>(), missing)
    }

    private fun exercise(photo: String?) = Exercise(
        id = "0001",
        name = "barbell full squat",
        nameEn = "barbell full squat",
        bodyPart = "upper legs",
        equipment = "barbell",
        target = "glutes",
        secondaryMuscles = emptyList(),
        steps = emptyList(),
        photo = photo,
    )
}
