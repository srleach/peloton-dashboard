package dev.homelab.pelodash.household

/**
 * Someone who rides this bike. Fit positions are free text because the bike's scales
 * mix numbers and letters, and riders note things like "17.5" or "between C and D".
 */
data class Rider(
    val id: Long = 0,
    val name: String,
    /** Index into the UI's rider palette. */
    val colorIndex: Int = 0,
    val seatHeight: String = "",
    val seatDepth: String = "",
    val handlebarHeight: String = "",
    val hrAddress: String? = null,
    val hrName: String? = null,
)

data class RideRecord(
    val id: Long = 0,
    /** Null for a guest or when nobody was chosen. Such a ride joins the leaderboard once someone claims it. */
    val riderId: Long?,
    val startedAtMs: Long,
    val durationMs: Long,
    val distanceMi: Float,
    val outputKj: Float,
    val caloriesKcal: Float,
    val avgPowerW: Float,
    val maxPowerW: Float,
    val avgCadenceRpm: Float,
    val avgHeartRate: Float?,
    val maxHeartRate: Float?,
)
