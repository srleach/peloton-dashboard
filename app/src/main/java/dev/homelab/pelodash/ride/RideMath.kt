package dev.homelab.pelodash.ride

import dev.homelab.pelodash.core.BikeSample
import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.Stat
import kotlin.math.sqrt

/** Published fit of the speed the original Peloton Bike displays for a given power. */
internal fun speedMphFromPower(watts: Float): Float {
    if (watts < 0.1f) return 0f
    val s = sqrt(watts)
    val mph = if (watts < 26f) {
        0.057f - 0.172f * s + 0.759f * s * s - 0.079f * s * s * s
    } else {
        -1.635f + 2.325f * s - 0.064f * s * s + 0.001f * s * s * s
    }
    return mph.coerceAtLeast(0f)
}

/**
 * An estimate: assumes the body turns 24% of the energy it burns into work at the pedals, which is
 * typical for cycling but varies between riders.
 */
internal fun caloriesFromOutput(outputKj: Double): Double = outputKj / 4.184 / 0.24

/**
 * All ride state and arithmetic, free of Android and coroutines. Thread safe.
 *
 * [clock] must share the timebase of [BikeSample.timeMs]. Call [tick] at least once a second.
 */
internal class RideMath(private val clock: () -> Long) {
    private var phase = RidePhase.Ready
    private var pausedByRider = false
    private var attached = false
    private var link = LinkState.Idle

    /** Latest reading, or null when the bike is not delivering any. */
    private var live: BikeSample? = null
    private var bpm: Int? = null

    /** Start of the interval that the next sample completes; null when there is none to count. */
    private var integrateFrom: BikeSample? = null
    private var lastAdvanceMs = clock()
    private var stoppedSinceMs = lastAdvanceMs

    private var elapsedMs = 0L
    private var outputKj = 0.0
    private var distanceMi = 0.0
    private val power = Average()
    private val cadence = Average()
    private val resistance = Average()
    private val speed = Average()
    private val heartRate = Average()
    private val history = ArrayDeque<Float>()
    /** Immutable copy of [history], rebuilt only when it changes. */
    private var publishedHistory = emptyList<Float>()

    @Synchronized
    fun attach() {
        attached = true
        advance()
    }

    @Synchronized
    fun detach() {
        advance()
        attached = false
        link = LinkState.Idle
        bpm = null
        dropLive()
        if (phase == RidePhase.Active) enterPause(byRider = false)
    }

    @Synchronized
    fun tick() = advance()

    @Synchronized
    fun onLink(state: LinkState) {
        if (!attached) return
        advance()
        link = state
        if (state != LinkState.Connected) dropLive()
    }

    @Synchronized
    fun onHeartRate(reading: Int?) {
        if (!attached) return
        advance()
        bpm = reading?.takeIf { it > 0 }
    }

    @Synchronized
    fun onSample(sample: BikeSample) {
        if (!attached) return
        advance()
        // A replayed reading from an earlier session says nothing about the present.
        if (lastAdvanceMs - sample.timeMs > MAX_SAMPLE_GAP_MS) return
        val previous = live
        if (previous != null && sample.timeMs < previous.timeMs) return
        // With no previous reading the pedals already counted as stopped.
        if (sample.cadenceRpm <= 0f && previous != null && previous.cadenceRpm > 0f) stoppedSinceMs = lastAdvanceMs
        live = sample

        val autoPaused = phase == RidePhase.Paused && !pausedByRider
        if (sample.cadenceRpm > 0f && (phase == RidePhase.Ready || autoPaused)) enterActive()
        if (phase == RidePhase.Active) {
            integrateFrom?.let { integrate(it, sample) }
            integrateFrom = sample
            power.peak(sample.powerW)
            cadence.peak(sample.cadenceRpm)
            resistance.peak(sample.resistancePct)
            speed.peak(speedMphFromPower(sample.powerW))
        }
    }

    @Synchronized
    fun pause() {
        advance()
        if (phase != RidePhase.Ready) enterPause(byRider = true)
    }

    @Synchronized
    fun resume() {
        advance()
        if (phase == RidePhase.Paused) enterActive()
    }

    @Synchronized
    fun reset() {
        advance()
        phase = RidePhase.Ready
        pausedByRider = false
        integrateFrom = null
        elapsedMs = 0
        outputKj = 0.0
        distanceMi = 0.0
        listOf(power, cadence, resistance, speed, heartRate).forEach { it.clear() }
        history.clear()
        publishedHistory = emptyList()
    }

    @Synchronized
    fun snapshot(): RideMetrics {
        val watts = live?.powerW ?: 0f
        return RideMetrics(
            phase = phase,
            elapsedMs = elapsedMs,
            power = power.stat(watts),
            cadence = cadence.stat(live?.cadenceRpm ?: 0f),
            resistance = resistance.stat(live?.resistancePct ?: 0f),
            speedMph = speed.stat(speedMphFromPower(watts)),
            // Current is zero after a dropout, so that the averages still reach the ride summary.
            heartRate = if (bpm != null || heartRate.hasData) heartRate.stat(bpm?.toFloat() ?: 0f) else null,
            distanceMi = distanceMi.toFloat(),
            outputKj = outputKj.toFloat(),
            caloriesKcal = caloriesFromOutput(outputKj).toFloat(),
            powerHistory = publishedHistory,
            bikeState = link,
        )
    }

    /** Brings time-driven state up to now. Every entry point calls this before changing anything. */
    private fun advance() {
        val now = clock()
        val from = lastAdvanceMs
        lastAdvanceMs = now
        live?.let { if (now - it.timeMs > SAMPLE_EXPIRY_MS) dropLive() }
        if (phase != RidePhase.Active) return

        val stopped = (live?.cadenceRpm ?: 0f) <= 0f
        val pauseAt = stoppedSinceMs + AUTO_PAUSE_MS
        val autoPause = stopped && now >= pauseAt
        accrue((if (autoPause) pauseAt else now) - from)
        if (autoPause) enterPause(byRider = false)
    }

    private fun accrue(deltaMs: Long) {
        // A long gap between ticks means the process was suspended, not that the rider rode through it.
        if (deltaMs !in 1..MAX_TICK_GAP_MS) return
        bpm?.let {
            heartRate.add(it.toFloat(), deltaMs)
            heartRate.peak(it.toFloat())
        }
        val secondsBefore = elapsedMs / 1000
        elapsedMs += deltaMs
        val newSeconds = (elapsedMs / 1000 - secondsBefore).toInt()
        if (newSeconds > 0) {
            repeat(newSeconds) { history.addLast(live?.powerW ?: 0f) }
            while (history.size > MAX_HISTORY) history.removeFirst()
            publishedHistory = history.toList()
        }
    }

    private fun integrate(from: BikeSample, to: BikeSample) {
        val deltaMs = to.timeMs - from.timeMs
        if (deltaMs !in 1..MAX_SAMPLE_GAP_MS) return
        val watts = (from.powerW + to.powerW) / 2
        val mph = (speedMphFromPower(from.powerW) + speedMphFromPower(to.powerW)) / 2
        outputKj += watts * deltaMs / 1e6
        distanceMi += mph * deltaMs / 3.6e6
        power.add(watts, deltaMs)
        speed.add(mph, deltaMs)
        cadence.add((from.cadenceRpm + to.cadenceRpm) / 2, deltaMs)
        resistance.add((from.resistancePct + to.resistancePct) / 2, deltaMs)
    }

    private fun enterActive() {
        phase = RidePhase.Active
        pausedByRider = false
        stoppedSinceMs = lastAdvanceMs
        integrateFrom = null
    }

    private fun enterPause(byRider: Boolean) {
        phase = RidePhase.Paused
        pausedByRider = byRider
        integrateFrom = null
    }

    private fun dropLive() {
        if ((live?.cadenceRpm ?: 0f) > 0f) stoppedSinceMs = lastAdvanceMs
        live = null
        integrateFrom = null
    }

    /** Time-weighted average plus the highest single reading. */
    private class Average {
        private var weighted = 0.0
        private var totalMs = 0L
        private var max = 0f
        val hasData get() = totalMs > 0

        fun add(value: Float, durationMs: Long) {
            weighted += value.toDouble() * durationMs
            totalMs += durationMs
        }

        fun peak(value: Float) {
            max = maxOf(max, value)
        }

        fun stat(current: Float) =
            Stat(current, if (totalMs == 0L) 0f else (weighted / totalMs).toFloat(), max)

        fun clear() {
            weighted = 0.0
            totalMs = 0
            max = 0f
        }
    }

    companion object {
        const val AUTO_PAUSE_MS = 3_000L
        const val MAX_SAMPLE_GAP_MS = 2_000L
        const val MAX_HISTORY = 300
        private const val SAMPLE_EXPIRY_MS = 5_000L
        private const val MAX_TICK_GAP_MS = 5_000L
    }
}
