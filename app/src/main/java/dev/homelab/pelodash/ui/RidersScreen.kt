package dev.homelab.pelodash.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.homelab.pelodash.App
import dev.homelab.pelodash.core.NO_VALUE
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.core.distanceUnit
import dev.homelab.pelodash.core.formatDistance
import dev.homelab.pelodash.core.formatDuration
import dev.homelab.pelodash.core.formatWhole
import dev.homelab.pelodash.household.HouseholdStore
import dev.homelab.pelodash.household.RideRecord
import dev.homelab.pelodash.household.Rider
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

internal val Rider.color: Color get() = Palette.Riders[colorIndex.mod(Palette.Riders.size)]

@Composable
internal fun RiderDot(color: Color, size: Dp = 16.dp) = Box(Modifier.size(size).clip(CircleShape).background(color))

@Composable
private fun rememberActiveRider(store: HouseholdStore): Rider? {
    val riders by store.riders.collectAsStateWithLifecycle()
    val id by store.activeRiderId.collectAsStateWithLifecycle()
    return riders.find { it.id == id }
}

/** Shows who the ride belongs to while riding. */
@Composable
internal fun ActiveRiderTag(store: HouseholdStore, onClick: () -> Unit) {
    val rider = rememberActiveRider(store)
    Row(
        Modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RiderDot(rider?.color ?: Palette.Muted)
        Text(
            rider?.name ?: "Guest", Modifier.widthInName(), color = Palette.Text, style = Type.Heading,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Modifier.widthInName() = widthIn(max = 160.dp)

/** Picks the active rider. A ride in progress, or just ended, goes with them. */
@Composable
internal fun RiderChips(store: HouseholdStore, modifier: Modifier = Modifier, onAdd: (() -> Unit)? = null) {
    val riders by store.riders.collectAsStateWithLifecycle()
    val active by store.activeRiderId.collectAsStateWithLifecycle()
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(riders, key = { it.id }) { rider ->
            RiderChip(rider.name, rider.color, rider.id == active) { store.setActiveRider(rider.id) }
        }
        if (riders.isNotEmpty()) {
            item(key = "guest") { RiderChip("Guest", Palette.Muted, active == null) { store.setActiveRider(null) } }
        }
        if (onAdd != null) item(key = "add") { SecondaryButton("Add rider", onClick = onAdd) }
    }
}

@Composable
private fun RiderChip(name: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Palette.Text else Palette.Surface)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RiderDot(color)
        Text(
            name, Modifier.widthInName(), color = if (selected) Palette.Background else Palette.Text,
            style = Type.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Shown before a ride: who is riding, and how they set the bike. */
@Composable
internal fun RiderSetup(store: HouseholdStore, onAdd: () -> Unit, modifier: Modifier) {
    val riders by store.riders.collectAsStateWithLifecycle()
    val rider = rememberActiveRider(store)
    Column(modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        HorizontalDivider(color = Palette.Line)
        Text("Who's riding?", color = Palette.Muted, style = Type.Heading)
        RiderChips(store, onAdd = onAdd)
        when {
            rider != null -> Fit(rider)
            riders.isEmpty() -> Text(
                "Add a rider to save their seat and handlebar settings and put their rides on the house leaderboard.",
                color = Palette.Muted, style = Type.Body,
            )
            else -> Text("Guest rides count on the leaderboard once someone claims them under Riders.", color = Palette.Muted, style = Type.Body)
        }
    }
}

@Composable
private fun Fit(rider: Rider, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        listOf(
            "Seat height" to rider.seatHeight,
            "Seat depth" to rider.seatDepth,
            "Handlebars" to rider.handlebarHeight,
        ).forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(label, color = Palette.Muted, style = Type.Body, maxLines = 1)
                Text(
                    value.ifEmpty { NO_VALUE }, color = if (value.isEmpty()) Palette.Muted else Palette.Text,
                    style = numerals(if (value.length > 6) 28 else 56), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun RidersScreen(app: App, metrics: State<RideMetrics>, metric: Boolean, onEdit: (Long) -> Unit) {
    val store = app.household
    val riders by store.riders.collectAsStateWithLifecycle()
    val rides = rememberFinishedRides(app)
    val unclaimed = rides.filter { it.riderId == null }
    val active by store.activeRiderId.collectAsStateWithLifecycle()
    val inRide by remember { derivedStateOf { metrics.value.phase != RidePhase.Ready } }
    var picked by rememberSaveable { mutableStateOf(active ?: UNCLAIMED) }
    val showUnclaimed = picked == UNCLAIMED && unclaimed.isNotEmpty()
    val rider = if (showUnclaimed) null else riders.find { it.id == picked } ?: riders.find { it.id == active } ?: riders.firstOrNull()

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        Column(Modifier.width(340.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Riders", color = Palette.Text, style = Type.Title)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(riders, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (item.id == rider?.id) Palette.Surface else Color.Transparent)
                            .selectable(item.id == rider?.id, role = Role.Tab) { picked = item.id }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        RiderDot(item.color, 20.dp)
                        Column {
                            Text(item.name, color = Palette.Text, style = Type.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.id == active) Text("On the bike now", color = Palette.Muted, style = Type.Small)
                        }
                    }
                }
                if (unclaimed.isNotEmpty()) {
                    item(key = "unclaimed") {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(12.dp))
                                .background(if (showUnclaimed) Palette.Surface else Color.Transparent)
                                .selectable(showUnclaimed, role = Role.Tab) { picked = UNCLAIMED }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            RiderDot(Palette.Muted, 20.dp)
                            Text("Unclaimed (${unclaimed.size})", color = Palette.Text, style = Type.Heading)
                        }
                    }
                }
            }
            PrimaryButton("Add rider") { onEdit(0) }
        }
        if (showUnclaimed) {
            UnclaimedRides(app, unclaimed, metric, Modifier.weight(1f))
        } else if (rider == null) {
            Text(
                "Each rider gets their own seat and handlebar settings, heart-rate device and saved rides.",
                Modifier.padding(top = 48.dp), color = Palette.Muted, style = Type.Body,
            )
        } else {
            RiderDetail(app, rider, rides.filter { it.riderId == rider.id }, rider.id == active, inRide, metric, { onEdit(rider.id) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun RiderDetail(
    app: App,
    rider: Rider,
    rides: List<RideRecord>,
    active: Boolean,
    inRide: Boolean,
    metric: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier,
) {
    var deletingRider by remember(rider.id) { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "head") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(rider.name, color = Palette.Text, style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Fit(rider)
                Text(
                    "Heart rate: ${rider.hrName ?: if (rider.hrAddress != null) "device saved" else "none yet. Connect one in Settings while ${rider.name} is on the bike"}",
                    color = Palette.Muted, style = Type.Body,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!active) {
                        PrimaryButton(if (inRide) "Give this ride to ${rider.name.take(12)}" else "Ride as ${rider.name.take(12)}") {
                            app.session.choose(rider.id)
                        }
                    }
                    SecondaryButton("Edit", onClick = onEdit)
                    SecondaryButton("Delete") { deletingRider = true }
                }
                HorizontalDivider(color = Palette.Line)
                Text(if (rides.isEmpty()) "No rides yet" else "Rides", color = Palette.Text, style = Type.Heading)
            }
        }
        items(rides, key = { it.id }) { ride -> RideRow(app, ride, metric) }
    }
    if (deletingRider) {
        ConfirmDialog(
            title = "Delete ${rider.name}?",
            text = "This also deletes their ${rides.size} saved ${if (rides.size == 1) "ride" else "rides"} and can't be undone.",
            confirm = "Delete", dismiss = "Keep",
            onDismiss = { deletingRider = false },
            onConfirm = {
                deletingRider = false
                app.scope.launch { app.household.deleteRider(rider.id) }
            },
        )
    }
}

/** Saved rides without the one still going. */
@Composable
internal fun rememberFinishedRides(app: App): List<RideRecord> {
    val rides by app.household.rides.collectAsStateWithLifecycle()
    val live by app.recorder.liveRideId.collectAsStateWithLifecycle()
    return remember(rides, live) { rides.filter { it.id != live } }
}

private const val UNCLAIMED = -1L

@Composable
private fun UnclaimedRides(app: App, rides: List<RideRecord>, metric: Boolean, modifier: Modifier) {
    LazyColumn(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item(key = "head") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Unclaimed workouts", color = Palette.Text, style = Type.Title)
                Text(
                    "Recorded with no rider chosen, or as a guest. Tap Claim to give one to a rider and count it on the leaderboard.",
                    color = Palette.Muted, style = Type.Body,
                )
            }
        }
        items(rides, key = { it.id }) { ride -> RideRow(app, ride, metric) }
    }
}

@Composable
private fun AssignDialog(app: App, ride: RideRecord, onDismiss: () -> Unit) {
    val riders by app.household.riders.collectAsStateWithLifecycle()
    val assign = { riderId: Long? ->
        onDismiss()
        app.scope.launch { app.household.assignRide(ride.id, riderId) }
        Unit
    }
    Dialog(onDismiss) {
        Column(
            Modifier.width(480.dp).clip(RoundedCornerShape(20.dp)).background(Palette.Surface).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Whose workout was this?", color = Palette.Text, style = Type.Title)
            Text("${rideDate(ride)}, ${formatDuration(ride.durationMs)}", color = Palette.Muted, style = Type.Body)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(riders.filter { it.id != ride.riderId }, key = { it.id }) { rider ->
                    AssignRow(rider.name, rider.color) { assign(rider.id) }
                }
                if (ride.riderId != null) item(key = "nobody") { AssignRow("Unclaimed", Palette.Muted) { assign(null) } }
            }
            SecondaryButton("Cancel", Modifier.fillMaxWidth(), onDismiss)
        }
    }
}

@Composable
private fun AssignRow(name: String, color: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Background)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RiderDot(color, 20.dp)
        Text(name, color = Palette.Text, style = Type.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")

private fun rideDate(ride: RideRecord): String =
    dateFormat.format(Instant.ofEpochMilli(ride.startedAtMs).atZone(ZoneId.systemDefault()))

@Composable
private fun RideRow(app: App, ride: RideRecord, metric: Boolean) {
    var deleting by remember { mutableStateOf(false) }
    var assigning by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(rideDate(ride), Modifier.weight(1.7f), color = Palette.Text, style = Type.Body)
        listOf(
            formatDuration(ride.durationMs),
            "${formatDistance(ride.distanceMi, metric)} ${distanceUnit(metric)}",
            "${formatWhole(ride.outputKj)} kJ",
            "${formatWhole(ride.avgPowerW)} W avg",
        ).forEach { Text(it, Modifier.weight(1f), color = Palette.Muted, style = Type.Small, maxLines = 1) }
        TextButton({ assigning = true }, Modifier.heightIn(min = 56.dp)) {
            Text(if (ride.riderId == null) "Claim" else "Move", color = Palette.Text, style = Type.Body)
        }
        IconButton({ deleting = true }, Modifier.size(56.dp)) {
            Icon(Icons.Rounded.Delete, contentDescription = "Delete ride", tint = Palette.Muted)
        }
    }
    if (assigning) AssignDialog(app, ride) { assigning = false }
    if (deleting) {
        ConfirmDialog(
            title = "Delete this ride?",
            text = "${rideDate(ride)}, ${formatDuration(ride.durationMs)}. It can't be brought back.",
            confirm = "Delete", dismiss = "Keep",
            onDismiss = { deleting = false },
            onConfirm = {
                deleting = false
                app.scope.launch { app.household.deleteRide(ride.id) }
            },
        )
    }
}

/** Full screen, with the fields at the top so the on-screen keyboard does not cover them. */
@Composable
internal fun RiderEditor(app: App, id: Long, onClose: () -> Unit) {
    val store = app.household
    val original = remember(id) { store.riders.value.find { it.id == id } }
    var name by rememberSaveable { mutableStateOf(original?.name.orEmpty()) }
    var seatHeight by rememberSaveable { mutableStateOf(original?.seatHeight.orEmpty()) }
    var seatDepth by rememberSaveable { mutableStateOf(original?.seatDepth.orEmpty()) }
    var bars by rememberSaveable { mutableStateOf(original?.handlebarHeight.orEmpty()) }
    val riders by store.riders.collectAsStateWithLifecycle()
    val taken = riders.any { it.id != id && it.name.equals(name.trim(), ignoreCase = true) }

    fun save() {
        val guest = store.activeRiderId.value == null
        val base = riders.find { it.id == id } ?: Rider(
            name = "",
            colorIndex = Palette.Riders.indices.minBy { i -> riders.count { it.colorIndex == i } },
            // Someone who paired a watch and then made a profile expects to keep the watch.
            hrAddress = app.settings.data.value.hrAddress.takeIf { guest },
            hrName = app.settings.data.value.hrName.takeIf { guest },
        )
        val rider = base.copy(name = name, seatHeight = seatHeight, seatDepth = seatDepth, handlebarHeight = bars)
        app.scope.launch {
            val saved = store.saveRider(rider)
            // During a ride this would hand the ride over, so then it stays an explicit choice.
            if (id == 0L && (app.ride.metrics.value.phase == RidePhase.Ready || !app.session.chosen.value)) app.session.choose(saved)
        }
        onClose()
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 64.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (original == null) "New rider" else "Edit rider", color = Palette.Text, style = Type.Title)
            Spacer(Modifier.weight(1f))
            SecondaryButton("Cancel", onClick = onClose)
            PrimaryButton("Save", enabled = name.isNotBlank() && !taken, onClick = ::save)
        }
        Field("Name", name, Modifier.fillMaxWidth(), KeyboardCapitalization.Words, if (taken) "Someone already has this name" else null) { name = it.take(24) }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val cell = Modifier.weight(1f)
            Field("Seat height", seatHeight, cell, KeyboardCapitalization.Characters) { seatHeight = it.take(12) }
            Field("Seat depth", seatDepth, cell, KeyboardCapitalization.Characters) { seatDepth = it.take(12) }
            Field("Handlebar height", bars, cell, KeyboardCapitalization.Characters, last = true) { bars = it.take(12) }
        }
        Text("Use the numbers or letters marked on each post of the bike.", color = Palette.Muted, style = Type.Body)
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    modifier: Modifier,
    capitals: KeyboardCapitalization,
    error: String? = null,
    last: Boolean = false,
    onChange: (String) -> Unit,
) = OutlinedTextField(
    value, onChange, modifier,
    textStyle = Type.Title.copy(color = Palette.Text),
    label = { Text(label, style = Type.Small) },
    isError = error != null,
    supportingText = error?.let { { Text(it, color = Palette.Warning, style = Type.Small) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(capitalization = capitals, imeAction = if (last) ImeAction.Done else ImeAction.Next),
)
