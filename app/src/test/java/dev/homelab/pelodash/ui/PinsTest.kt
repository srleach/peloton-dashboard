package dev.homelab.pelodash.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinsTest {
    private val netflix = "com.netflix.mediaclient"
    private val spotify = "com.spotify.music"
    private val chrome = "com.android.chrome"

    @Test fun `installed media apps are suggested in a fixed order when nothing is pinned`() {
        assertEquals(listOf(netflix, spotify, chrome), effectivePins(emptyList(), setOf(chrome, "x.y", spotify, netflix)))
    }

    @Test fun `no suggestions when no known app is installed`() {
        assertEquals(emptyList<String>(), effectivePins(emptyList(), setOf("x.y")))
    }

    @Test fun `pins keep their order and skip uninstalled apps`() {
        assertEquals(listOf("x.y", netflix), effectivePins(listOf("x.y", "gone", netflix), setOf(netflix, "x.y", chrome)))
    }

    @Test fun `suggestions return when every pinned app is gone`() {
        assertEquals(listOf(chrome), effectivePins(listOf("gone"), setOf(chrome)))
    }

    @Test fun `toggle appends or removes`() {
        assertEquals(listOf("a", "b"), togglePin(listOf("a"), "b"))
        assertEquals(listOf("b"), togglePin(listOf("a", "b"), "a"))
    }

    @Test fun `move shifts one app and ignores impossible moves`() {
        val pins = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), movePin(pins, "b", -1))
        assertEquals(listOf("a", "c", "b"), movePin(pins, "b", 1))
        assertEquals(pins, movePin(pins, "a", -1))
        assertEquals(pins, movePin(pins, "c", 1))
        assertEquals(pins, movePin(pins, "zzz", 1))
    }

    @Test fun `the only suggestion cannot be unpinned but other apps can`() {
        assertFalse(canUnpin(listOf(chrome), chrome, setOf(chrome)))
        assertTrue(canUnpin(listOf("x.y"), "x.y", setOf(chrome, "x.y")))
        assertTrue(canUnpin(listOf(netflix, chrome), chrome, setOf(netflix, chrome)))
    }

    @Test fun `default list has no duplicates`() {
        assertEquals(defaultMediaApps.distinct(), defaultMediaApps)
    }
}
