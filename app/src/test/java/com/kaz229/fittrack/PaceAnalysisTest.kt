package com.kaz229.fittrack

import com.kaz229.fittrack.data.treadmill.PaceAnalyzer
import com.kaz229.fittrack.data.treadmill.PacePoint
import com.kaz229.fittrack.data.treadmill.TreadmillEnergy
import com.kaz229.fittrack.data.treadmill.TreadmillRecorder
import com.kaz229.fittrack.data.treadmill.TreadmillSnapshot
import com.kaz229.fittrack.ui.formatDistance
import com.kaz229.fittrack.ui.formatDuration
import com.kaz229.fittrack.ui.formatPace
import com.kaz229.fittrack.ui.formatPaceFromSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceAnalysisTest {

    private fun record(speeds: List<Double>, weightKg: Double = 70.0): TreadmillRecorder {
        val recorder = TreadmillRecorder(weightKg)
        speeds.forEach { recorder.tick(TreadmillSnapshot(speedKmh = it), secondsSinceLastFrame = 1.0) }
        return recorder
    }

    @Test
    fun `a steady run gives even kilometre splits`() {
        // 10 km/h pendant 12 minutes : 2 km à 6'00" /km
        val recorder = record(List(720) { 10.0 })
        assertEquals(2000.0, recorder.distanceM, 0.5)
        val analysis = PaceAnalyzer.analyze(recorder.points)!!
        assertEquals(720, analysis.movingSeconds)
        assertEquals(360.0, analysis.averagePaceSecondsPerKm!!, 0.5)
        assertEquals(360.0, analysis.bestPaceSecondsPerKm!!, 0.5)
        assertEquals(2, analysis.splits.size)
        analysis.splits.forEach { assertEquals(360.0, it.seconds, 0.5) }
    }

    @Test
    fun `a faster second kilometre shows in the splits and the best pace`() {
        // 1 km à 10 km/h (360 s), puis 1 km à 12 km/h (300 s)
        val recorder = record(List(360) { 10.0 } + List(300) { 12.0 })
        val analysis = PaceAnalyzer.analyze(recorder.points)!!
        assertEquals(2, analysis.splits.size)
        assertEquals(360.0, analysis.splits[0].seconds, 1.0)
        assertEquals(300.0, analysis.splits[1].seconds, 1.0)
        assertEquals(300.0, analysis.bestPaceSecondsPerKm!!, 0.5)
        assertEquals(12.0, analysis.maxSpeedKmh, 0.001)
    }

    @Test
    fun `a short last kilometre is kept as a partial split`() {
        // 1,5 km à 9 km/h : 600 s
        val recorder = record(List(600) { 9.0 })
        val splits = PaceAnalyzer.analyze(recorder.points)!!.splits
        assertEquals(2, splits.size)
        assertEquals(500.0, splits[1].distanceM, 1.0)
        assertEquals(400.0, splits[1].paceSecondsPerKm, 1.0)
    }

    @Test
    fun `calibration scales distance and pace`() {
        val recorder = record(List(360) { 10.0 })
        val analysis = PaceAnalyzer.analyze(recorder.points, calibration = 0.95)!!
        assertEquals(950.0, analysis.distanceM, 1.0)
    }

    @Test
    fun `a stopped belt or a silent treadmill does not count`() {
        val recorder = TreadmillRecorder(70.0)
        assertFalse(recorder.tick(TreadmillSnapshot(speedKmh = 0.0), 1.0))
        assertFalse(recorder.tick(TreadmillSnapshot(speedKmh = 8.0), secondsSinceLastFrame = 10.0))
        assertFalse(recorder.started)
        assertTrue(recorder.tick(TreadmillSnapshot(speedKmh = 8.0), 1.0))
        assertEquals(1, recorder.movingSeconds)
    }

    @Test
    fun `too few points give no analysis`() {
        assertNull(PaceAnalyzer.analyze(listOf(PacePoint(0, 10.0, 0.0))))
    }

    @Test
    fun `running costs more than walking and climbing costs more than flat`() {
        assertEquals(3.38, TreadmillEnergy.met(5.0, 0.0), 0.01)
        assertEquals(10.52, TreadmillEnergy.met(10.0, 0.0), 0.01)
        assertTrue(TreadmillEnergy.met(5.0, 5.0) > TreadmillEnergy.met(5.0, 0.0))
    }

    @Test
    fun `an hour of brisk walking burns a plausible amount`() {
        val recorder = record(List(3600) { 5.0 }, weightKg = 80.0)
        // 3,38 MET × 3,5 × 80 / 200 × 60 ≈ 284 kcal
        assertEquals(284.0, recorder.kcal, 2.0)
    }

    @Test
    fun `paces read like a running watch`() {
        assertEquals("5'32\" /km", formatPace(332.0))
        assertEquals("5'00\" /km", formatPaceFromSpeed(12.0))
        assertEquals("–", formatPace(null))
        assertEquals("850 m", formatDistance(850.0))
        assertEquals("5,24 km", formatDistance(5240.0))
        assertEquals("1:02:30", formatDuration(3750))
        assertEquals("4:05", formatDuration(245))
    }
}
