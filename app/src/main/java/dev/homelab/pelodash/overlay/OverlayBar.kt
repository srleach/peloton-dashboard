package dev.homelab.pelodash.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.homelab.pelodash.core.OverlayField
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.ui.Palette
import kotlinx.coroutines.flow.StateFlow

internal class OverlayActions(
    val toggleCompact: () -> Unit,
    val pause: () -> Unit,
    val resume: () -> Unit,
    val home: () -> Unit,
    val hide: () -> Unit,
)

private val BarColor = Color(0xD90B0E13)
private val BarShape = RoundedCornerShape(14.dp)
private val Colors = darkColorScheme()

private val ValueStyle = TextStyle(
    fontSize = 36.sp,
    lineHeight = 40.sp,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = "tnum",
)
private val LabelStyle = TextStyle(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)

private val OverlayField.accent: Color
    get() = when (this) {
        OverlayField.Power -> Palette.Power
        OverlayField.Cadence -> Palette.Cadence
        OverlayField.Resistance -> Palette.Resistance
        OverlayField.Speed -> Palette.Speed
        OverlayField.Calories -> Palette.Calories
        OverlayField.HeartRate -> Palette.HeartRate
        OverlayField.Time -> Palette.Text
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverlayBar(states: StateFlow<OverlayState>, actions: OverlayActions) {
    val state by states.collectAsState()
    MaterialTheme(colorScheme = Colors) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(BarColor, BarShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = if (state.compact) "Show labels and controls" else "Show values only",
                    onClick = actions.toggleCompact,
                )
                .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            state.status?.let {
                Text(it, color = Palette.Warning, style = LabelStyle, modifier = Modifier.padding(horizontal = 8.dp))
            }
            // With every field switched off the bar still needs something to find and drag.
            if (state.tiles.isEmpty() && state.status == null) {
                Text("PeloDash", color = Palette.Muted, style = LabelStyle, modifier = Modifier.padding(horizontal = 8.dp))
            }
            val dimmed = state.phase == RidePhase.Paused
            // Weighted, so the controls are measured first and fit on a narrow (portrait) screen too.
            FlowRow(Modifier.weight(1f, fill = false)) {
                state.tiles.forEach { Tile(it, state.compact, dimmed) }
            }
            if (!state.compact) Controls(state.phase, actions)
        }
    }
}

@Composable
private fun Tile(tile: OverlayTile, compact: Boolean, dimmed: Boolean) {
    // Reserved width keeps the window from resizing each time a value gains or loses a digit.
    val valueWidth = when (tile.field) {
        OverlayField.Time -> 124.dp
        OverlayField.Speed -> 76.dp
        else -> 64.dp
    }
    val unitWidth = if (compact || tile.unit.isEmpty()) 0.dp else 34.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 5.dp).widthIn(min = valueWidth + unitWidth),
    ) {
        if (!compact) Text(tile.field.label, color = Palette.Muted, style = LabelStyle, maxLines = 1)
        Row {
            val accent = tile.field.accent
            Text(
                tile.value,
                color = if (dimmed) accent.copy(alpha = 0.5f) else accent,
                style = ValueStyle,
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
            if (!compact && tile.unit.isNotEmpty()) {
                Text(
                    tile.unit,
                    color = Palette.Muted,
                    style = LabelStyle,
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline().padding(start = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun Controls(phase: RidePhase, actions: OverlayActions) {
    Row {
        when (phase) {
            RidePhase.Active -> Control(Icons.Filled.Pause, "Pause ride", actions.pause)
            RidePhase.Paused -> Control(Icons.Filled.PlayArrow, "Resume ride", actions.resume)
            RidePhase.Ready -> Unit
        }
        Control(Icons.Filled.Home, "Open PeloDash", actions.home)
        Control(Icons.Filled.Close, "Hide overlay", actions.hide)
    }
}

@Composable
private fun Control(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(56.dp).clickable(onClick = onClick),
    ) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(28.dp))
    }
}
