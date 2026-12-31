package dev.homelab.pelodash.ride

import android.os.SystemClock
import dev.homelab.pelodash.core.BikeSource
import dev.homelab.pelodash.core.HeartRateSource
import dev.homelab.pelodash.core.RideController
import dev.homelab.pelodash.core.RideMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Feeds [RideMath] from the sources and publishes its state. Starts and stops the bike source with
 * the ride; the heart rate source has its own lifecycle.
 */
class RideEngine(
    private val bike: BikeSource,
    private val heartRate: HeartRateSource,
    private val scope: CoroutineScope,
    clock: () -> Long = SystemClock::elapsedRealtime,
) : RideController {
    private val math = RideMath(clock)
    private val mutableMetrics = MutableStateFlow(RideMetrics())
    override val metrics = mutableMetrics.asStateFlow()
    private var job: Job? = null

    @Synchronized
    override fun attach() {
        if (job?.isActive == true) return
        math.attach()
        bike.start()
        job = scope.launch {
            launch { bike.state.collect(math::onLink) }
            launch { bike.samples.collect(math::onSample) }
            launch { heartRate.bpm.collect(math::onHeartRate) }
            while (true) {
                math.tick()
                publish()
                delay(PUBLISH_INTERVAL_MS)
            }
        }
    }

    @Synchronized
    override fun detach() {
        job?.cancel()
        job = null
        bike.stop()
        math.detach()
        publish()
    }

    override fun pause() {
        math.pause()
        publish()
    }

    override fun resume() {
        math.resume()
        publish()
    }

    override fun reset() {
        math.reset()
        publish()
    }

    /** Locked so that a slow ticker cannot overwrite a button press with an older snapshot. */
    private fun publish() = synchronized(mutableMetrics) { mutableMetrics.value = math.snapshot() }

    private companion object {
        const val PUBLISH_INTERVAL_MS = 200L
    }
}
