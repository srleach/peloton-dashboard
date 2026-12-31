package dev.homelab.pelodash.household

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaderboardTest {
    private val zone = ZoneId.of("America/New_York")
    private val today = LocalDate.of(2026, 12, 31) // a Thursday
    private val ann = Rider(1, "Ann")
    private val bob = Rider(2, "bob")

    private fun ride(rider: Long?, at: String, mi: Float = 0f, watts: Float = 0f) = RideRecord(
        riderId = rider, startedAtMs = LocalDateTime.parse(at).atZone(zone).toInstant().toEpochMilli(),
        durationMs = 600_000, distanceMi = mi, outputKj = 0f, caloriesKcal = 0f, avgPowerW = watts,
        maxPowerW = 0f, avgCadenceRpm = 0f, avgHeartRate = null, maxHeartRate = null,
    )

    private fun board(rides: List<RideRecord>, m: BoardMetric, p: BoardPeriod) =
        buildBoard(listOf(ann, bob), rides, m, p, today, zone)

    @Test fun totalsAreRankedAndGuestsIgnored() {
        val b = board(
            listOf(ride(1, "2026-12-28T08:00", 5f), ride(2, "2026-12-29T08:00", 4f), ride(2, "2026-12-30T08:00", 4f), ride(null, "2026-12-30T09:00", 99f)),
            BoardMetric.Distance, BoardPeriod.Week,
        )
        assertEquals(listOf("bob", "Ann"), b.standings.map { it.rider.name })
        assertEquals(listOf(8f, 5f), b.standings.map { it.value })
        assertEquals(listOf(0f, 4f, 8f, 8f), b.series[0].points.map { it.value })
        assertEquals(listOf(5f, 5f, 5f, 5f), b.series[1].points.map { it.value })
    }

    @Test fun weekStartsMondayInLocalTime() {
        val rides = listOf(ride(1, "2026-12-27T23:59", 1f), ride(1, "2026-12-28T00:01", 2f))
        assertEquals(2f, board(rides, BoardMetric.Distance, BoardPeriod.Week).standings.single().value)
        assertEquals(3f, board(rides, BoardMetric.Distance, BoardPeriod.Month).standings.single().value)
    }

    @Test fun bestPowerUsesMaximumNotSum() {
        val b = board(listOf(ride(1, "2026-12-28T08:00", watts = 150f), ride(1, "2026-12-30T08:00", watts = 120f)), BoardMetric.BestAvgPower, BoardPeriod.AllTime)
        assertEquals(150f, b.standings.single().value)
        assertEquals(listOf(150f, 150f, 150f, 150f), b.series.single().points.map { it.value })
    }

    @Test fun tiesShareARank() {
        val b = board(listOf(ride(1, "2026-12-30T08:00", 3f), ride(2, "2026-12-30T08:00", 3f)), BoardMetric.Distance, BoardPeriod.Week)
        assertEquals(listOf(1, 1), b.standings.map { it.rank })
    }

    @Test fun emptyPeriod() = assertTrue(board(emptyList(), BoardMetric.Rides, BoardPeriod.AllTime).standings.isEmpty())
}
