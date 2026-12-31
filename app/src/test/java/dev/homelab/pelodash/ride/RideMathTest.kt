package dev.homelab.pelodash.ride

import dev.homelab.pelodash.core.BikeSample
import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.Stat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideMathTest {
    private var now = 100_000L
    private val math = RideMath { now }.apply {
        attach()
        onLink(LinkState.Connected)
    }
    private val m get() = math.snapshot()

    private fun sample(watts: Float = 200f, rpm: Float = 80f, resistance: Float = 40f) =
        math.onSample(BikeSample(now, watts, rpm, resistance))

    /** Samples every [stepMs] for [ms], the first one a step from now. */
    private fun ride(ms: Long, watts: Float = 200f, rpm: Float = 80f, stepMs: Long = 200) {
        repeat((ms / stepMs).toInt()) {
            now += stepMs
            sample(watts, rpm)
        }
    }

    private fun idle(ms: Long) = repeat((ms / 200).toInt()) {
        now += 200
        math.tick()
    }

    @Test fun speedFit() {
        assertEquals(0f, speedMphFromPower(0f))
        assertEquals(0f, speedMphFromPower(0.09f))
        assertEquals(0f, speedMphFromPower(-10f))
        assertEquals(5.366f, speedMphFromPower(12.25f), 0.01f)
        assertEquals(16.215f, speedMphFromPower(100f), 0.01f)
        assertEquals(22.215f, speedMphFromPower(225f), 0.01f)
        assertTrue((0..25_000).all { speedMphFromPower(it / 10f) >= 0f })
        // The two halves of the fit nearly meet.
        assertEquals(speedMphFromPower(25.99f), speedMphFromPower(26f), 0.4f)
    }

    @Test fun calorieEstimate() {
        assertEquals(0.0, caloriesFromOutput(0.0), 0.0)
        assertEquals(99.59, caloriesFromOutput(100.0), 0.01)
    }

    @Test fun integratesSteadyRide() {
        sample()
        ride(3_600_000)
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(3_600_000L, m.elapsedMs)
        assertEquals(720f, m.outputKj, 0.1f)
        assertEquals(717f, m.caloriesKcal, 0.5f)
        assertEquals(speedMphFromPower(200f), m.distanceMi, 0.01f)
        assertEquals(200f, m.power.avg, 0.01f)
        assertEquals(80f, m.cadence.avg, 0.01f)
        assertEquals(40f, m.resistance.avg, 0.01f)
    }

    @Test fun usesRealSampleTimes() {
        sample(100f)
        listOf(100L, 900L, 350L, 1_650L).forEach { now += it; sample(100f) }
        assertEquals(0.3f, m.outputKj, 1e-5f)
    }

    @Test fun averagesAreTimeWeighted() {
        sample(100f)
        ride(8_000, watts = 100f, stepMs = 1_000)
        ride(2_000, watts = 300f, stepMs = 100)
        // Ten times the samples per second must not give the second part more weight.
        assertEquals(140f, m.power.avg, 2f)
        assertEquals(300f, m.power.max)
        assertEquals(300f, m.power.current)
    }

    @Test fun gapContributesNothingButElapsedRuns() {
        sample()
        ride(1_000)
        val before = m
        idle(2_400)
        sample()
        assertEquals(before.outputKj, m.outputKj)
        assertEquals(before.distanceMi, m.distanceMi)
        assertEquals(before.power.avg, m.power.avg)
        assertEquals(3_400L, m.elapsedMs)
        ride(1_000)
        assertEquals(0.4f, m.outputKj, 1e-4f)
    }

    @Test fun twoSecondGapStillCounts() {
        sample()
        now += 2_000
        sample()
        assertEquals(0.4f, m.outputKj, 1e-5f)
    }

    @Test fun suspendedProcessAddsNoTime() {
        sample()
        ride(1_000)
        now += 600_000
        math.tick()
        sample()
        assertEquals(1_000L, m.elapsedMs)
    }

    @Test fun ignoresOutOfOrderAndExpiredSamples() {
        sample(100f)
        now += 500
        math.onSample(BikeSample(now - 1_000, 900f, 80f, 40f))
        assertEquals(100f, m.power.current)
        math.reset()
        now += 10_000
        math.onSample(BikeSample(now - 3_000, 900f, 80f, 40f))
        assertEquals(RidePhase.Ready, m.phase)
        assertEquals(0f, m.power.current)
    }

    @Test fun startsOnlyWhenPedalling() {
        ride(5_000, watts = 0f, rpm = 0f)
        assertEquals(RidePhase.Ready, m.phase)
        assertEquals(0L, m.elapsedMs)
        assertEquals(40f, m.resistance.current)
        assertEquals(0f, m.resistance.max)
        sample()
        assertEquals(RidePhase.Active, m.phase)
    }

    @Test fun autoPausesAfterThreeSecondsAndResumes() {
        sample()
        ride(5_000)
        ride(2_800, watts = 0f, rpm = 0f)
        assertEquals(RidePhase.Active, m.phase)
        ride(10_000, watts = 0f, rpm = 0f)
        assertEquals(RidePhase.Paused, m.phase)
        val paused = m
        assertEquals(8_200L, paused.elapsedMs)
        ride(200)
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(paused.elapsedMs, m.elapsedMs)
        assertEquals(paused.outputKj, m.outputKj)
        ride(1_000)
        assertEquals(paused.elapsedMs + 1_000, m.elapsedMs)
        assertEquals(paused.outputKj + 0.2f, m.outputKj, 1e-4f)
    }

    @Test fun shortStopDoesNotPause() {
        sample()
        repeat(5) {
            ride(2_000, watts = 0f, rpm = 0f)
            ride(1_000)
        }
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(15_000L, m.elapsedMs)
    }

    @Test fun manualPauseDoesNotAutoResume() {
        sample()
        ride(2_000)
        math.pause()
        val paused = m
        ride(20_000, watts = 350f)
        assertEquals(RidePhase.Paused, m.phase)
        assertEquals(350f, m.power.current)
        assertEquals(paused.power.max, m.power.max)
        assertEquals(paused.power.avg, m.power.avg)
        assertEquals(paused.elapsedMs, m.elapsedMs)
        assertEquals(paused.outputKj, m.outputKj)
        assertEquals(paused.powerHistory, m.powerHistory)

        math.resume()
        ride(1_000)
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(paused.elapsedMs + 1_000, m.elapsedMs)
    }

    @Test fun pausingAnAutoPausedRideMakesItManual() {
        sample()
        ride(4_000, watts = 0f, rpm = 0f)
        assertEquals(RidePhase.Paused, m.phase)
        math.pause()
        ride(1_000)
        assertEquals(RidePhase.Paused, m.phase)
    }

    @Test fun resumingWithoutPedallingPausesAgainButStaysAutomatic() {
        sample()
        math.pause()
        ride(10_000, watts = 0f, rpm = 0f)
        math.resume()
        ride(2_800, watts = 0f, rpm = 0f)
        assertEquals(RidePhase.Active, m.phase)
        ride(400, watts = 0f, rpm = 0f)
        assertEquals(RidePhase.Paused, m.phase)
        ride(200)
        assertEquals(RidePhase.Active, m.phase)
    }

    @Test fun pauseAndResumeDoNothingBeforeTheRide() {
        math.pause()
        assertEquals(RidePhase.Ready, m.phase)
        math.resume()
        assertEquals(RidePhase.Ready, m.phase)
    }

    @Test fun resetZeroesTotalsAndAllowsANewRide() {
        math.onHeartRate(140)
        sample()
        ride(10_000)
        math.pause()
        math.reset()
        assertEquals(RidePhase.Ready, m.phase)
        assertEquals(0L, m.elapsedMs)
        assertEquals(0f, m.outputKj)
        assertEquals(0f, m.distanceMi)
        assertEquals(0f, m.caloriesKcal)
        assertEquals(Stat(current = 200f), m.power)
        assertEquals(Stat(current = 140f), m.heartRate)
        assertTrue(m.powerHistory.isEmpty())
        ride(1_200)
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(1_000L, m.elapsedMs)
        assertEquals(0.2f, m.outputKj, 1e-4f)
    }

    @Test fun linkLossZeroesLiveValuesThenPauses() {
        sample()
        ride(4_000)
        val before = m
        math.onLink(LinkState.Stale)
        assertEquals(LinkState.Stale, m.bikeState)
        assertEquals(RidePhase.Active, m.phase)
        listOf(m.power, m.cadence, m.resistance, m.speedMph).forEach { assertEquals(0f, it.current) }
        assertEquals(before.power.avg, m.power.avg)
        assertEquals(before.power.max, m.power.max)
        idle(10_000)
        assertEquals(RidePhase.Paused, m.phase)
        assertEquals(7_000L, m.elapsedMs)
        assertEquals(before.outputKj, m.outputKj)

        math.onLink(LinkState.Connected)
        ride(1_200)
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(before.outputKj + 0.2f, m.outputKj, 1e-4f)
    }

    @Test fun silentSourceDoesNotFreezeValues() {
        sample()
        idle(5_000)
        assertEquals(200f, m.power.current)
        idle(200)
        assertEquals(0f, m.power.current)
        idle(3_000)
        assertEquals(RidePhase.Paused, m.phase)
    }

    @Test fun elapsedTicksWithoutSamples() {
        sample()
        repeat(3) { now += 1_000; math.tick() }
        assertEquals(3_000L, m.elapsedMs)
    }

    @Test fun heartRateCountsOnlyValidReadings() {
        assertNull(m.heartRate)
        math.onHeartRate(180)
        idle(5_000)
        assertEquals(Stat(current = 180f), m.heartRate)
        math.onHeartRate(120)
        sample()
        ride(6_000)
        math.onHeartRate(null)
        ride(60_000)
        assertEquals(Stat(current = 0f, avg = 120f, max = 120f), m.heartRate)
        math.onHeartRate(0)
        assertEquals(0f, m.heartRate!!.current)
        math.onHeartRate(150)
        ride(2_000)
        val hr = m.heartRate
        assertNotNull(hr)
        assertEquals(127.5f, hr!!.avg, 0.01f)
        assertEquals(150f, hr.max)
    }

    @Test fun historyIsOnePointPerSecondAndBounded() {
        sample()
        ride(10_000)
        assertEquals(List(10) { 200f }, m.powerHistory)
        ride(400_000, watts = 100f)
        assertEquals(300, m.powerHistory.size)
        assertTrue(m.powerHistory.all { it == 100f })
    }

    @Test fun detachPausesAndIgnoresLateEvents() {
        sample()
        ride(2_000)
        math.detach()
        ride(1_000)
        assertEquals(RidePhase.Paused, m.phase)
        assertEquals(0f, m.power.current)
        assertEquals(LinkState.Idle, m.bikeState)
        math.attach()
        ride(1_200)
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(3_000L, m.elapsedMs)
    }
}
