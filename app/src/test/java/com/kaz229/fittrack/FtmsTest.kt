package com.kaz229.fittrack

import com.kaz229.fittrack.data.treadmill.ControlResult
import com.kaz229.fittrack.data.treadmill.ControlResponse
import com.kaz229.fittrack.data.treadmill.FtmsControl
import com.kaz229.fittrack.data.treadmill.FtmsFeatures
import com.kaz229.fittrack.data.treadmill.SettingRange
import com.kaz229.fittrack.data.treadmill.TreadmillDataParser
import com.kaz229.fittrack.data.treadmill.TreadmillSnapshot
import com.kaz229.fittrack.data.treadmill.describeMachineStatus
import com.kaz229.fittrack.data.treadmill.hexToBytes
import com.kaz229.fittrack.data.treadmill.parseHeartRate
import com.kaz229.fittrack.data.treadmill.toHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FtmsTest {

    @Test
    fun `a bare frame carries the instantaneous speed`() {
        val data = TreadmillDataParser.parse(hexToBytes("00-00-F4-01"))!!
        assertEquals(5.0, data.speedKmh!!, 0.001)
        assertEquals(0, data.reservedFlags)
        assertFalse(data.truncated)
    }

    @Test
    fun `every announced field is read in the order of the standard`() {
        // Vitesse moyenne, distance, inclinaison, énergie, cardio, temps écoulé
        val frame = "8E-05" + "-52-03" + "-20-03" + "-D2-04-00" + "-14-00-FF-7F" +
            "-64-00-FF-FF-FF" + "-8E" + "-58-02"
        val data = TreadmillDataParser.parse(hexToBytes(frame))!!
        assertEquals(8.5, data.speedKmh!!, 0.001)
        assertEquals(8.0, data.averageSpeedKmh!!, 0.001)
        assertEquals(1234, data.totalDistanceM)
        assertEquals(2.0, data.inclinePercent!!, 0.001)
        assertNull("0x7FFF veut dire « non disponible »", data.rampAngleDeg)
        assertEquals(100, data.totalEnergyKcal)
        assertEquals(142, data.heartRate)
        assertEquals(600, data.elapsedSeconds)
        assertEquals(0, data.trailingBytes)
        assertFalse(data.truncated)
    }

    @Test
    fun `a reserved flag like the FitShow 0x2000 does not prevent decoding`() {
        val data = TreadmillDataParser.parse(hexToBytes("00-20-F4-01-AA-BB"))!!
        assertEquals(5.0, data.speedKmh!!, 0.001)
        assertEquals(0x2000, data.reservedFlags)
        assertEquals(2, data.trailingBytes)
    }

    @Test
    fun `a short frame keeps what it has and says so`() {
        val data = TreadmillDataParser.parse(hexToBytes("04-00-F4-01-10"))!!
        assertEquals(5.0, data.speedKmh!!, 0.001)
        assertNull(data.totalDistanceM)
        assertTrue(data.truncated)
    }

    @Test
    fun `too short to hold flags is no frame at all`() {
        assertNull(TreadmillDataParser.parse(hexToBytes("00")))
    }

    @Test
    fun `split frames are stitched back together`() {
        val first = TreadmillDataParser.parse(hexToBytes("00-00-F4-01"))!!
        // Bit « More Data » à 1 : pas de vitesse, seulement la distance
        val second = TreadmillDataParser.parse(hexToBytes("05-00-E8-03-00"))!!
        assertNull(second.speedKmh)
        val snapshot = TreadmillSnapshot().update(first).update(second)
        assertEquals(5.0, snapshot.speedKmh, 0.001)
        assertEquals(1000, snapshot.totalDistanceM)
    }

    @Test
    fun `features say what the treadmill measures and accepts`() {
        // Machine : distance (2), inclinaison (3) ; cibles : vitesse (0), inclinaison (1)
        val features = FtmsFeatures.parse(hexToBytes("0C-00-00-00-03-00-00-00"))!!
        assertTrue(features.measuresDistance)
        assertTrue(features.measuresInclination)
        assertFalse(features.measuresHeartRate)
        assertTrue(features.canSetSpeed)
        assertTrue(features.canSetInclination)
    }

    @Test
    fun `speed range is read in hundredths of km per hour`() {
        val range = SettingRange.parseSpeed(hexToBytes("64-00-B0-04-0A-00"))!!
        assertEquals(1.0, range.min, 0.001)
        assertEquals(12.0, range.max, 0.001)
        assertEquals(0.1, range.step, 0.001)
    }

    @Test
    fun `a target is clamped to the range and rounded to its step`() {
        val range = SettingRange(min = 1.0, max = 12.0, step = 0.1)
        assertEquals(12.0, range.clamp(15.0), 0.001)
        assertEquals(1.0, range.clamp(0.0), 0.001)
        assertEquals(8.5, range.clamp(8.47), 0.001)
    }

    @Test
    fun `commands are encoded little endian`() {
        assertEquals("02-52-03", FtmsControl.setSpeed(8.5).toHex())
        assertEquals("03-F1-FF", FtmsControl.setInclination(-1.5).toHex())
        assertEquals("03-14-00", FtmsControl.setInclination(2.0).toHex())
        assertEquals("08-01", FtmsControl.stop().toHex())
        assertEquals("08-02", FtmsControl.pause().toHex())
        assertEquals("07", FtmsControl.start().toHex())
        assertEquals("00", FtmsControl.requestControl().toHex())
    }

    @Test
    fun `control point responses name the command and its outcome`() {
        val response = ControlResponse.parse(hexToBytes("80-02-01"))!!
        assertEquals(FtmsControl.SET_TARGET_SPEED, response.requestOpCode)
        assertEquals(ControlResult.SUCCESS, response.result)
        assertEquals(ControlResult.NOT_PERMITTED, ControlResponse.parse(hexToBytes("80-07-05"))!!.result)
        assertNull(ControlResponse.parse(hexToBytes("02-01")))
    }

    @Test
    fun `machine status is told in plain words`() {
        assertEquals("Tapis en pause", describeMachineStatus(hexToBytes("02-02")))
        assertEquals("Tapis arrêté", describeMachineStatus(hexToBytes("02-01")))
        assertEquals("Vitesse cible : 8,5 km/h", describeMachineStatus(hexToBytes("05-52-03")))
    }

    @Test
    fun `heart rate fits on eight or sixteen bits`() {
        assertEquals(140, parseHeartRate(hexToBytes("00-8C")))
        assertEquals(140, parseHeartRate(hexToBytes("01-8C-00")))
        assertNull(parseHeartRate(hexToBytes("00-00")))
    }
}
