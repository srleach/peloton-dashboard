package dev.homelab.pelodash.hr

import dev.homelab.pelodash.core.HrDevice

internal const val UNNAMED = "Heart rate monitor"

/** Delay before the next attempt after [failures] consecutive failures: 1 s doubling to 30 s. */
internal fun backoffMs(failures: Int): Long =
    (1_000L shl (failures - 1).coerceIn(0, 5)).coerceAtMost(30_000L)

/**
 * Whether the next attempt should scan for the device instead of connecting by address.
 * An unbonded device may have rotated its address, so it is searched for sooner. After that the two
 * alternate, because a scan cannot find a device that is connectable but not advertising the service.
 */
internal fun shouldSearch(failures: Int, bonded: Boolean, canScan: Boolean): Boolean {
    val sinceFirstSearch = failures - if (bonded) 2 else 1
    return canScan && sinceFirstSearch >= 0 && sinceFirstSearch % 2 == 0
}

/** Devices heard during a scan. Not thread-safe. Times are any monotonic milliseconds. */
internal class SeenDevices {
    private class Entry(val address: String, var name: String?, var rssi: Int, val firstMs: Long, var lastMs: Long)

    private val entries = LinkedHashMap<String, Entry>()

    fun clear() = entries.clear()

    /** Returns true if the address is new. */
    fun record(address: String, name: String?, rssi: Int, nowMs: Long): Boolean {
        val known = entries[address]
        if (known == null) {
            entries[address] = Entry(address, name?.ifBlank { null }, rssi, nowMs, nowMs)
            return true
        }
        // Only some of a device's packets carry its name.
        if (!name.isNullOrBlank()) known.name = name
        known.rssi = rssi
        known.lastMs = nowMs
        return false
    }

    /** Current devices, strongest first. */
    fun list(nowMs: Long): List<HrDevice> {
        entries.values.removeAll { nowMs - it.lastMs > EXPIRY_MS }
        return entries.values.filterNot { isRotatedAway(it, nowMs) }
            .sortedByDescending { it.rssi }
            .map { HrDevice(it.address, it.name ?: UNNAMED, it.rssi) }
    }

    /** The most recently appeared device called [name]. */
    fun newestNamed(name: String): HrDevice? =
        entries.values.filter { it.name == name }.maxByOrNull { it.firstMs }
            ?.let { HrDevice(it.address, name, it.rssi) }

    /**
     * A device that changes its private address falls silent on the old one. Requiring that silence
     * keeps two real devices of the same name both visible.
     */
    private fun isRotatedAway(old: Entry, nowMs: Long) =
        old.name != null && nowMs - old.lastMs > ROTATED_SILENCE_MS &&
            entries.values.any { it.name == old.name && it.firstMs > old.firstMs }

    companion object {
        const val EXPIRY_MS = 10_000L
        const val ROTATED_SILENCE_MS = 2_000L
    }
}
