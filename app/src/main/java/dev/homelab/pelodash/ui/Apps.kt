package dev.homelab.pelodash.ui

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings as SystemSettings
import android.util.LruCache
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import dev.homelab.pelodash.core.SettingsData
import dev.homelab.pelodash.overlay.RideService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

internal data class AppEntry(val packageName: String, val label: String)

/** Suggested when nothing is pinned, in this order. */
internal val defaultMediaApps = listOf(
    "com.netflix.mediaclient",
    "com.google.android.youtube",
    "app.revanced.android.youtube",
    "org.schabi.newpipe",
    "com.google.android.apps.youtube.music",
    "com.spotify.music",
    "com.disney.disneyplus",
    "com.plexapp.android",
    "org.jellyfin.mobile",
    "com.mb.android",
    "com.amazon.avod.thirdpartyclient",
    "tv.twitch.android.app",
    "org.videolan.vlc",
    "org.xbmc.kodi",
    "com.wbd.stream",
    "com.hulu.plus",
    "com.peacocktv.peacockandroid",
    "com.cbs.app",
    "com.crunchyroll.crunchyroid",
    "com.apple.android.music",
    "com.amazon.mp3",
    "tv.plex.labs.plexamp",
    "au.com.shiftyjelly.pocketcasts",
    "com.audible.application",
    "com.android.chrome",
    "org.mozilla.firefox",
    "com.brave.browser",
    "com.microsoft.emmx",
    "com.duckduckgo.mobile.android",
    "com.opera.browser",
    "com.vivaldi.browser",
)

/** What the launch row shows: the rider's installed pins, or the suggestions if there are none. */
internal fun effectivePins(pinned: List<String>, installed: Set<String>): List<String> =
    pinned.filter { it in installed }.ifEmpty { defaultMediaApps.filter { it in installed } }

internal fun togglePin(pins: List<String>, packageName: String): List<String> =
    if (packageName in pins) pins - packageName else pins + packageName

/** Moves one place at a time; out-of-range moves and unknown packages change nothing. */
internal fun movePin(pins: List<String>, packageName: String, by: Int): List<String> {
    val from = pins.indexOf(packageName)
    val to = from + by
    if (from < 0 || to !in pins.indices) return pins
    return pins.toMutableList().apply { add(to, removeAt(from)) }
}

/** False when unpinning would only bring the same suggestions straight back. */
internal fun canUnpin(pins: List<String>, packageName: String, installed: Set<String>): Boolean =
    effectivePins(togglePin(pins, packageName), installed) != pins

internal suspend fun loadApps(context: Context): List<AppEntry> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(launcher, 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != context.packageName }
        .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .sortedBy { it.label.lowercase() }
}

/** Emits once at the start and then after every install, update or removal. */
internal fun packageChanges(context: Context): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
        addAction(Intent.ACTION_PACKAGE_REPLACED)
        addAction(Intent.ACTION_PACKAGE_REMOVED)
        addDataScheme("package")
    }
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    trySend(Unit)
    awaitClose { context.unregisterReceiver(receiver) }
}

internal object AppIcons {
    private const val SIZE_PX = 120
    private val cache = LruCache<String, ImageBitmap>(80)

    fun cached(packageName: String): ImageBitmap? = cache.get(packageName)

    suspend fun load(context: Context, packageName: String): ImageBitmap? =
        cached(packageName) ?: withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName)
                    .toBitmap(SIZE_PX, SIZE_PX).asImageBitmap()
                    .also { cache.put(packageName, it) }
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
}

internal fun launchApp(context: Context, app: AppEntry, settings: SettingsData) {
    val intent = context.packageManager.getLaunchIntentForPackage(app.packageName)
    if (intent == null) {
        toast(context, "${app.label} is no longer installed")
        return
    }
    val showOverlay = settings.showOverlayOnLaunch &&
        !RideService.overlayVisible.value && SystemSettings.canDrawOverlays(context)
    if (showOverlay) RideService.showOverlay(context)
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        // SecurityException: some vendor apps list a launcher activity that others may not start.
        if (e !is ActivityNotFoundException && e !is SecurityException) throw e
        if (showOverlay) RideService.hideOverlay(context)
        toast(context, "${app.label} could not be opened")
    }
}

internal fun toast(context: Context, message: String) =
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
