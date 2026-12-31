package dev.homelab.pelodash.hr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HrMeasurementTest {
    private fun parse(vararg bytes: Int) = HrMeasurement.parse(ByteArray(bytes.size) { bytes[it].toByte() })

    @Test fun `one byte rate is unsigned`() = assertEquals(HrMeasurement(200), parse(0x00, 200))

    @Test fun `two byte rate is little endian`() = assertEquals(HrMeasurement(0x0102), parse(0x01, 0x02, 0x01))

    @Test fun `contact bits`() {
        assertEquals(80, parse(0x06, 80)?.bpm) // supported, detected
        assertNull(parse(0x04, 80)!!.bpm) // supported, not detected
        assertEquals(80, parse(0x02, 80)?.bpm) // not supported, so the detected bit means nothing
    }

    @Test fun `zero is no reading`() {
        assertEquals(HrMeasurement(null), parse(0x00, 0))
        assertEquals(HrMeasurement(null), parse(0x01, 0, 0))
    }

    @Test fun `energy and intervals follow the rate`() {
        assertEquals(HrMeasurement(72, 300, listOf(1024, 853)), parse(0x18, 72, 0x2C, 0x01, 0x00, 0x04, 0x55, 0x03))
        assertEquals(HrMeasurement(72, null, listOf(1024)), parse(0x11, 72, 0, 0x00, 0x04))
    }

    @Test fun `truncated optional fields keep the rate`() {
        assertEquals(HrMeasurement(72), parse(0x18, 72, 0x2C))
        assertEquals(HrMeasurement(72, null, listOf(1024)), parse(0x10, 72, 0x00, 0x04, 0x55))
        assertEquals(HrMeasurement(72), parse(0x10, 72))
    }

    @Test fun `packets without a rate are rejected`() {
        assertNull(parse())
        assertNull(parse(0x00))
        assertNull(parse(0x01, 72))
    }
}
