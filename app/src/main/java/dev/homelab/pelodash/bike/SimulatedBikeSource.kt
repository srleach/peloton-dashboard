package dev.homelab.pelodash.bike

import android.os.SystemClock
import dev.homelab.pelodash.core.BikeSample
import dev.homelab.pelodash.core.BikeSource
import dev.homelab.pelodash.core.LinkState
import kotlin.math.pow
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A made-up ride for development away from the bike. */
class SimulatedBikeSource(
    private val scope: CoroutineScope,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : BikeSource {
    private val mutableState = MutableStateFlow(LinkState.Idle)
    override val state = mutableState.asStateFlow()

    private val mutableSamples =
        MutableSharedFlow<BikeSample>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val samples = mutableSamples.asSharedFlow()

    private var job: Job? = null

    @Synchronized
    override fun start() {
        if (job?.isActive == true) return
        mutableState.value = LinkState.Connected
        job = scope.launch {
            val rider = SimulatedRider()
            while (true) {
                mutableSamples.tryEmit(rider.next(clock()))
                delay(SAMPLE_INTERVAL_MS)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Synchronized
    override fun stop() {
        job?.cancel()
        mutableSamples.resetReplayCache()
        mutableState.value = LinkState.Idle
    }
}

private const val SAMPLE_INTERVAL_MS = 200L

/** Two minutes of warmup, then a repeating five minutes of intervals ending in a short stop. */
internal class SimulatedRider(private val random: Random = Random.Default) {
    private var step = 0
    private var cadence = 0f
    private var resistance = 20f

    /** Advances the ride by one sample interval. */
    fun next(timeMs: Long): BikeSample {
        val (targetCadence, targetResistance) = target(step++ * SAMPLE_INTERVAL_MS / 1000f)
        cadence += (targetCadence - cadence) * 0.15f
        resistance += (targetResistance - resistance) * 0.1f
        if (targetCadence == 0f && cadence < 5f) cadence = 0f

        val rpm = if (cadence == 0f) 0f else (cadence + random.wobble(1.5f)).coerceAtLeast(1f)
        // Roughly the bike's own curve: about 90 W at 80 rpm and 35%.
        val watts = 90f * (rpm / 80f).pow(2f) * (resistance / 35f).pow(1.9f) * (1f + random.wobble(0.03f))
        return BikeSample(timeMs, watts, rpm.toInt().toFloat(), resistance.toInt().toFloat())
    }

    private fun target(seconds: Float): Pair<Float, Float> {
        if (seconds < WARMUP_S) {
            val progress = seconds / WARMUP_S
            return 65f + 20f * progress to 20f + 14f * progress
        }
        val inCycle = (seconds - WARMUP_S) % 300f
        return when {
            inCycle < 60f || inCycle in 150f..210f -> 95f to 50f
            inCycle < 285f -> 82f to 33f
            else -> 0f to 33f
        }
    }

    private fun Random.wobble(size: Float) = (nextFloat() * 2f - 1f) * size

    private companion object {
        const val WARMUP_S = 120f
    }
}
