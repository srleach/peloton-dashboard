package dev.homelab.pelodash.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.homelab.pelodash.App
import dev.homelab.pelodash.bike.SimulatedBikeSource
import dev.homelab.pelodash.core.LinkState
import dev.homelab.pelodash.core.NO_VALUE
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.SettingsData
import dev.homelab.pelodash.core.Stat
import dev.homelab.pelodash.core.distanceUnit
import dev.homelab.pelodash.core.formatDistance
import dev.homelab.pelodash.core.formatDuration
import dev.homelab.pelodash.core.formatSpeed
import dev.homelab.pelodash.core.formatWhole
import dev.homelab.pelodash.core.speedUnit
import dev.homelab.pelodash.household.RideRecorder
import dev.homelab.pelodash.overlay.RideService

/** Reads one value out of the metrics, so a reader recomposes only when that value changes. */
@Composable
private fun <T> State<RideMetrics>.pick(vararg keys: Any?, read: (RideMetrics) -> T): State<T> =
    remember(this, *keys) { derivedStateOf { read(value) } }

private val RideMetrics.isLive get() = bikeState == LinkState.Connected
private val RideMetrics.hasRide get() = phase != RidePhase.Ready

private fun valueColor(value: String, accent: Color) = if (value == NO_VALUE) Palette.Muted else accent

@Composable
internal fun RideScreen(
    app: App,
    metrics: State<RideMetrics>,
    settings: SettingsData,
    apps: List<AppEntry>?,
    onEnd: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRiders: () -> Unit,
    onAddRider: () -> Unit,
) {
    val metric = settings.metricUnits
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RideHeader(app, metrics, onEnd, onOpenRiders)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            PowerPanel(app, metrics, onAddRider, Modifier.weight(1.1f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.weight(1f)) {
                    LiveStat("Cadence", "rpm", Palette.Cadence, metrics, Modifier.weight(1f), { it.cadence })
                    LiveStat("Resistance", "%", Palette.Resistance, metrics, Modifier.weight(1f), { it.resistance })
                }
                HorizontalDivider(color = Palette.Line)
                Row(Modifier.weight(1f).padding(top = 8.dp)) {
                    LiveStat(
                        "Speed", speedUnit(metric), Palette.Speed, metrics, Modifier.weight(1f),
                        { it.speedMph }, metric,
                    ) { formatSpeed(it, metric) }
                    HeartRateStat(app, metrics, onOpenSettings, Modifier.weight(1f))
                }
                HorizontalDivider(color = Palette.Line)
                Row(Modifier.weight(0.65f).padding(top = 8.dp)) {
                    Total("Calories (est.)", "kcal", Palette.Calories, metrics.pick { formatWhole(it.caloriesKcal) }, Modifier.weight(1f))
                    Total(
                        "Distance", distanceUnit(metric), Palette.Text,
                        metrics.pick(metric) { formatDistance(it.distanceMi, metric) }, Modifier.weight(1f),
                    )
                    Total("Output", "kJ", Palette.Text, metrics.pick { formatWhole(it.outputKj) }, Modifier.weight(1f))
                }
            }
        }
        LaunchRow(settings, apps, onOpenApps)
    }
}

@Composable
private fun RideHeader(app: App, metrics: State<RideMetrics>, onEnd: () -> Unit, onOpenRiders: () -> Unit) {
    val phase by metrics.pick { it.phase }
    val live by metrics.pick { it.isLive }
    val context = LocalContext.current
    var confirming by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(72.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Elapsed(metrics, if (phase == RidePhase.Paused) Palette.Muted else Palette.Text)
        Text(
            when (phase) {
                RidePhase.Ready -> if (live) "Start pedalling to begin" else ""
                RidePhase.Active -> "Riding"
                RidePhase.Paused -> "Paused"
            },
            color = Palette.Muted,
            style = Type.Heading,
        )
        if (phase != RidePhase.Ready) ActiveRiderTag(app.household, onOpenRiders)
        BikeLink(app.bike is SimulatedBikeSource, metrics, Modifier.weight(1f))
        when (phase) {
            RidePhase.Ready -> Unit
            RidePhase.Active -> SecondaryButton("Pause") { app.ride.pause() }
            RidePhase.Paused -> PrimaryButton("Resume") {
                // The notification's Stop action may have ended tracking while this screen was open.
                RideService.start(context)
                app.ride.resume()
            }
        }
        if (phase != RidePhase.Ready) SecondaryButton("End ride") { confirming = true }
    }
    if (confirming) {
        ConfirmDialog(
            title = "End this ride?",
            text = "You'll see a summary, then the totals go back to zero.",
            confirm = "End ride",
            dismiss = "Keep riding",
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                onEnd()
            },
        )
    }
}

@Composable
private fun Elapsed(metrics: State<RideMetrics>, color: Color) {
    val text by metrics.pick { formatDuration(it.elapsedMs) }
    Text(text, color = color, style = numerals(60), maxLines = 1)
}

@Composable
private fun BikeLink(simulated: Boolean, metrics: State<RideMetrics>, modifier: Modifier) {
    val state by metrics.pick { it.bikeState }
    val link = if (simulated) {
        LinkText("Simulated bike", "These numbers are not from your bike. Turn this off in Settings.")
    } else {
        bikeLinkText(state)
    }
    val trouble = simulated || state == LinkState.Stale || state == LinkState.Failed
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(link.title, color = if (trouble) Palette.Warning else Palette.Muted, style = Type.Small)
        link.help?.let {
            Text(
                it, color = Palette.Muted, style = Type.Small, textAlign = TextAlign.End,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PowerPanel(app: App, metrics: State<RideMetrics>, onAddRider: () -> Unit, modifier: Modifier) {
    val ready by metrics.pick { it.phase == RidePhase.Ready }
    val now by metrics.pick { if (it.isLive) formatWhole(it.power.current) else NO_VALUE }
    Column(modifier) {
        Text("Power", color = Palette.Muted, style = Type.Heading)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(now, Modifier.alignByBaseline(), color = valueColor(now, Palette.Power), style = numerals(152), maxLines = 1)
            Text(" W", Modifier.alignByBaseline(), color = Palette.Muted, style = numerals(40))
            Spacer(Modifier.weight(1f))
            Reference("avg", metrics.pick { if (it.hasRide) formatWhole(it.power.avg) else NO_VALUE }, Modifier.alignByBaseline())
            Spacer(Modifier.width(24.dp))
            Reference("max", metrics.pick { if (it.hasRide) formatWhole(it.power.max) else NO_VALUE }, Modifier.alignByBaseline())
        }
        // Before a ride there is no trace to show, and this is when the seat gets adjusted.
        if (ready) {
            RiderSetup(app.household, onAddRider, Modifier.weight(1f).fillMaxWidth())
        } else {
            PowerTrace(metrics, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun Reference(label: String, value: State<String>, modifier: Modifier) {
    Row(modifier) {
        Text("$label ", Modifier.alignByBaseline(), color = Palette.Muted, style = Type.Body)
        Text(value.value, Modifier.alignByBaseline(), color = valueColor(value.value, Palette.Text), style = numerals(40), maxLines = 1)
    }
}

@Composable
private fun PowerTrace(metrics: State<RideMetrics>, modifier: Modifier) {
    val ceiling = metrics.pick { traceCeiling(it.powerHistory) }
    val line = remember { Path() }
    val fill = remember { Path() }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Last 5 minutes", color = Palette.Muted, style = Type.Small)
            Text("${ceiling.value} W", color = Palette.Muted, style = Type.Small)
        }
        // Metrics are read in the draw phase only: a new point redraws without recomposing.
        Canvas(Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)) {
            val top = ceiling.value.toFloat()
            val history = metrics.value.powerHistory
            for (step in 0..2) {
                val y = size.height * step / 2f
                drawLine(Palette.Line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            if (history.size < 2) return@Canvas
            val spacing = size.width / (HISTORY_POINTS - 1)
            val startX = size.width - (history.size - 1) * spacing
            line.rewind()
            history.forEachIndexed { i, watts ->
                val x = startX + i * spacing
                val y = size.height * (1f - watts.coerceIn(0f, top) / top)
                if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            fill.rewind()
            fill.addPath(line)
            fill.lineTo(size.width, size.height)
            fill.lineTo(startX, size.height)
            fill.close()
            drawPath(fill, Palette.Power, alpha = 0.14f)
            drawPath(line, Palette.Power, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private const val HISTORY_POINTS = 300

@Composable
private fun LiveStat(
    label: String,
    unit: String,
    color: Color,
    metrics: State<RideMetrics>,
    modifier: Modifier,
    stat: (RideMetrics) -> Stat,
    key: Any? = null,
    format: (Float) -> String = ::formatWhole,
) {
    val now by metrics.pick(key) { if (it.isLive) format(stat(it).current) else NO_VALUE }
    val range by metrics.pick(key) { if (it.hasRide) rangeText(stat(it), format) else "" }
    StatCell(label, now, unit, range, color, modifier)
}

private fun rangeText(stat: Stat, format: (Float) -> String) =
    "avg ${format(stat.avg)}   max ${format(stat.max)}"

@Composable
private fun HeartRateStat(app: App, metrics: State<RideMetrics>, onSetUp: () -> Unit, modifier: Modifier) {
    val bpm by app.heartRate.bpm.collectAsStateWithLifecycle()
    val status by app.heartRate.status.collectAsStateWithLifecycle()
    val range by metrics.pick { m -> m.recordedHeartRate?.let { rangeText(it, ::formatWhole) } }
    val note = when {
        bpm != null -> range.orEmpty()
        status.message != null -> status.message.orEmpty()
        status.state == LinkState.Idle -> "Tap to set up"
        status.state == LinkState.Connecting -> "Connecting"
        else -> "No reading"
    }
    StatCell(
        "Heart rate", bpm?.toString() ?: NO_VALUE, "bpm", note, Palette.HeartRate,
        modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Heart-rate settings", onClick = onSetUp),
    )
}

@Composable
internal fun StatCell(label: String, value: String, unit: String, note: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Palette.Muted, style = Type.Heading, maxLines = 1)
        Row {
            Text(value, Modifier.alignByBaseline(), color = valueColor(value, color), style = numerals(72), maxLines = 1)
            Text(" $unit", Modifier.alignByBaseline(), color = Palette.Muted, style = numerals(24), maxLines = 1)
        }
        Text(note, color = Palette.Muted, style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Total(label: String, unit: String, color: Color, value: State<String>, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Palette.Muted, style = Type.Small, maxLines = 1)
        Row {
            Text(value.value, Modifier.alignByBaseline(), color = color, style = numerals(44), maxLines = 1)
            Text(" $unit", Modifier.alignByBaseline(), color = Palette.Muted, style = numerals(20), maxLines = 1)
        }
    }
}

@Composable
private fun LaunchRow(settings: SettingsData, apps: List<AppEntry>?, onOpenApps: () -> Unit) {
    val context = LocalContext.current
    val pinned = remember(settings.pinnedApps, apps) {
        val byPackage = apps.orEmpty().associateBy { it.packageName }
        effectivePins(settings.pinnedApps, byPackage.keys).mapNotNull(byPackage::get)
    }
    Row(
        Modifier.fillMaxWidth().height(112.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pinned, key = { it.packageName }) { app ->
                LaunchTile(app.label, { launchApp(context, app, settings) }) { AppIcon(app.packageName, 72.dp) }
            }
            item(key = "all") {
                LaunchTile("All apps", onOpenApps) {
                    Box(
                        Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(Palette.Surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, Modifier.size(36.dp), tint = Palette.Text)
                    }
                }
            }
            if (apps != null && pinned.isEmpty()) {
                item(key = "none") {
                    Text(
                        "No media apps found. Sideload one (for example with adb install) and it appears here, " +
                            "or pin any app from All apps.",
                        Modifier.width(420.dp).padding(start = 8.dp, top = 16.dp),
                        color = Palette.Muted,
                        style = Type.Small,
                    )
                }
            }
        }
        if (settings.showOverlayOnLaunch) OverlayPermissionPrompt(Modifier.width(500.dp))
    }
}

@Composable
private fun LaunchTile(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Column(
        Modifier.width(104.dp).height(112.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        icon()
        Text(label, color = Palette.Text, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismiss) {
        Column(
            Modifier.width(480.dp).clip(RoundedCornerShape(20.dp)).background(Palette.Surface).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, color = Palette.Text, style = Type.Title)
            Text(text, color = Palette.Muted, style = Type.Body)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SecondaryButton(dismiss, Modifier.weight(1f), onDismiss)
                PrimaryButton(confirm, Modifier.weight(1f), onClick = onConfirm)
            }
        }
    }
}

@Composable
private fun SavedFor(app: App, ride: RideMetrics) {
    val note = when {
        app.bike is SimulatedBikeSource -> "Simulated rides are not saved."
        ride.elapsedMs < RideRecorder.MIN_RIDE_MS -> "Rides under a minute are not saved."
        else -> null
    }
    if (note != null) {
        Text(note, color = Palette.Muted, style = Type.Body)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Saved for", color = Palette.Muted, style = Type.Heading)
            RiderChips(app.household, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun RideSummary(app: App, ride: RideMetrics, metric: Boolean, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Ride complete", color = Palette.Muted, style = Type.Title)
                Text(formatDuration(ride.elapsedMs), color = Palette.Text, style = numerals(96))
            }
            PrimaryButton("Done", Modifier.width(200.dp), onClick = onDone)
        }
        SavedFor(app, ride)
        HorizontalDivider(color = Palette.Line)
        Row(Modifier.fillMaxWidth()) {
            val cell = Modifier.weight(1f)
            StatCell("Output", formatWhole(ride.outputKj), "kJ", "", Palette.Text, cell)
            StatCell("Distance", formatDistance(ride.distanceMi, metric), distanceUnit(metric), "", Palette.Text, cell)
            StatCell("Calories", formatWhole(ride.caloriesKcal), "kcal", "Estimate", Palette.Calories, cell)
        }
        HorizontalDivider(color = Palette.Line)
        Row(Modifier.fillMaxWidth()) {
            val cell = Modifier.weight(1f)
            AverageCell("Avg power", ride.power, "W", Palette.Power, cell)
            AverageCell("Avg cadence", ride.cadence, "rpm", Palette.Cadence, cell)
            AverageCell("Avg resistance", ride.resistance, "%", Palette.Resistance, cell)
            AverageCell("Avg speed", ride.speedMph, speedUnit(metric), Palette.Speed, cell) { formatSpeed(it, metric) }
            ride.recordedHeartRate?.let { AverageCell("Avg heart rate", it, "bpm", Palette.HeartRate, cell) }
        }
    }
}

@Composable
private fun AverageCell(
    label: String,
    stat: Stat,
    unit: String,
    color: Color,
    modifier: Modifier,
    format: (Float) -> String = ::formatWhole,
) = StatCell(label, format(stat.avg), unit, "max ${format(stat.max)}", color, modifier)
