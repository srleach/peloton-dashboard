package dev.homelab.pelodash.household

import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

interface RideSink {
    /** Inserts when the id is 0, otherwise updates. Returns the id. */
    suspend fun saveRide(ride: RideRecord): Long
}

/**
 * Saves the ride while it happens, so a power cut or killed app loses at most
 * [CHECKPOINT_MS] of it. The ride belongs to whoever is the active rider, and moves
 * with a change of rider part-way through.
 */
class RideRecorder(private val sink: RideSink, private val wallClock: () -> Long) {
    private class Current(val startedAtMs: Long) {
        var id = 0L
        var latest: RideMetrics? = null
        var riderId: Long? = null
        var savedElapsedMs = 0L
        var savedRiderId: Long? = null
    }

    private var current: Current? = null
    private val mutableRecording = MutableStateFlow(false)
    /** True until a finished ride has been saved. */
    val recording: StateFlow<Boolean> = mutableRecording.asStateFlow()
    private val mutableLiveRideId = MutableStateFlow(0L)
    /** The saved ride still being added to, or 0. Its rider follows the active one, so it can't be reassigned. */
    val liveRideId: StateFlow<Long> = mutableLiveRideId.asStateFlow()

    suspend fun record(metrics: Flow<RideMetrics>, activeRiderId: Flow<Long?>) {
        combine(metrics, activeRiderId, ::Pair).collect { (m, rider) -> onUpdate(m, rider) }
    }

    internal suspend fun onUpdate(metrics: RideMetrics, riderId: Long?) {
        // Flows conflate, so a reset can also show up as elapsed time going backwards.
        val restarted = metrics.elapsedMs < (current?.latest?.elapsedMs ?: 0)
        if (metrics.phase == RidePhase.Ready || restarted) {
            current?.let { save(it) }
            current = null
            mutableRecording.value = false
            mutableLiveRideId.value = 0
        }
        if (metrics.phase == RidePhase.Ready) return

        val ride = current ?: Current(wallClock() - metrics.elapsedMs).also { current = it }
        mutableRecording.value = true
        val paused = metrics.phase == RidePhase.Paused && ride.latest?.phase != RidePhase.Paused
        ride.latest = metrics
        ride.riderId = riderId
        val due = metrics.elapsedMs - ride.savedElapsedMs >= CHECKPOINT_MS
        val riderChanged = ride.id != 0L && riderId != ride.savedRiderId
        if (due || paused || riderChanged) save(ride)
    }

    private suspend fun save(ride: Current) {
        val m = ride.latest ?: return
        if (m.elapsedMs < MIN_RIDE_MS) return
        if (ride.id != 0L && m.elapsedMs == ride.savedElapsedMs && ride.riderId == ride.savedRiderId) return
        ride.id = sink.saveRide(
            RideRecord(
                id = ride.id,
                riderId = ride.riderId,
                startedAtMs = ride.startedAtMs,
                durationMs = m.elapsedMs,
                distanceMi = m.distanceMi,
                outputKj = m.outputKj,
                caloriesKcal = m.caloriesKcal,
                avgPowerW = m.power.avg,
                maxPowerW = m.power.max,
                avgCadenceRpm = m.cadence.avg,
                avgHeartRate = m.heartRate?.avg?.takeIf { it > 0 },
                maxHeartRate = m.heartRate?.max?.takeIf { it > 0 },
            )
        )
        mutableLiveRideId.value = ride.id
        ride.savedElapsedMs = m.elapsedMs
        ride.savedRiderId = ride.riderId
    }

    companion object {
        const val CHECKPOINT_MS = 15_000L
        /** Shorter efforts are treated as someone bumping the pedals. */
        const val MIN_RIDE_MS = 60_000L
    }
}
