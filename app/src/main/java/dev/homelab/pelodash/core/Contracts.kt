package dev.homelab.pelodash.core

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class LinkState { Idle, Connecting, Connected, Stale, Failed }

/** One reading from the bike. [timeMs] is on the SystemClock.elapsedRealtime() timebase. */
data class BikeSample(
    val timeMs: Long,
    val powerW: Float,
    val cadenceRpm: Float,
    val resistancePct: Float,
)

/** Source of bike readings. start/stop are idempotent; implementations reconnect by themselves. */
interface BikeSource {
    val state: StateFlow<LinkState>
    val samples: SharedFlow<BikeSample>
    fun start()
    fun stop()
}

data class HrDevice(val address: String, val name: String, val rssi: Int)

data class HrStatus(
    val state: LinkState = LinkState.Idle,
    val deviceName: String? = null,
    /** User-facing explanation when something needs attention, else null. */
    val message: String? = null,
)

interface HeartRateSource {
    val status: StateFlow<HrStatus>
    /** Null whenever there is no fresh reading. */
    val bpm: StateFlow<Int?>
    val scanning: StateFlow<Boolean>
    val devices: StateFlow<List<HrDevice>>
    fun startScan()
    fun stopScan()
    /** Connects, remembers the device in [Settings], and keeps reconnecting until [forget]. */
    fun connect(device: HrDevice)
    /** Reconnects to the remembered device, if any. */
    fun connectRemembered()
    fun forget()
    fun stop()
}

/**
 * Seam for the later ESP32 + stepper add-on. v1 ships only [Unavailable].
 * An implementation must be able to stop motion immediately.
 */
interface ResistanceController {
    val state: StateFlow<LinkState>
    val targetPct: StateFlow<Int?>
    fun setTarget(percent: Int)
    fun stopMotion()
}

enum class RidePhase { Ready, Active, Paused }

data class Stat(val current: Float = 0f, val avg: Float = 0f, val max: Float = 0f)

/** Everything the dashboard and overlay show. Speed is mph and distance is miles; UI converts. */
data class RideMetrics(
    val phase: RidePhase = RidePhase.Ready,
    val elapsedMs: Long = 0,
    val power: Stat = Stat(),
    val cadence: Stat = Stat(),
    val resistance: Stat = Stat(),
    val speedMph: Stat = Stat(),
    val heartRate: Stat? = null,
    val distanceMi: Float = 0f,
    val outputKj: Float = 0f,
    val caloriesKcal: Float = 0f,
    /** Power, one point per second, oldest first, at most 300 points. */
    val powerHistory: List<Float> = emptyList(),
    val bikeState: LinkState = LinkState.Idle,
)

interface RideController {
    val metrics: StateFlow<RideMetrics>
    /** Begins collecting from the sources. Idempotent. A ride auto-starts when pedalling begins. */
    fun attach()
    fun detach()
    fun pause()
    fun resume()
    /** Ends the ride and zeroes all totals. */
    fun reset()
}
