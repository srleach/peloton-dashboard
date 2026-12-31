package dev.homelab.pelodash.household

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class BoardMetric(val label: String, val isTotal: Boolean) {
    Distance("Distance", true),
    Output("Output", true),
    Calories("Calories", true),
    Time("Time", true),
    Rides("Rides", true),
    BestAvgPower("Best avg power", false);

    fun of(ride: RideRecord): Float = when (this) {
        Distance -> ride.distanceMi
        Output -> ride.outputKj
        Calories -> ride.caloriesKcal
        Time -> ride.durationMs / 60_000f
        Rides -> 1f
        BestAvgPower -> ride.avgPowerW
    }
}

enum class BoardPeriod(val label: String) {
    Week("This week"), Month("This month"), Year("This year"), AllTime("All time");

    /** First day included, or null for no limit. Weeks start on Monday. */
    fun startDate(today: LocalDate): LocalDate? = when (this) {
        Week -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Month -> today.withDayOfMonth(1)
        Year -> today.withDayOfYear(1)
        AllTime -> null
    }
}

data class Standing(val rank: Int, val rider: Rider, val value: Float, val rideCount: Int)

data class BoardPoint(val date: LocalDate, val value: Float)

/** Running total (or best so far) per day; every series covers the same dates. */
data class BoardSeries(val rider: Rider, val points: List<BoardPoint>)

data class Board(val standings: List<Standing>, val series: List<BoardSeries>)

/** Riders without a ride in the period are left out. Equal values share a rank. */
fun buildBoard(
    riders: List<Rider>,
    rides: List<RideRecord>,
    metric: BoardMetric,
    period: BoardPeriod,
    today: LocalDate,
    zone: ZoneId,
): Board {
    fun RideRecord.date(): LocalDate = Instant.ofEpochMilli(startedAtMs).atZone(zone).toLocalDate()

    val from = period.startDate(today)
    val ridersById = riders.associateBy { it.id }
    val byRider = rides
        .map { it to it.date() }
        .filter { (ride, date) -> ride.riderId in ridersById && date <= today && (from == null || date >= from) }
        .groupBy({ ridersById.getValue(it.first.riderId!!) }, { it })
    if (byRider.isEmpty()) return Board(emptyList(), emptyList())

    fun combine(a: Float, b: Float) = if (metric.isTotal) a + b else maxOf(a, b)

    val values = byRider.mapValues { (_, own) -> own.map { metric.of(it.first) }.reduce(::combine) }
    val standings = byRider.keys
        .sortedWith(compareByDescending<Rider> { values.getValue(it) }.thenBy { it.name.lowercase() })
        .map { rider ->
            val value = values.getValue(rider)
            Standing(1 + values.values.count { it > value }, rider, value, byRider.getValue(rider).size)
        }

    val firstDay = from ?: byRider.values.flatten().minOf { it.second }
    val days = generateSequence(firstDay) { it.plusDays(1) }.takeWhile { it <= today }.toList()
    val series = standings.map { standing ->
        val daily = byRider.getValue(standing.rider)
            .groupBy({ it.second }, { metric.of(it.first) })
            .mapValues { it.value.reduce(::combine) }
        var running = 0f
        BoardSeries(standing.rider, days.map { day ->
            daily[day]?.let { running = combine(running, it) }
            BoardPoint(day, running)
        })
    }
    return Board(standings, series)
}
