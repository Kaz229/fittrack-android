package com.kaz229.fittrack

import com.kaz229.fittrack.data.DayVolume
import com.kaz229.fittrack.data.ExerciseSet
import com.kaz229.fittrack.data.Progress
import com.kaz229.fittrack.data.ProgressMetric
import com.kaz229.fittrack.data.RestTimer
import com.kaz229.fittrack.ui.screens.formatGain
import com.kaz229.fittrack.ui.screens.formatRest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProgressTest {

    private fun set(day: Long, reps: Int, kg: Double) =
        ExerciseSet(sessionId = 1, exerciseId = "x", position = 0, reps = reps, weightKg = kg, epochDay = day)

    @Test
    fun `a single rep is its own one rep max`() {
        assertEquals(100.0, Progress.estimatedOneRepMax(1, 100.0), 0.001)
    }

    @Test
    fun `epley estimates ten reps at a third more`() {
        assertEquals(133.33, Progress.estimatedOneRepMax(10, 100.0), 0.01)
    }

    @Test
    fun `high rep sets are capped at twelve`() {
        assertEquals(
            Progress.estimatedOneRepMax(12, 50.0),
            Progress.estimatedOneRepMax(25, 50.0),
            0.001,
        )
    }

    @Test
    fun `the curve keeps the best set of each day, oldest first`() {
        val sets = listOf(
            set(day = 20, reps = 5, kg = 80.0),
            set(day = 10, reps = 8, kg = 70.0),
            set(day = 10, reps = 3, kg = 75.0),
        )
        val weights = Progress.exerciseCurve(sets, ProgressMetric.MAX_WEIGHT)
        assertEquals(listOf(10L, 20L), weights.map { it.epochDay })
        assertEquals(listOf(75.0, 80.0), weights.map { it.value })

        // En 1RM, 8 × 70 (88,7) bat 3 × 75 (82,5)
        val oneRm = Progress.exerciseCurve(sets, ProgressMetric.ONE_REP_MAX)
        assertEquals(88.7, oneRm.first().value, 0.001)
    }

    @Test
    fun `bodyweight sets draw nothing`() {
        assertTrue(Progress.exerciseCurve(listOf(set(1, 12, 0.0)), ProgressMetric.MAX_WEIGHT).isEmpty())
    }

    @Test
    fun `gain needs two points`() {
        val one = Progress.exerciseCurve(listOf(set(1, 5, 60.0)), ProgressMetric.MAX_WEIGHT)
        assertNull(Progress.gain(one))
        val two = Progress.exerciseCurve(listOf(set(1, 5, 60.0), set(8, 5, 67.5)), ProgressMetric.MAX_WEIGHT)
        assertEquals(7.5, Progress.gain(two)!!, 0.001)
    }

    @Test
    fun `weekly volume fills empty weeks with zero`() {
        // Lundi 14 décembre 2026
        val today = LocalDate.of(2026, 12, 16)
        val days = listOf(
            DayVolume(LocalDate.of(2026, 12, 14).toEpochDay(), 1000.0),
            DayVolume(LocalDate.of(2026, 12, 16).toEpochDay(), 500.0),
            DayVolume(LocalDate.of(2026, 11, 30).toEpochDay(), 2000.0),
        )
        val weeks = Progress.weeklyVolume(days, today, weeks = 3)
        assertEquals(
            listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 14)),
            weeks.map { it.monday },
        )
        assertEquals(listOf(2000.0, 0.0, 1500.0), weeks.map { it.volumeKg })
    }

    @Test
    fun `sunday belongs to the week that started on monday`() {
        val sunday = LocalDate.of(2026, 12, 20)
        assertEquals(LocalDate.of(2026, 12, 14), Progress.mondayOf(sunday))
    }

    @Test
    fun `gains carry their sign`() {
        assertEquals("+7,5 kg", formatGain(7.5))
        assertEquals("−2 kg", formatGain(-2.0))
        assertEquals("stable", formatGain(0.0))
    }
}

class RestTimerTest {

    @Test
    fun `remaining time rounds up to the next second`() {
        val timer = RestTimer.start(90, nowMillis = 0)
        assertEquals(90, timer.remainingSeconds(0))
        assertEquals(1, timer.remainingSeconds(89_500))
        assertEquals(0, timer.remainingSeconds(90_000))
        assertEquals(0, timer.remainingSeconds(120_000))
    }

    @Test
    fun `elapsed fraction fills the bar`() {
        val timer = RestTimer.start(60, nowMillis = 0)
        assertEquals(0f, timer.elapsedFraction(0), 0.001f)
        assertEquals(0.5f, timer.elapsedFraction(30_000), 0.001f)
        assertEquals(1f, timer.elapsedFraction(90_000), 0.001f)
    }

    @Test
    fun `adding time pushes the end and grows the total`() {
        val timer = RestTimer.start(90, nowMillis = 0).adjusted(15, nowMillis = 10_000)!!
        assertEquals(105_000, timer.endsAtMillis)
        assertEquals(105, timer.totalSeconds)
    }

    @Test
    fun `removing more than what is left ends the rest`() {
        val timer = RestTimer.start(90, nowMillis = 0)
        assertNull(timer.adjusted(-15, nowMillis = 80_000))
    }

    @Test
    fun `rest reads as minutes and seconds`() {
        assertEquals("1:30", formatRest(90))
        assertEquals("0:05", formatRest(5))
    }
}
