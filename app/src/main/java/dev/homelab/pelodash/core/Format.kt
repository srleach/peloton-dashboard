package dev.homelab.pelodash.core

import kotlin.math.max
import kotlin.math.roundToLong

/** Shown in place of a value that is not available. */
const val NO_VALUE = "\u2013"

private const val KM_PER_MILE = 1.609344f

fun formatWhole(value: Float?): String = formatFixed(value, decimals = 0)

fun formatSpeed(mph: Float?, metric: Boolean): String = formatFixed(mph?.toUnits(metric), decimals = 1)

fun speedUnit(metric: Boolean): String = if (metric) "km/h" else "mph"

fun formatDistance(miles: Float?, metric: Boolean): String = formatFixed(miles?.toUnits(metric), decimals = 2)

fun distanceUnit(metric: Boolean): String = if (metric) "km" else "mi"

/** m:ss, or h:mm:ss from one hour. */
fun formatDuration(elapsedMs: Long): String {
    val total = max(0L, elapsedMs) / 1000
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = (total % 60).pad()
    return if (hours > 0) "$hours:${minutes.pad()}:$seconds" else "$minutes:$seconds"
}

private fun Float.toUnits(metric: Boolean) = if (metric) this * KM_PER_MILE else this

/** Every figure in the app is non-negative, so sensor noise below zero reads as zero. */
private fun formatFixed(value: Float?, decimals: Int): String {
    if (value == null || !value.isFinite()) return NO_VALUE
    var scale = 1L
    repeat(decimals) { scale *= 10 }
    val scaled = (value.coerceAtLeast(0f).toDouble() * scale).roundToLong()
    if (decimals == 0) return scaled.toString()
    return "${scaled / scale}.${(scaled % scale).toString().padStart(decimals, '0')}"
}

private fun Long.pad() = toString().padStart(2, '0')
