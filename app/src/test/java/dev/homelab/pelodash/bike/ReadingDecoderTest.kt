package dev.homelab.pelodash.bike

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingDecoderTest {
    private val decoder = ReadingDecoder()

    private fun resistance(raw: Int) = decoder.decode(0, 80, 10_000, raw).resistancePct

    @Test fun convertsUnits() {
        val sample = decoder.decode(1234, 87, 15_250, 42)
        assertEquals(1234L, sample.timeMs)
        assertEquals(87f, sample.cadenceRpm)
        assertEquals(152.5f, sample.powerW)
        assertEquals(42f, sample.resistancePct)
    }

    @Test fun clampsAbsurdValues() {
        val high = decoder.decode(0, Long.MAX_VALUE, Long.MAX_VALUE, Int.MAX_VALUE)
        assertEquals(250f, high.cadenceRpm)
        assertEquals(2500f, high.powerW)
        assertEquals(100f, high.resistancePct)
        val low = decoder.decode(0, -5, -5, -5)
        assertEquals(0f, low.cadenceRpm)
        assertEquals(0f, low.powerW)
        assertEquals(0f, low.resistancePct)
    }

    @Test fun hidesSingleResistanceSpike() {
        assertEquals(listOf(30f, 30f, 30f, 30f), listOf(30, 90, 30, 30).map(::resistance))
    }

    @Test fun followsSustainedResistanceChange() {
        assertEquals(listOf(30f, 30f, 30f, 45f), listOf(30, 45, 45, 45).map(::resistance))
        assertEquals(20f, resistance(20))
    }

    @Test fun resetForgetsEarlierReadings() {
        resistance(10)
        decoder.reset()
        assertEquals(50f, resistance(50))
    }
}
