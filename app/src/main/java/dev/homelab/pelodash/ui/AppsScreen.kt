package dev.homelab.pelodash.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.homelab.pelodash.core.Settings
import dev.homelab.pelodash.core.SettingsData

@Composable
internal fun AppsScreen(store: Settings, settings: SettingsData, apps: List<AppEntry>?) {
    if (apps == null) {
        Text("Loading apps", color = Palette.Muted, style = Type.Body)
        return
    }
    val context = LocalContext.current
    val byPackage = remember(apps) { apps.associateBy { it.packageName } }
    val installed = byPackage.keys
    val pins = remember(settings.pinnedApps, installed) { effectivePins(settings.pinnedApps, installed) }
    val suggested = settings.pinnedApps.none { it in installed }
    val edit = { change: (List<String>) -> List<String> ->
        store.update { it.copy(pinnedApps = change(effectivePins(it.pinnedApps, installed))) }
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(0.7f).fillMaxHeight()) {
            Text("On the ride screen", color = Palette.Text, style = Type.Title)
            Text(
                when {
                    pins.isEmpty() -> "None of the usual media apps are installed. Pin any app from the list. " +
                        "Apps can be sideloaded, for example with adb install, and show up here once installed."
                    suggested -> "Suggested media apps. Pin or move something to make this list your own."
                    else -> "Shown in this order."
                },
                Modifier.padding(top = 4.dp, bottom = 12.dp),
                color = Palette.Muted,
                style = Type.Small,
            )
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(pins, key = { _, pkg -> pkg }) { index, pkg ->
                    PinnedRow(
                        app = byPackage.getValue(pkg),
                        canMoveUp = index > 0,
                        canMoveDown = index < pins.lastIndex,
                        canRemove = canUnpin(pins, pkg, installed),
                        onMove = { by -> edit { movePin(it, pkg, by) } },
                        onRemove = { edit { togglePin(it, pkg) } },
                    )
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Text("All apps", color = Palette.Text, style = Type.Title)
            Text(
                "Tap to open. Use the pin to add or remove it from the ride screen.",
                Modifier.padding(top = 4.dp, bottom = 12.dp), color = Palette.Muted, style = Type.Small,
            )
            LazyVerticalGrid(
                GridCells.Fixed(2),
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(apps, key = { it.packageName }) { app ->
                    val pinned = app.packageName in pins
                    AppRow(
                        app = app,
                        pinned = pinned,
                        canToggle = !pinned || canUnpin(pins, app.packageName, installed),
                        onOpen = { launchApp(context, app, settings) },
                        onToggle = { edit { togglePin(it, app.packageName) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun PinnedRow(
    app: AppEntry,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canRemove: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(app.packageName, 48.dp)
        Label(app.label, Modifier.weight(1f))
        Action(Icons.Rounded.ArrowUpward, "Move ${app.label} earlier", canMoveUp) { onMove(-1) }
        Action(Icons.Rounded.ArrowDownward, "Move ${app.label} later", canMoveDown) { onMove(1) }
        Action(Icons.Rounded.Close, "Remove ${app.label}", canRemove, onRemove)
    }
}

@Composable
private fun AppRow(app: AppEntry, pinned: Boolean, canToggle: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app.packageName, 56.dp)
        Label(app.label, Modifier.weight(1f))
        Action(
            if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            if (pinned) "Unpin ${app.label}" else "Pin ${app.label}",
            canToggle,
            onToggle,
        )
    }
}

@Composable
private fun Label(text: String, modifier: Modifier) {
    Text(
        text, modifier.padding(horizontal = 12.dp), color = Palette.Text, style = Type.Body,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Action(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick,
        Modifier.size(60.dp),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = Palette.Text, disabledContentColor = Palette.Line),
    ) {
        Icon(icon, description, Modifier.size(28.dp))
    }
}
