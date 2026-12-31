package dev.homelab.pelodash.resistance

import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.ResistanceController
import kotlinx.coroutines.flow.MutableStateFlow

/** Used until the ESP32 controller exists. */
object Unavailable : ResistanceController {
    override val state = MutableStateFlow(LinkState.Idle)
    override val targetPct = MutableStateFlow<Int?>(null)
    override fun setTarget(percent: Int) = Unit
    override fun stopMotion() = Unit
}
