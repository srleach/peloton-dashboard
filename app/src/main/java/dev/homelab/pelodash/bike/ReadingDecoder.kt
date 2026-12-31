package dev.homelab.pelodash.bike

import dev.homelab.pelodash.core.BikeSample

/** Turns the bike's raw units into a [BikeSample], hiding sensor glitches. Not thread safe. */
internal class ReadingDecoder {
    private val recentResistance = ArrayDeque<Int>()

    fun decode(timeMs: Long, rpm: Long, centiwatts: Long, resistancePct: Int): BikeSample {
        // The resistance ADC sometimes spikes high for a single reading; the recent minimum hides that.
        recentResistance.addLast(resistancePct.coerceIn(0, 100))
        if (recentResistance.size > RESISTANCE_WINDOW) recentResistance.removeFirst()
        return BikeSample(
            timeMs = timeMs,
            powerW = centiwatts.coerceIn(0, MAX_CENTIWATTS) / 100f,
            cadenceRpm = rpm.coerceIn(0, MAX_RPM).toFloat(),
            resistancePct = recentResistance.min().toFloat(),
        )
    }

    fun reset() = recentResistance.clear()

    private companion object {
        const val RESISTANCE_WINDOW = 3
        const val MAX_RPM = 250L
        const val MAX_CENTIWATTS = 250_000L
    }
}
