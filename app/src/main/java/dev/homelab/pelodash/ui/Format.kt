package dev.homelab.pelodash.ui

import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.Stat
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Top of the power trace: steps of 50 W so the scale does not twitch, never below 100 W. */
internal fun traceCeiling(history: List<Float>): Int =
    (ceil((history.maxOrNull() ?: 0f) / 50f).toInt() * 50).coerceAtLeast(100)

/** Heart rate for the ride so far. Null while there is only a live reading, or none. */
internal val RideMetrics.recordedHeartRate: Stat? get() = heartRate?.takeIf { it.max > 0f }

/** Whether the ride went on after [summary] was taken, even if it has paused again since. */
internal fun RideMetrics.continuedSince(summary: RideMetrics): Boolean =
    phase == RidePhase.Active || elapsedMs > summary.elapsedMs

/** Spacing of 1, 2 or 5 times a power of ten that covers [max] in at most four steps. */
internal fun axisStep(max: Float): Float {
    if (max <= 0f) return 1f
    val raw = max / 4f
    val power = 10f.pow(floor(log10(raw)))
    return listOf(1f, 2f, 5f, 10f).map { it * power }.first { it >= raw * 0.9999f }
}

internal data class LinkText(val title: String, val help: String?)

internal fun bikeLinkText(state: LinkState): LinkText = when (state) {
    LinkState.Connected -> LinkText("Bike connected", null)
    LinkState.Idle -> LinkText("Bike not started", "If this stays, leave PeloDash and open it again.")
    LinkState.Connecting -> LinkText("Connecting to the bike", "This normally takes a few seconds.")
    LinkState.Stale -> LinkText(
        "No readings from the bike",
        "Reconnecting. If this lasts a minute, restart the tablet.",
    )
    LinkState.Failed -> LinkText(
        "Can't reach the bike sensors",
        "Still retrying. Restart the tablet; a Peloton update may also have changed them.",
    )
}
