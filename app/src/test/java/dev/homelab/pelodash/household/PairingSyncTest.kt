package dev.homelab.pelodash.household

import dev.homelab.pelodash.household.PairingSync.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingSyncTest {
    private val watch = Pairing("AA", "Watch")
    private val strap = Pairing("BB", "Strap")
    private val ann = Rider(1, "Ann", hrAddress = "AA", hrName = "Watch")
    private val bob = Rider(2, "Bob")
    private val sync = PairingSync()

    @Test fun switchingRiderSwitchesDevice() {
        assertNull(sync.next(ann, watch))
        assertEquals(Action.Use(null), sync.next(bob, watch))
        assertNull(sync.next(bob, null))
        assertEquals(Action.Use(watch), sync.next(ann, null))
    }

    @Test fun newDeviceIsRememberedForTheActiveRider() {
        sync.next(bob, null)
        assertEquals(Action.Remember(bob.copy(hrAddress = "BB", hrName = "Strap")), sync.next(bob, strap))
        assertEquals(Action.Remember(ann.copy(hrAddress = null, hrName = null)), PairingSync().run { next(ann, watch); next(ann, null) })
    }

    @Test fun guestKeepsDeviceAcrossRestartButDoesNotInheritARiders() {
        assertNull(sync.next(null, strap))
        assertNull(sync.next(null, watch))
        assertNull(sync.next(ann, watch))
        assertEquals(Action.Use(null), sync.next(null, watch))
    }
}
