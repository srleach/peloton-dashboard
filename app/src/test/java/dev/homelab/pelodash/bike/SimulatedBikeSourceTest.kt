package dev.homelab.pelodash.bike

import dev.homelab.pelodash.core.BikeSample
import dev.homelab.pelodash.core.LinkState
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SimulatedBikeSourceTest {
    @Test fun rideIsPlausibleAndIncludesStops() {
        val rider = SimulatedRider(Random(1))
        val ride = List(420 * 5) { rider.next(it * 200L) }
        assertTrue(ride.all { it.cadenceRpm in 0f..110f && it.powerW in 0f..400f && it.resistancePct in 0f..100f })
        assertTrue("hard interval", ride.slice(150 * 5..170 * 5).all { it.powerW > 180f })
        // The stop has to outlast the ride engine's three second auto-pause.
        assertTrue("stop", ride.takeLast(5 * 5).all { it.cadenceRpm == 0f && it.powerW == 0f })
        assertTrue("moving before the stop", ride.slice(10..400 * 5).all { it.cadenceRpm > 0f })
    }

    @Test fun emitsAtFiveHertzUntilStoppedAndCanRestart() = runTest {
        val source = SimulatedBikeSource(backgroundScope) { currentTime }
        val seen = mutableListOf<BikeSample>()
        backgroundScope.launch { source.samples.collect { seen += it } }
        runCurrent()
        source.start()
        source.start()
        assertEquals(LinkState.Connected, source.state.value)
        advanceTimeBy(2_000)
        assertEquals(10, seen.size)
        source.stop()
        advanceTimeBy(2_000)
        assertEquals(10, seen.size)
        assertEquals(LinkState.Idle, source.state.value)
        assertTrue(source.samples.replayCache.isEmpty())
        source.start()
        advanceTimeBy(1_000)
        assertEquals(15, seen.size)
    }
}
