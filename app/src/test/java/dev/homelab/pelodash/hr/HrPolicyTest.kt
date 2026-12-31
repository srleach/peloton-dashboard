package dev.homelab.pelodash.hr

import dev.homelab.pelodash.core.HrDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HrPolicyTest {
    private val seen = SeenDevices()

    @Test fun `backoff doubles to a cap`() {
        assertEquals(listOf(1L, 2L, 4L, 8L, 16L, 30L, 30L), (1..7).map { backoffMs(it) / 1000 })
        assertEquals(30_000L, backoffMs(Int.MAX_VALUE))
    }

    @Test fun `search alternates with direct attempts`() {
        fun searches(bonded: Boolean) = (0..5).filter { shouldSearch(it, bonded, canScan = true) }
        assertEquals(listOf(1, 3, 5), searches(bonded = false))
        assertEquals(listOf(2, 4), searches(bonded = true))
        assertFalse((0..5).any { shouldSearch(it, bonded = false, canScan = false) })
    }

    @Test fun `repeat packets update one entry and keep its name`() {
        assertTrue(seen.record("A", "Strap", -70, 0))
        assertFalse(seen.record("A", null, -60, 100))
        assertEquals(listOf(HrDevice("A", "Strap", -60)), seen.list(100))
    }

    @Test fun `strongest first`() {
        seen.record("A", "One", -80, 0)
        seen.record("B", "Two", -50, 0)
        assertEquals(listOf("B", "A"), seen.list(0).map { it.address })
    }

    @Test fun `silent devices expire after ten seconds`() {
        seen.record("A", "Strap", -70, 0)
        assertEquals(1, seen.list(10_000).size)
        assertEquals(0, seen.list(10_001).size)
    }

    @Test fun `rotated address replaces the old entry`() {
        seen.record("old", "Pixel Watch 3", -40, 0)
        seen.record("new", "Pixel Watch 3", -70, 1_000)
        assertEquals("new", seen.newestNamed("Pixel Watch 3")?.address)
        assertEquals(listOf("new"), seen.list(2_500).map { it.address })
    }

    @Test fun `namesakes that both keep advertising stay listed`() {
        seen.record("A", "Pixel Watch 3", -40, 0)
        seen.record("B", "Pixel Watch 3", -70, 1_000)
        seen.record("A", "Pixel Watch 3", -40, 5_000)
        seen.record("B", "Pixel Watch 3", -70, 5_000)
        assertEquals(listOf("A", "B"), seen.list(5_500).map { it.address })
    }

    @Test fun `unnamed devices are never merged or matched`() {
        seen.record("A", null, -40, 0)
        seen.record("B", "", -70, 1_000)
        assertEquals(listOf(UNNAMED, UNNAMED), seen.list(4_000).map { it.name })
        assertNull(seen.newestNamed(UNNAMED))
    }
}
