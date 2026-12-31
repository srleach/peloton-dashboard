package dev.homelab.pelodash.session

import dev.homelab.pelodash.core.RideController
import dev.homelab.pelodash.core.RidePhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Who has the bike right now. Starts with nobody, so the app asks; asks again once neither the
 * pedals nor the screen have been used for a while.
 */
class RiderSession(
    private val ride: RideController,
    private val timeoutMinutes: () -> Int,
    /** True while a ride still has something to save. */
    private val recording: Flow<Boolean>,
    private val setRider: (Long?) -> Unit,
    private val clock: () -> Long,
) {
    private val mutableChosen = MutableStateFlow(false)
    /** False while the app should be asking who is riding. */
    val chosen: StateFlow<Boolean> = mutableChosen.asStateFlow()

    @Volatile private var lastActivityMs = clock()

    fun touch() {
        lastActivityMs = clock()
    }

    /** [riderId] is null for a guest. A ride already under way goes to them. */
    fun choose(riderId: Long?) {
        touch()
        setRider(riderId)
        mutableChosen.value = true
    }

    /** Ends any ride and asks again. */
    suspend fun end() {
        mutableChosen.value = false
        ride.reset()
        // Until the finished ride is saved, a change of rider would take the ride with it.
        withTimeoutOrNull(SAVE_WAIT_MS) { recording.first { !it } }
        if (!mutableChosen.value) setRider(null)
    }

    suspend fun watch() {
        while (true) {
            delay(CHECK_MS)
            checkIdle()
        }
    }

    internal suspend fun checkIdle() {
        val phase = ride.metrics.value.phase
        if (phase == RidePhase.Active) touch()
        val timeoutMs = timeoutMinutes() * 60_000L
        val somethingToEnd = mutableChosen.value || phase != RidePhase.Ready
        if (timeoutMs > 0 && somethingToEnd && clock() - lastActivityMs >= timeoutMs) end()
    }

    private companion object {
        const val CHECK_MS = 5_000L
        const val SAVE_WAIT_MS = 5_000L
    }
}
