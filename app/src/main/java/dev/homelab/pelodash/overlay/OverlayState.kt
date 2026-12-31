package dev.homelab.pelodash.overlay

import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.OverlayField
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.SettingsData
import dev.homelab.pelodash.core.formatDuration
import dev.homelab.pelodash.core.formatSpeed
import dev.homelab.pelodash.core.formatWhole
import dev.homelab.pelodash.core.speedUnit

internal data class OverlayTile(val field: OverlayField, val value: String, val unit: String)

/**
 * The overlay's content as displayed text. Metrics change several times a second but the rounded
 * text often does not, so comparing this instead of [RideMetrics] avoids most recompositions.
 */
internal data class OverlayState(
    val tiles: List<OverlayTile>,
    val phase: RidePhase,
    /** Why the numbers may not be moving, else null. */
    val status: String?,
    val compact: Boolean,
)

internal fun overlayState(metrics: RideMetrics, bpm: Int?, settings: SettingsData): OverlayState {
    val connected = metrics.bikeState == LinkState.Connected
    // The last reading before a dropout must not look live. Totals stay valid.
    fun live(value: Float) = value.takeIf { connected }

    val tiles = OverlayField.entries.filter { it in settings.overlayFields }.map { field ->
        when (field) {
            OverlayField.Power -> OverlayTile(field, formatWhole(live(metrics.power.current)), "W")
            OverlayField.Cadence -> OverlayTile(field, formatWhole(live(metrics.cadence.current)), "rpm")
            OverlayField.Resistance -> OverlayTile(field, formatWhole(live(metrics.resistance.current)), "%")
            OverlayField.Speed -> OverlayTile(
                field,
                formatSpeed(live(metrics.speedMph.current), settings.metricUnits),
                speedUnit(settings.metricUnits),
            )
            OverlayField.Calories -> OverlayTile(field, formatWhole(metrics.caloriesKcal), "kcal")
            OverlayField.HeartRate -> OverlayTile(field, formatWhole(bpm?.toFloat()), "bpm")
            OverlayField.Time -> OverlayTile(field, formatDuration(metrics.elapsedMs), "")
        }
    }
    val link = when (metrics.bikeState) {
        LinkState.Connected -> null
        LinkState.Connecting -> "Connecting to bike"
        LinkState.Stale -> "No bike data"
        LinkState.Idle, LinkState.Failed -> "Bike not connected"
    }
    val paused = "Paused".takeIf { metrics.phase == RidePhase.Paused }
    return OverlayState(
        tiles = tiles,
        phase = metrics.phase,
        status = listOfNotNull(paused, link).joinToString("\n").ifEmpty { null },
        compact = settings.overlayCompact,
    )
}

/** Offset of the bar from bottom centre: [x] rightwards, [y] upwards, in pixels. */
internal data class BarOffset(val x: Int, val y: Int) {
    fun clamped(barWidth: Int, barHeight: Int, areaWidth: Int, areaHeight: Int): BarOffset {
        val maxX = ((areaWidth - barWidth) / 2).coerceAtLeast(0)
        val maxY = (areaHeight - barHeight).coerceAtLeast(0)
        return BarOffset(x.coerceIn(-maxX, maxX), y.coerceIn(0, maxY))
    }
}
