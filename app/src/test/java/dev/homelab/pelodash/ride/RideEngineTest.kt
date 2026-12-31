package dev.homelab.pelodash.ride

import dev.homelab.pelodash.core.BikeSample
import dev.homelab.pelodash.core.BikeSource
import dev.homelab.pelodash.core.HeartRateSource
import dev.homelab.pelodash.core.HrDevice
import dev.homelab.pelodash.core.HrStatus
import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.RidePhase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RideEngineTest {
    private class FakeBike : BikeSource {
        override val state = MutableStateFlow(LinkState.Idle)
        override val samples = MutableSharedFlow<BikeSample>(replay = 1, extraBufferCapacity = 64)
        var starts = 0
        override fun start() { starts++; state.value = LinkState.Connected }
        override fun stop() { state.value = LinkState.Idle }
    }

    private class FakeHeartRate : HeartRateSource {
        override val status = MutableStateFlow(HrStatus())
        override val bpm = MutableStateFlow<Int?>(null)
        override val scanning = MutableStateFlow(false)
        override val devices = MutableStateFlow(emptyList<HrDevice>())
        override fun startScan() = Unit
        override fun stopScan() = Unit
        override fun connect(device: HrDevice) = Unit
        override fun connectRemembered() = Unit
        override fun forget() = Unit
        override fun stop() = Unit
    }

    private val bike = FakeBike()
    private val hr = FakeHeartRate()

    private fun TestScope.engine() = RideEngine(bike, hr, backgroundScope) { currentTime }

    private fun TestScope.pedal(ms: Long, stepMs: Long) = repeat((ms / stepMs).toInt()) {
        bike.samples.tryEmit(BikeSample(currentTime, 150f + it % 7, 80f, 35f))
        advanceTimeBy(stepMs)
        runCurrent()
    }

    @Test fun publishesRideAtNoMoreThanFiveHertz() = runTest {
        val engine = engine()
        engine.attach()
        engine.attach()
        assertEquals(1, bike.starts)
        runCurrent()
        var updates = 0
        backgroundScope.launch { engine.metrics.collect { updates++ } }
        runCurrent()
        hr.bpm.value = 130
        pedal(10_000, stepMs = 20)
        assertTrue("$updates updates", updates in 40..52)
        val m = engine.metrics.value
        assertEquals(RidePhase.Active, m.phase)
        assertEquals(LinkState.Connected, m.bikeState)
        assertEquals(10_000f, m.elapsedMs.toFloat(), 200f)
        assertEquals(130f, m.heartRate!!.current)
    }

    @Test fun buttonsPublishImmediately() = runTest {
        val engine = engine()
        engine.attach()
        pedal(2_000, stepMs = 200)
        engine.pause()
        assertEquals(RidePhase.Paused, engine.metrics.value.phase)
        engine.resume()
        assertEquals(RidePhase.Active, engine.metrics.value.phase)
        engine.reset()
        assertEquals(RidePhase.Ready, engine.metrics.value.phase)
        assertEquals(0L, engine.metrics.value.elapsedMs)
    }

    @Test fun detachStopsAndReattachContinuesTheRide() = runTest {
        val engine = engine()
        engine.attach()
        pedal(2_000, stepMs = 200)
        engine.detach()
        val stopped = engine.metrics.value
        assertEquals(RidePhase.Paused, stopped.phase)
        assertEquals(LinkState.Idle, stopped.bikeState)
        pedal(5_000, stepMs = 200)
        assertEquals(stopped, engine.metrics.value)
        engine.attach()
        pedal(2_000, stepMs = 200)
        assertEquals(RidePhase.Active, engine.metrics.value.phase)
        assertTrue(engine.metrics.value.outputKj > stopped.outputKj)
    }
}
