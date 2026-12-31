package dev.homelab.pelodash.core

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OverlayField(val label: String) {
    Power("Power"), Cadence("Cadence"), Resistance("Resistance"),
    Speed("Speed"), Calories("Calories"), HeartRate("Heart rate"), Time("Time")
}

data class SettingsData(
    val metricUnits: Boolean = false,
    /** Simulated bike, for development away from the hardware. Needs an app restart. */
    val simulateBike: Boolean = false,
    val showOverlayOnLaunch: Boolean = true,
    val overlayFields: Set<OverlayField> = OverlayField.entries.toSet(),
    val overlayX: Int = 0,
    val overlayY: Int = 0,
    val overlayCompact: Boolean = false,
    /** Package names, in display order. */
    val pinnedApps: List<String> = emptyList(),
    val hrAddress: String? = null,
    val hrName: String? = null,
    /** Minutes without use before asking who's riding again. 0 means never. */
    val riderTimeoutMin: Int = 10,
    val checkForUpdates: Boolean = true,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(load())
    val data: StateFlow<SettingsData> = mutable.asStateFlow()

    @Synchronized
    fun update(change: (SettingsData) -> SettingsData) {
        val next = change(mutable.value)
        prefs.edit {
            putBoolean("metric", next.metricUnits)
            putBoolean("simulate", next.simulateBike)
            putBoolean("overlayOnLaunch", next.showOverlayOnLaunch)
            putString("overlayFields", next.overlayFields.joinToString(",") { it.name })
            putInt("overlayX", next.overlayX)
            putInt("overlayY", next.overlayY)
            putBoolean("overlayCompact", next.overlayCompact)
            putString("pinned", next.pinnedApps.joinToString(","))
            putString("hrAddress", next.hrAddress)
            putString("hrName", next.hrName)
            putInt("riderTimeout", next.riderTimeoutMin)
            putBoolean("checkUpdates", next.checkForUpdates)
        }
        mutable.value = next
    }

    private fun load(): SettingsData {
        val d = SettingsData()
        return SettingsData(
            metricUnits = prefs.getBoolean("metric", d.metricUnits),
            simulateBike = prefs.getBoolean("simulate", d.simulateBike),
            showOverlayOnLaunch = prefs.getBoolean("overlayOnLaunch", d.showOverlayOnLaunch),
            overlayFields = prefs.getString("overlayFields", null)
                ?.split(",")?.mapNotNull { n -> OverlayField.entries.find { it.name == n } }?.toSet()
                ?: d.overlayFields,
            overlayX = prefs.getInt("overlayX", d.overlayX),
            overlayY = prefs.getInt("overlayY", d.overlayY),
            overlayCompact = prefs.getBoolean("overlayCompact", d.overlayCompact),
            pinnedApps = prefs.getString("pinned", null)?.split(",")?.filter { it.isNotEmpty() } ?: d.pinnedApps,
            hrAddress = prefs.getString("hrAddress", null),
            hrName = prefs.getString("hrName", null),
            riderTimeoutMin = prefs.getInt("riderTimeout", d.riderTimeoutMin),
            checkForUpdates = prefs.getBoolean("checkUpdates", d.checkForUpdates),
        )
    }
}
