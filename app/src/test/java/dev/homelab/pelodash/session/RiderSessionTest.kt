package dev.homelab.pelodash.session

import dev.homelab.pelodash.core.RideController
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RiderSessionTest {
    private var now = 0L
    private var timeout = 10
    private val recording = MutableStateFlow(false)
    private val riders = mutableListOf<Long?>()
    private val ride = object : RideController {
        override val metrics = MutableStateFlow(RideMetrics())
        override fun attach() = Unit
        override fun detach() = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun reset() { metrics.value = RideMetrics() }
    }
    private val session = RiderSession(ride, { timeout }, recording, { riders += it }, { now })
    private fun phase(p: RidePhase) { ride.metrics.value = RideMetrics(phase = p) }

    @Test fun asksAgainAfterTheTimeout() = runTest {
        assertFalse(session.chosen.value)
        session.choose(7)
        now = 599_999; session.checkIdle()
        assertTrue(session.chosen.value)
        now = 600_000; session.checkIdle()
        assertFalse(session.chosen.value)
        assertEquals(listOf(7L, null), riders)
    }

    @Test fun pedallingAndTouchesKeepTheSession() = runTest {
        session.choose(7)
        phase(RidePhase.Active)
        now = 3_600_000; session.checkIdle()
        phase(RidePhase.Paused)
        now += 500_000; session.touch()
        now += 500_000; session.checkIdle()
        assertTrue(session.chosen.value)
    }

    @Test fun zeroMeansNever() = runTest {
        timeout = 0
        session.choose(7)
        now = Long.MAX_VALUE / 2; session.checkIdle()
        assertTrue(session.chosen.value)
    }

    @Test fun abandonedRideEndsEvenIfNobodyWasChosen() = runTest {
        phase(RidePhase.Paused)
        now = 600_000; session.checkIdle()
        assertEquals(RidePhase.Ready, ride.metrics.value.phase)
    }

    @Test fun riderIsReleasedOnlyOnceTheRideIsSaved() = runTest {
        session.choose(7)
        recording.value = true
        launch { session.end() }
        runCurrent()
        assertEquals(listOf<Long?>(7), riders)
        recording.value = false
        runCurrent()
        assertEquals(listOf(7L, null), riders)
    }

    @Test fun someoneChosenWhileSavingIsNotReleased() = runTest {
        session.choose(7)
        recording.value = true
        launch { session.end() }
        runCurrent()
        session.choose(8)
        recording.value = false
        runCurrent()
        assertEquals(listOf<Long?>(7, 8), riders)
    }
}
