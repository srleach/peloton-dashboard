package dev.homelab.pelodash.ui

import android.app.ActivityManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.homelab.pelodash.App
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.overlay.RideService
import dev.homelab.pelodash.system.homeScreenIntent
import dev.homelab.pelodash.system.isHomeApp
import dev.homelab.pelodash.update.UpdateState
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (openAsHomeScreen()) return
        if (intent.hasCategory(Intent.CATEGORY_HOME)) closeOrdinaryCopy()
        val app = application as App
        lifecycleScope.launch {
            app.ride.metrics.map { it.phase == RidePhase.Active }.distinctUntilChanged().collect { active ->
                val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                if (active) window.addFlags(flag) else window.clearFlags(flag)
            }
        }
        setContent { PeloDashTheme { Dashboard(app, onStopApp = ::stopApp) } }
    }

    override fun onStart() {
        super.onStart()
        if (!isFinishing && !openAsHomeScreen()) RideService.start(this)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        (application as App).session.touch()
    }

    /** It would otherwise stay behind when PeloDash becomes the home screen while open. */
    private fun closeOrdinaryCopy() = getSystemService(ActivityManager::class.java).appTasks
        .filterNot { it.taskInfo.baseIntent.hasCategory(Intent.CATEGORY_HOME) }
        .forEach { it.finishAndRemoveTask() }

    /** Hands over to the home-screen copy when PeloDash is the home app but was opened as an ordinary one. */
    private fun openAsHomeScreen(): Boolean {
        if (intent.hasCategory(Intent.CATEGORY_HOME) || !isHomeApp(this)) return false
        startActivity(homeScreenIntent())
        finish()
        return true
    }

    private fun stopApp() {
        RideService.stop(this)
        finish()
    }
}

private enum class Screen(val label: String, val icon: ImageVector) {
    Ride("Ride", Icons.Rounded.Speed),
    Apps("Apps", Icons.Rounded.Apps),
    Riders("Riders", Icons.Rounded.Person),
    House("House", Icons.Rounded.EmojiEvents),
    Settings("Settings", Icons.Rounded.Settings),
}

@Composable
private fun Dashboard(app: App, onStopApp: () -> Unit) {
    var screen by rememberSaveable { mutableStateOf(Screen.Ride) }
    /** Rider being edited: 0 for a new one, null when the editor is closed. */
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var ended by remember { mutableStateOf<RideMetrics?>(null) }
    val metrics = app.ride.metrics.collectAsStateWithLifecycle()
    val settings by app.settings.data.collectAsStateWithLifecycle()
    val apps = rememberInstalledApps()
    val riderChosen by app.session.chosen.collectAsStateWithLifecycle()
    val update by app.updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isHome by rememberOnResume { isHomeApp(context) }

    LaunchedEffect(riderChosen) {
        if (!riderChosen) {
            screen = Screen.Ride
            ended = null
            editing = null
        }
    }

    // The overlay can resume the ride behind its summary. Done would then discard the new part.
    LaunchedEffect(ended) {
        val summary = ended ?: return@LaunchedEffect
        app.ride.metrics.first { it.continuedSince(summary) }
        ended = null
    }

    // Settings leaves the overlay in view, so changes to it can be seen.
    val hidesOverlay = screen != Screen.Settings || ended != null || editing != null
    LifecycleResumeEffect(hidesOverlay) {
        RideService.dashboardInFront.value = hidesOverlay
        onPauseOrDispose { RideService.dashboardInFront.value = false }
    }

    Box(Modifier.fillMaxSize().background(Palette.Background).systemBarsPadding()) {
        val summary = ended
        if (summary != null) {
            val done = {
                app.ride.reset()
                ended = null
            }
            BackHandler(onBack = done)
            RideSummary(app, summary, settings.metricUnits, done)
            return@Box
        }
        editing?.let { id ->
            BackHandler { editing = null }
            RiderEditor(app, id) { editing = null }
            return@Box
        }
        // There is nothing behind a home screen to go back to.
        BackHandler(enabled = screen != Screen.Ride || isHome) { screen = Screen.Ride }
        Row(Modifier.fillMaxSize()) {
            NavRail(screen, updateReady = update is UpdateState.Available) { screen = it }
            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 12.dp)) {
                when (screen) {
                    Screen.Ride -> if (!riderChosen) RiderPicker(
                        app, metrics, onAddRider = { editing = 0 }, onOpenRiders = { screen = Screen.Riders },
                        onOpenSettings = { screen = Screen.Settings },
                    ) else RideScreen(
                        app = app,
                        metrics = metrics,
                        settings = settings,
                        apps = apps,
                        onEnd = {
                            // Hold the totals still behind the summary; reset happens on Done, so
                            // legs that are still turning do not start a new ride underneath it.
                            app.ride.pause()
                            ended = app.ride.metrics.value
                        },
                        onOpenApps = { screen = Screen.Apps },
                        onOpenSettings = { screen = Screen.Settings },
                        onOpenRiders = { screen = Screen.Riders },
                        onAddRider = { editing = 0 },
                    )
                    Screen.Apps -> AppsScreen(app.settings, settings, apps)
                    Screen.Riders -> RidersScreen(app, metrics, settings.metricUnits) { editing = it }
                    Screen.House -> LeaderboardScreen(app.household, settings.metricUnits)
                    Screen.Settings -> SettingsScreen(app, settings, onStopApp.takeUnless { isHome })
                }
            }
        }
    }
}

/** Null until the first load. While resumed, follows installs and removals. */
@Composable
private fun rememberInstalledApps(): List<AppEntry>? {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            packageChanges(context).conflate().collect { apps = loadApps(context) }
        }
    }
    return apps
}

@Composable
private fun NavRail(current: Screen, updateReady: Boolean, onSelect: (Screen) -> Unit) {
    Column(
        Modifier.fillMaxHeight().width(104.dp).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Screen.entries.forEach { item ->
            val selected = item == current
            val tint = if (selected) Palette.Text else Palette.Muted
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (selected) Palette.Surface else Color.Transparent)
                    .selectable(selected, role = Role.Tab) { onSelect(item) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box {
                    Icon(item.icon, contentDescription = null, Modifier.size(32.dp), tint = tint)
                    if (updateReady && item == Screen.Settings) {
                        Box(
                            Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(Palette.Power)
                                .semantics { contentDescription = "Update available" },
                        )
                    }
                }
                Text(item.label, color = tint, style = Type.Small)
            }
        }
    }
}
