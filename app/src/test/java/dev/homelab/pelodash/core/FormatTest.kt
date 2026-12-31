package dev.homelab.pelodash.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test fun wholeRoundsToNearest() {
        assertEquals("0", formatWhole(0f))
        assertEquals("149", formatWhole(149.4f))
        assertEquals("150", formatWhole(149.5f))
        assertEquals("1204", formatWhole(1204f))
    }

    @Test fun missingOrInvalidIsADash() {
        assertEquals("\u2013", formatWhole(null))
        assertEquals("\u2013", formatWhole(Float.NaN))
        assertEquals("\u2013", formatSpeed(Float.POSITIVE_INFINITY, metric = false))
        assertEquals("\u2013", formatDistance(null, metric = true))
    }

    @Test fun negativeNoiseReadsAsZero() {
        assertEquals("0", formatWhole(-3f))
        assertEquals("0.0", formatSpeed(-0.04f, metric = false))
    }

    @Test fun speedFollowsUnits() {
        assertEquals("20.0", formatSpeed(20f, metric = false))
        assertEquals("32.2", formatSpeed(20f, metric = true))
        assertEquals("10.0", formatSpeed(9.96f, metric = false))
        assertEquals("mph", speedUnit(false))
        assertEquals("km/h", speedUnit(true))
    }

    @Test fun distanceKeepsLeadingZeroInFraction() {
        assertEquals("1.05", formatDistance(1.05f, metric = false))
        assertEquals("1.61", formatDistance(1f, metric = true))
        assertEquals("mi", distanceUnit(false))
        assertEquals("km", distanceUnit(true))
    }

    @Test fun durationAddsHoursOnlyWhenNeeded() {
        assertEquals("0:00", formatDuration(-5))
        assertEquals("0:09", formatDuration(9_999))
        assertEquals("59:59", formatDuration(3_599_999))
        assertEquals("1:00:00", formatDuration(3_600_000))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }
}
