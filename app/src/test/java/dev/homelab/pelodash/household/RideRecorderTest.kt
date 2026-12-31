package dev.homelab.pelodash.household

import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideRecorderTest {
    private val saved = linkedMapOf<Long, RideRecord>()
    private var writes = 0
    private val sink = object : RideSink {
        override suspend fun saveRide(ride: RideRecord): Long {
            writes++
            val id = if (ride.id == 0L) saved.size + 1L else ride.id
            saved[id] = ride.copy(id = id)
            return id
        }
    }
    private val recorder = RideRecorder(sink) { 1_000_000L }
    private fun at(sec: Int, phase: RidePhase = RidePhase.Active) =
        RideMetrics(phase = phase, elapsedMs = sec * 1000L, distanceMi = sec / 100f)

    @Test fun checkpointsThenFinalisesOneRow() = runTest {
        for (s in 0..100) recorder.onUpdate(at(s), 7)
        recorder.onUpdate(RideMetrics(), 7)
        assertEquals(1, saved.size)
        assertEquals(100_000L, saved.values.single().durationMs)
        assertTrue("wrote $writes times", writes <= 5)
    }

    @Test fun liveRideIsKnownUntilItIsSaved() = runTest {
        for (s in 0..70) recorder.onUpdate(at(s), null)
        assertEquals(1L, recorder.liveRideId.value)
        assertTrue(recorder.recording.value)
        recorder.onUpdate(RideMetrics(), null)
        assertEquals(0L, recorder.liveRideId.value)
        assertEquals(false, recorder.recording.value)
        assertEquals(null, saved.values.single().riderId)
    }

    @Test fun shortRideIsDiscarded() = runTest {
        for (s in 0..59) recorder.onUpdate(at(s), 7)
        recorder.onUpdate(RideMetrics(), 7)
        assertTrue(saved.isEmpty())
    }

    @Test fun missedResetStartsANewRide() = runTest {
        for (s in 0..70) recorder.onUpdate(at(s), 7)
        for (s in 0..80) recorder.onUpdate(at(s), 7)
        recorder.onUpdate(RideMetrics(), 7)
        assertEquals(listOf(70_000L, 80_000L), saved.values.map { it.durationMs })
    }

    @Test fun rideFollowsRiderChangeEvenWhilePaused() = runTest {
        for (s in 0..70) recorder.onUpdate(at(s), null)
        recorder.onUpdate(at(70, RidePhase.Paused), null)
        recorder.onUpdate(at(70, RidePhase.Paused), 3)
        assertEquals(3L, saved.values.single().riderId)
    }

    @Test fun switchingRiderAfterResetDoesNotMoveTheFinishedRide() = runTest {
        for (s in 0..70) recorder.onUpdate(at(s), 1)
        recorder.onUpdate(RideMetrics(), 1)
        recorder.onUpdate(RideMetrics(), 2)
        assertEquals(1L, saved.values.single().riderId)
    }
}
