package dev.homelab.pelodash.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.homelab.pelodash.App
import dev.homelab.pelodash.core.RideMetrics
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.household.Rider
import dev.homelab.pelodash.update.UpdateState

/** What the app opens on, and returns to when nobody has used the bike for a while. */
@Composable
internal fun RiderPicker(app: App, metrics: State<RideMetrics>, onAddRider: () -> Unit, onOpenRiders: () -> Unit, onOpenSettings: () -> Unit) {
    val loaded by app.household.loaded.collectAsStateWithLifecycle()
    val riders by app.household.riders.collectAsStateWithLifecycle()
    val update by app.updater.state.collectAsStateWithLifecycle()
    val riding by remember(metrics) { derivedStateOf { metrics.value.phase != RidePhase.Ready } }
    val unclaimed = rememberFinishedRides(app).count { it.riderId == null }
    if (!loaded) return
    Column(Modifier.fillMaxSize().padding(start = 12.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Who's riding?", color = Palette.Text, style = numerals(56))
        Text(
            when {
                riding -> "A ride has already started. It goes to whoever you choose."
                riders.isEmpty() -> "Add a rider to save their seat and handlebar settings and their rides."
                else -> "Forgot last time? Unclaimed workouts can be given to a rider later."
            },
            color = Palette.Muted, style = Type.Heading,
        )
        LazyVerticalGrid(
            GridCells.Adaptive(300.dp),
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(riders, key = { it.id }) { rider ->
                PickerCard(rider.name, rider.color, fitLine(rider)) { app.session.choose(rider.id) }
            }
            item(key = "guest") { PickerCard("Guest", Palette.Muted, "Can be claimed later") { app.session.choose(null) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            SecondaryButton("Add rider", onClick = onAddRider)
            if (unclaimed > 0 && riders.isNotEmpty()) {
                SecondaryButton(if (unclaimed == 1) "1 unclaimed workout" else "$unclaimed unclaimed workouts", onClick = onOpenRiders)
            }
            (update as? UpdateState.Available)?.let {
                SecondaryButton("Update to ${it.release.version}", onClick = onOpenSettings)
            }
        }
    }
}

private fun fitLine(rider: Rider): String = listOf(
    "Seat" to rider.seatHeight, "depth" to rider.seatDepth, "bars" to rider.handlebarHeight,
).filter { it.second.isNotEmpty() }.joinToString("   ") { (label, value) -> "$label $value" }

@Composable
private fun PickerCard(name: String, color: Color, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(20.dp)).background(Palette.Surface)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        RiderDot(color, 40.dp)
        Column {
            Text(name, color = Palette.Text, style = Type.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, color = Palette.Muted, style = Type.Body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
