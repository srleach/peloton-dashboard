package dev.homelab.pelodash.ui

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.homelab.pelodash.App
import dev.homelab.pelodash.BuildConfig
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.SettingsData
import dev.homelab.pelodash.system.HomeButtonService
import dev.homelab.pelodash.system.isHomeApp
import dev.homelab.pelodash.system.otherHomes
import dev.homelab.pelodash.update.UpdateState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RiderTimeoutSettings(app: App, settings: SettingsData) {
    Text(
        "A workout you don't end yourself is saved and ended after this long without pedalling or touching PeloDash. " +
            "PeloDash then asks who's riding again.",
        color = Palette.Muted, style = Type.Body,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(5, 10, 20, 60, 0).forEach { minutes ->
            FilterChip(
                selected = settings.riderTimeoutMin == minutes,
                onClick = { app.settings.update { it.copy(riderTimeoutMin = minutes) } },
                label = { Text(if (minutes == 0) "Never" else "$minutes min", style = Type.Body) },
                modifier = Modifier.heightIn(min = 56.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Palette.Text, selectedLabelColor = Palette.Background,
                ),
            )
        }
    }
    if (settings.riderTimeoutMin == 0) {
        Text("Workouts only end when you end them.", color = Palette.Muted, style = Type.Small)
    }
}

@Composable
internal fun UpdateSettings(app: App, settings: SettingsData) {
    val state by app.updater.state.collectAsStateWithLifecycle()
    val inRide by remember { app.ride.metrics.map { it.phase != RidePhase.Ready }.distinctUntilChanged() }.collectAsState(false)
    val current = state
    Text(
        when (current) {
            UpdateState.Unknown -> "Version ${BuildConfig.VERSION_NAME}"
            UpdateState.Checking -> "Checking for updates"
            UpdateState.UpToDate -> "Version ${BuildConfig.VERSION_NAME} is the latest"
            is UpdateState.Available -> "Version ${current.release.version} is available. You have ${BuildConfig.VERSION_NAME}."
            is UpdateState.Downloading -> "Downloading ${current.release.version}: ${current.percent}%"
            is UpdateState.Confirming -> "Confirm the update in Android's own window. PeloDash closes while it installs."
            is UpdateState.Failed -> current.message
        },
        color = if (current is UpdateState.Failed) Palette.Warning else Palette.Text, style = Type.Body,
    )
    val release = when (current) {
        is UpdateState.Available -> current.release
        is UpdateState.Confirming -> current.release
        is UpdateState.Failed -> current.release
        else -> null
    }
    if (release != null) {
        // Installing closes the app, which would cut a ride short.
        if (inRide) Text("End your ride to install it.", color = Palette.Muted, style = Type.Body)
        PrimaryButton(if (current is UpdateState.Available) "Install update" else "Try again", enabled = !inRide) {
            app.updater.install(release)
        }
    } else if (current !is UpdateState.Downloading && current != UpdateState.Checking) {
        SecondaryButton("Check now") { app.updater.checkNow() }
    }
    ToggleRow(
        "Check automatically", "Asks GitHub twice a day. Nothing is installed until you confirm it.",
        settings.checkForUpdates,
    ) { on -> app.settings.update { it.copy(checkForUpdates = on) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreenSettings() {
    val context = LocalContext.current
    val isHome by rememberOnResume { isHomeApp(context) }
    val iconOn by rememberOnResume { homeIconEnabled(context) }
    val others by rememberOnResume { otherHomes(context) }
    Text(
        if (isHome) "PeloDash is this tablet's home screen. The Home button brings you here."
        else "Choose PeloDash as the home app to have the Home button, and starting the tablet, bring you here.",
        color = Palette.Muted, style = Type.Body,
    )
    val open = { action: String ->
        if (!openSystemScreen(context, action)) toast(context, "This tablet has no screen for that")
    }
    if (isHome) SecondaryButton("Change home screen") { open(SystemSettings.ACTION_HOME_SETTINGS) }
    else PrimaryButton("Choose home screen") { open(SystemSettings.ACTION_HOME_SETTINGS) }
    Text(
        if (iconOn) "The Home button shows the PeloDash icon."
        else "To put the PeloDash icon on the Home button, turn on \"PeloDash home icon\" under Accessibility. " +
            "It can't read the screen or see what you type.",
        color = Palette.Muted, style = Type.Body,
    )
    SecondaryButton("Accessibility settings") { open(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS) }
    Text("Leave PeloDash", color = Palette.Text, style = Type.Heading)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SecondaryButton("Tablet settings") { open(SystemSettings.ACTION_SETTINGS) }
        others.forEach { home ->
            SecondaryButton(home.label) {
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_MAIN).setComponent(home.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (e: Exception) {
                    if (e !is ActivityNotFoundException && e !is SecurityException) throw e
                    toast(context, "${home.label} could not be opened")
                }
            }
        }
    }
}

private fun homeIconEnabled(context: Context): Boolean {
    val own = ComponentName(context, HomeButtonService::class.java)
    return SystemSettings.Secure.getString(context.contentResolver, SystemSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == own }
}
