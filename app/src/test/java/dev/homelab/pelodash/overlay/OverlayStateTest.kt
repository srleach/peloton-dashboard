package dev.homelab.pelodash.overlay

import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.NO_VALUE
import dev.homelab.pelodash.core.OverlayField
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.SettingsData
import dev.homelab.pelodash.core.Stat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverlayStateTest {
    private val riding = RideMetrics(
        phase = RidePhase.Active,
        elapsedMs = 61_000,
        power = Stat(current = 150.2f),
        cadence = Stat(current = 88f),
        resistance = Stat(current = 41f),
        speedMph = Stat(current = 18f),
        caloriesKcal = 12.6f,
        bikeState = LinkState.Connected,
    )

    private fun OverlayState.values() = tiles.associate { it.field to it.value }

    @Test fun showsEveryFieldWhileRiding() {
        val state = overlayState(riding, 132, SettingsData())
        assertEquals(listOf("150", "88", "41", "18.0", "13", "132", "1:01"), state.tiles.map { it.value })
        assertEquals(listOf("W", "rpm", "%", "mph", "kcal", "bpm", ""), state.tiles.map { it.unit })
        assertNull(state.status)
    }

    @Test fun showsOnlyChosenFieldsInFixedOrder() {
        val settings = SettingsData(overlayFields = setOf(OverlayField.Time, OverlayField.Power))
        val state = overlayState(riding, null, settings)
        assertEquals(listOf(OverlayField.Power, OverlayField.Time), state.tiles.map { it.field })
    }

    @Test fun speedFollowsMetricSetting() {
        val settings = SettingsData(metricUnits = true, overlayFields = setOf(OverlayField.Speed))
        val tile = overlayState(riding, null, settings).tiles.single()
        assertEquals("29.0", tile.value)
        assertEquals("km/h", tile.unit)
    }

    @Test fun missingHeartRateIsADash() {
        assertEquals(NO_VALUE, overlayState(riding, null, SettingsData()).values()[OverlayField.HeartRate])
    }

    @Test fun lostBikeBlanksLiveValuesButKeepsTotals() {
        for (link in LinkState.entries - LinkState.Connected) {
            val state = overlayState(riding.copy(bikeState = link), 132, SettingsData())
            assertEquals(listOf(NO_VALUE, NO_VALUE, NO_VALUE, NO_VALUE, "13", "132", "1:01"), state.tiles.map { it.value })
            assertEquals(false, state.status.isNullOrEmpty())
        }
    }

    @Test fun pausedIsShownTogetherWithLinkTrouble() {
        val paused = riding.copy(phase = RidePhase.Paused)
        assertEquals("Paused", overlayState(paused, null, SettingsData()).status)
        assertEquals(
            "Paused\nNo bike data",
            overlayState(paused.copy(bikeState = LinkState.Stale), null, SettingsData()).status,
        )
    }

    @Test fun changesBelowDisplayPrecisionCompareEqual() {
        val nudged = riding.copy(power = Stat(current = 150.3f), elapsedMs = 61_400, powerHistory = listOf(1f))
        assertEquals(overlayState(riding, 132, SettingsData()), overlayState(nudged, 132, SettingsData()))
    }

    @Test fun offsetStaysInsideTheArea() {
        fun clamp(x: Int, y: Int) = BarOffset(x, y).clamped(900, 100, 1920, 1080)
        assertEquals(BarOffset(0, 0), clamp(0, 0))
        assertEquals(BarOffset(-510, 0), clamp(-2000, -50))
        assertEquals(BarOffset(510, 980), clamp(2000, 5000))
        assertEquals(BarOffset(0, 0), BarOffset(40, 40).clamped(2000, 1200, 1920, 1080))
    }
}
