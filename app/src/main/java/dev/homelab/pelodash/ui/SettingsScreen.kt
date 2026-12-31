package dev.homelab.pelodash.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.homelab.pelodash.App
import dev.homelab.pelodash.bike.SimulatedBikeSource
import dev.homelab.pelodash.core.HeartRateSource
import dev.homelab.pelodash.core.HrDevice
import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.OverlayField
import dev.homelab.pelodash.core.SettingsData
import dev.homelab.pelodash.overlay.RideService

@Composable
internal fun SettingsScreen(app: App, settings: SettingsData, onStopApp: (() -> Unit)?) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        SettingsColumn(Modifier.weight(1f)) {
            Text("Heart rate", color = Palette.Text, style = Type.Title)
            HeartRateSettings(app.heartRate, settings)
            HorizontalDivider(color = Palette.Line)
            Text("End after inactivity", color = Palette.Text, style = Type.Title)
            RiderTimeoutSettings(app, settings)
            HorizontalDivider(color = Palette.Line)
            Text("Updates", color = Palette.Text, style = Type.Title)
            UpdateSettings(app, settings)
        }
        SettingsColumn(Modifier.weight(1f)) {
            Text("Overlay", color = Palette.Text, style = Type.Title)
            OverlaySettings(app, settings)
            HorizontalDivider(color = Palette.Line)
            Text("Home screen", color = Palette.Text, style = Type.Title)
            HomeScreenSettings()
            HorizontalDivider(color = Palette.Line)
            Text("Units and bike", color = Palette.Text, style = Type.Title)
            ToggleRow("Kilometres", "Show km and km/h instead of miles and mph", settings.metricUnits) { on ->
                app.settings.update { it.copy(metricUnits = on) }
            }
            SimulatedBikeSetting(app, settings)
            // Android restarts a home screen as soon as it stops.
            if (onStopApp == null) return@SettingsColumn
            HorizontalDivider(color = Palette.Line)
            Text(
                "PeloDash keeps running behind other apps, connected to the bike and your heart-rate device. " +
                    "Stopping it disconnects both and closes the app. A ride in progress is saved up to that point.",
                color = Palette.Muted, style = Type.Small,
            )
            SecondaryButton("Stop PeloDash", onClick = onStopApp)
        }
    }
}

@Composable
private fun SettingsColumn(modifier: Modifier, content: @Composable () -> Unit) {
    val overlayVisible by RideService.overlayVisible.collectAsStateWithLifecycle()
    Column(
        modifier.fillMaxHeight().verticalScroll(rememberScrollState())
            // Room to scroll the last control clear of the overlay in its default place.
            .padding(bottom = if (overlayVisible) 96.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content() }
}

@Composable
internal fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(12.dp))
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, style = Type.Heading)
            Text(detail, color = Palette.Muted, style = Type.Small)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverlaySettings(app: App, settings: SettingsData) {
    val context = LocalContext.current
    val visible by RideService.overlayVisible.collectAsStateWithLifecycle()
    val allowed by rememberOnResume { SystemSettings.canDrawOverlays(context) }

    OverlayPermissionPrompt()
    ToggleRow(
        "Show when I open an app", "Puts your ride numbers on top of apps opened from here",
        settings.showOverlayOnLaunch,
    ) { on -> app.settings.update { it.copy(showOverlayOnLaunch = on) } }

    Text("Show these numbers", color = Palette.Text, style = Type.Heading)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OverlayField.entries.forEach { field ->
            val selected = field in settings.overlayFields
            FilterChip(
                selected = selected,
                onClick = {
                    app.settings.update {
                        val fields = it.overlayFields
                        it.copy(overlayFields = if (field in fields) fields - field else fields + field)
                    }
                },
                label = { Text(field.label, style = Type.Body) },
                modifier = Modifier.heightIn(min = 56.dp),
                // An overlay with no numbers would be an empty box, so the last one stays on.
                enabled = !selected || settings.overlayFields.size > 1,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Palette.Text,
                    selectedLabelColor = Palette.Background,
                    disabledSelectedContainerColor = Palette.Muted,
                ),
            )
        }
    }
    if (allowed) {
        SecondaryButton(if (visible) "Hide overlay" else "Show overlay now") {
            if (visible) RideService.hideOverlay(context) else RideService.showOverlay(context)
        }
        Text(
            "The overlay stays hidden on PeloDash's own Ride and Apps screens.",
            color = Palette.Muted, style = Type.Small,
        )
    }
}

/** Shows nothing once the permission is granted. */
@Composable
internal fun OverlayPermissionPrompt(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val allowed by rememberOnResume { SystemSettings.canDrawOverlays(context) }
    var noSettingsScreen by remember { mutableStateOf(false) }
    if (allowed) return
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Palette.Surface).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            if (noSettingsScreen) {
                "This tablet has no screen for that. From a computer: " +
                    "adb shell appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow"
            } else {
                "To show your numbers over other apps, find PeloDash in the next screen and allow it."
            },
            Modifier.weight(1f),
            color = Palette.Text,
            style = Type.Small,
        )
        if (!noSettingsScreen) {
            PrimaryButton("Allow overlay") {
                noSettingsScreen = !openSystemScreen(
                    context, SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, withPackage = true,
                )
            }
        }
    }
}

internal fun openSystemScreen(context: Context, action: String, withPackage: Boolean = false): Boolean = try {
    val intent = Intent(action)
    if (withPackage) intent.data = Uri.fromParts("package", context.packageName, null)
    context.startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}

@Composable
private fun SimulatedBikeSetting(app: App, settings: SettingsData) {
    val context = LocalContext.current
    val running = app.bike is SimulatedBikeSource
    ToggleRow(
        "Simulated bike", "Made-up numbers for trying the app without a bike. Takes effect after an app restart.",
        settings.simulateBike,
    ) { on -> app.settings.update { it.copy(simulateBike = on) } }
    if (settings.simulateBike != running) {
        Text(
            "Restart PeloDash to ${if (settings.simulateBike) "use the simulated bike" else "use the real bike"}. " +
                "This ends the current ride.",
            color = Palette.Text, style = Type.Body,
        )
        PrimaryButton("Restart now") { restartApp(context) }
    }
}

private fun restartApp(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return
    context.startActivity(Intent.makeRestartActivityTask(launch))
    // The bike source is chosen once per process. Exiting takes RideService with it; the activity
    // starts it again. Stopping it here instead could be delivered to the new process.
    Runtime.getRuntime().exit(0)
}

private val hrPermissions =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        // Android 11 only returns Bluetooth scan results to apps with precise location.
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }

private fun hasHrPermission(context: Context) =
    context.checkSelfPermission(hrPermissions[0]) == PackageManager.PERMISSION_GRANTED &&
        context.checkSelfPermission(hrPermissions[1]) == PackageManager.PERMISSION_GRANTED

private fun locationBlocksScan(context: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
        !context.getSystemService(LocationManager::class.java).isLocationEnabled

@Composable
private fun HeartRateSettings(source: HeartRateSource, settings: SettingsData) {
    val context = LocalContext.current
    val status by source.status.collectAsStateWithLifecycle()
    val bpm by source.bpm.collectAsStateWithLifecycle()
    val scanning by source.scanning.collectAsStateWithLifecycle()
    val devices by source.devices.collectAsStateWithLifecycle()
    val locationOff by rememberOnResume { locationBlocksScan(context) }
    val permitted by rememberOnResume { hasHrPermission(context) }
    // Results from an earlier visit may list addresses that no longer exist.
    var showResults by remember { mutableStateOf(false) }
    val startScan = {
        showResults = true
        source.startScan()
    }
    var refused by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refused = !hasHrPermission(context)
        if (!refused) {
            startScan()
            // A remembered device may have been waiting for this permission.
            source.connectRemembered()
        }
    }
    LifecycleStartEffect(source) {
        onStopOrDispose {
            source.stopScan()
            showResults = false
        }
    }

    val remembered = settings.hrAddress != null
    if (remembered) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(status.deviceName ?: settings.hrName ?: "Heart-rate device", color = Palette.Text, style = Type.Heading)
                Text(linkWord(status.state), color = Palette.Muted, style = Type.Small)
            }
            bpm?.let { Text("$it bpm", color = Palette.HeartRate, style = numerals(40)) }
            SecondaryButton("Forget") { source.forget() }
        }
    }
    status.message?.let { Text(it, color = Palette.Warning, style = Type.Body) }

    if (refused && !permitted) {
        Text(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                "PeloDash needs the Nearby devices permission to find a watch or strap."
            } else {
                "Android 11 needs the Location permission to find Bluetooth devices. PeloDash does not use your location."
            },
            color = Palette.Text, style = Type.Body,
        )
        SecondaryButton("Open app permissions") {
            if (!openSystemScreen(context, SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackage = true)) {
                toast(context, "This tablet has no app permissions screen")
            }
        }
    }
    if (locationOff) {
        Text(
            "Location is turned off on this tablet. Android 11 finds no Bluetooth devices until it is on.",
            color = Palette.Text, style = Type.Body,
        )
        SecondaryButton("Open location settings") {
            if (!openSystemScreen(context, SystemSettings.ACTION_LOCATION_SOURCE_SETTINGS)) {
                toast(context, "This tablet has no location settings screen")
            }
        }
    }

    if (scanning) {
        SecondaryButton("Stop searching") { source.stopScan() }
    } else {
        val label = if (remembered) "Find another device" else "Find heart-rate devices"
        PrimaryButton(label) {
            if (hasHrPermission(context)) startScan() else askPermission.launch(hrPermissions)
        }
    }
    if (scanning && devices.isEmpty()) {
        Text("Searching. Keep the watch or strap close and awake.", color = Palette.Muted, style = Type.Body)
    }
    if (showResults) {
        devices.forEach { device -> DeviceRow(device) { source.connect(device) } }
    }

    HorizontalDivider(color = Palette.Line)
    Text("Pixel Watch 3", color = Palette.Text, style = Type.Heading)
    Text(
        "1. On the watch, open Settings > Connectivity > Share Heart Rate, or the Connected Fitness " +
            "quick-settings tile.\n" +
            "2. Tap Connect on the watch.\n" +
            "3. Tap Find heart-rate devices here and pick the watch.\n" +
            "4. If a code appears, confirm it on both screens.",
        color = Palette.Muted, style = Type.Body,
    )
    Text("Any Bluetooth heart-rate strap works too. ANT+ only straps do not.", color = Palette.Muted, style = Type.Body)
}

private fun linkWord(state: LinkState) = when (state) {
    LinkState.Idle -> "Not connected"
    LinkState.Connecting -> "Connecting"
    LinkState.Connected -> "Connected"
    LinkState.Stale -> "Connected, but no recent reading"
    LinkState.Failed -> "Could not connect"
}

@Composable
private fun DeviceRow(device: HrDevice, onConnect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(12.dp))
            .background(Palette.Surface).clickable(onClick = onConnect).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(device.name.ifBlank { "Unnamed device" }, color = Palette.Text, style = Type.Heading)
            Text("${device.address}, signal ${device.rssi} dBm", color = Palette.Muted, style = Type.Small)
        }
        Text("Connect", color = Palette.Text, style = Type.Heading)
    }
}
