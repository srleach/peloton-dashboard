package dev.homelab.pelodash.ui

import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.Stat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatTest {
    @Test fun `trace scale steps by 50 W from 100 W`() {
        assertEquals(100, traceCeiling(emptyList()))
        assertEquals(100, traceCeiling(listOf(100f)))
        assertEquals(150, traceCeiling(listOf(20f, 101f)))
        assertEquals(400, traceCeiling(listOf(380f)))
    }

    @Test fun `heart rate counts as recorded only once the ride has readings`() {
        assertNull(RideMetrics().recordedHeartRate)
        assertNull(RideMetrics(heartRate = Stat(current = 120f)).recordedHeartRate)
        val afterDropout = Stat(current = 0f, avg = 118f, max = 131f)
        assertEquals(afterDropout, RideMetrics(heartRate = afterDropout).recordedHeartRate)
    }

    @Test fun `summary is outdated once the ride continues`() {
        val summary = RideMetrics(phase = RidePhase.Paused, elapsedMs = 60_000)
        assertFalse(summary.continuedSince(summary))
        assertTrue(summary.copy(phase = RidePhase.Active).continuedSince(summary))
        assertTrue(summary.copy(elapsedMs = 90_000).continuedSince(summary))
    }

    @Test
    fun axisStepsAreRoundAndCoverTheMaximum() {
        for (max in listOf(0.3f, 1f, 7.2f, 40f, 99f, 1234f)) {
            val step = axisStep(max)
            assertTrue("$max / $step", max / step <= 4.001f && max / step > 1.5f)
        }
        assertEquals(20f, axisStep(80f), 0.001f)
        assertEquals(1f, axisStep(0f), 0f)
    }
}
