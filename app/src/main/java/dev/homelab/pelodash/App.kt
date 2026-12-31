package dev.homelab.pelodash

import android.app.Application
import android.os.SystemClock
import dev.homelab.pelodash.bike.PelotonV1Source
import dev.homelab.pelodash.bike.SimulatedBikeSource
import dev.homelab.pelodash.core.BikeSource
import dev.homelab.pelodash.core.HeartRateSource
import dev.homelab.pelodash.core.ResistanceController
import dev.homelab.pelodash.core.RideController
import dev.homelab.pelodash.core.Settings
import dev.homelab.pelodash.household.HouseholdStore
import dev.homelab.pelodash.household.Pairing
import dev.homelab.pelodash.household.PairingSync
import dev.homelab.pelodash.household.RideRecorder
import dev.homelab.pelodash.hr.BleHeartRateSource
import dev.homelab.pelodash.resistance.Unavailable
import dev.homelab.pelodash.ride.RideEngine
import dev.homelab.pelodash.session.RiderSession
import dev.homelab.pelodash.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Process-wide object graph. */
class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings by lazy { Settings(this) }
    val bike: BikeSource by lazy {
        if (settings.data.value.simulateBike) SimulatedBikeSource(scope) else PelotonV1Source(this, scope)
    }
    val heartRate: HeartRateSource by lazy { BleHeartRateSource(this, settings, scope) }
    val ride: RideController by lazy { RideEngine(bike, heartRate, scope) }
    val resistance: ResistanceController by lazy { Unavailable }
    val household by lazy { HouseholdStore(this, scope) }
    val recorder by lazy { RideRecorder(household, System::currentTimeMillis) }
    val session by lazy {
        RiderSession(
            ride, { settings.data.value.riderTimeoutMin }, recorder.recording, household::setActiveRider,
            SystemClock::elapsedRealtime,
        )
    }
    val updater by lazy { Updater(this, scope) { settings.data.value.checkForUpdates } }

    override fun onCreate() {
        super.onCreate()
        // Made-up numbers must never reach the leaderboard.
        if (bike !is SimulatedBikeSource) {
            scope.launch { recorder.record(ride.metrics, household.activeRiderId) }
        }
        scope.launch { syncPairings() }
        scope.launch { session.watch() }
        scope.launch { updater.watch() }
    }

    private suspend fun syncPairings() {
        val sync = PairingSync()
        household.loaded.first { it }
        syncPairing(sync)
        // Whoever rode last may not be riding now. Their device goes with them, so this comes second.
        if (!session.chosen.value) household.setActiveRider(null)
        combine(household.riders, household.activeRiderId, settings.data) { _, _, _ -> }.collect { syncPairing(sync) }
    }

    private suspend fun syncPairing(sync: PairingSync) {
        // Current values, not the emitted ones: an older settings value arriving just after a
        // change of rider would look like that rider's new device.
        val id = household.activeRiderId.value
        val rider = household.riders.value.find { it.id == id }
        val inUse = settings.data.value.run { hrAddress?.let { Pairing(it, hrName) } }
        when (val action = sync.next(rider, inUse)) {
            is PairingSync.Action.Use -> {
                settings.update { it.copy(hrAddress = action.pairing?.address, hrName = action.pairing?.name) }
                if (action.pairing == null) heartRate.forget() else heartRate.connectRemembered()
            }
            is PairingSync.Action.Remember -> household.saveRider(action.rider)
            null -> Unit
        }
    }
}
