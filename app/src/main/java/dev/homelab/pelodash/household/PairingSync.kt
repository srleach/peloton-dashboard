package dev.homelab.pelodash.household

data class Pairing(val address: String, val name: String?)

val Rider.pairing: Pairing? get() = hrAddress?.let { Pairing(it, hrName) }

/**
 * Keeps each rider's own watch or strap: a change of rider switches the device in use, and
 * a device connected or forgotten while someone rides is remembered for them.
 */
class PairingSync {
    sealed interface Action {
        data class Use(val pairing: Pairing?) : Action
        data class Remember(val rider: Rider) : Action
    }

    private var started = false
    private var riderId: Long? = null

    /** [rider] is null for a guest. [inUse] is the device the app is set to connect to. */
    fun next(rider: Rider?, inUse: Pairing?): Action? {
        val switched = !started || rider?.id != riderId
        // A guest's device survives an app restart; it is dropped only on handing over the bike.
        val guestAtStart = !started && rider == null
        started = true
        riderId = rider?.id
        return when {
            guestAtStart || rider?.pairing == inUse -> null
            switched -> Action.Use(rider?.pairing)
            rider == null -> null
            else -> Action.Remember(rider.copy(hrAddress = inUse?.address, hrName = inUse?.name))
        }
    }
}
