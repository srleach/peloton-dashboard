package dev.homelab.pelodash.hr

/** One Heart Rate Measurement (characteristic 0x2A37). */
data class HrMeasurement(
    /** Null when the sensor reports zero or no skin contact. */
    val bpm: Int?,
    val energyKj: Int? = null,
    /** Beat-to-beat intervals in units of 1/1024 s, oldest first. */
    val rrIntervals: List<Int> = emptyList(),
) {
    companion object {
        private const val WIDE_BPM = 0x01
        private const val CONTACT_DETECTED = 0x02
        private const val CONTACT_SUPPORTED = 0x04
        private const val HAS_ENERGY = 0x08
        private const val HAS_RR = 0x10

        /** Returns null if the packet is too short to hold a heart rate. */
        fun parse(data: ByteArray): HrMeasurement? {
            fun u8(i: Int) = data[i].toInt() and 0xFF
            fun u16(i: Int) = u8(i) or (u8(i + 1) shl 8)

            if (data.isEmpty()) return null
            val flags = u8(0)
            val wide = flags and WIDE_BPM != 0
            var next = if (wide) 3 else 2
            if (data.size < next) return null
            val rate = if (wide) u16(1) else u8(1)
            val noContact = flags and CONTACT_SUPPORTED != 0 && flags and CONTACT_DETECTED == 0

            var energy: Int? = null
            if (flags and HAS_ENERGY != 0) {
                if (next + 2 <= data.size) energy = u16(next)
                next += 2
            }
            val rr = if (flags and HAS_RR != 0) (next..data.size - 2 step 2).map(::u16) else emptyList()
            return HrMeasurement(rate.takeIf { it > 0 && !noContact }, energy, rr)
        }
    }
}
