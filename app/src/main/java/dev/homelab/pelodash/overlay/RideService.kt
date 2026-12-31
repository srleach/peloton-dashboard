package dev.homelab.pelodash.overlay

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import dev.homelab.pelodash.App
import dev.homelab.pelodash.core.RidePhase
import dev.homelab.pelodash.system.dashboardIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Foreground service: keeps the ride running behind other apps and owns the overlay window. */
class RideService : LifecycleService() {
    private val app get() = application as App
    private var overlay: OverlayWindow? = null

    // Revoking the permission only makes the system hide the window; it does not remove it.
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        mainExecutor.execute {
            if (overlay != null && !Settings.canDrawOverlays(this)) {
                hide()
                updateNotification()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Ride status", NotificationManager.IMPORTANCE_LOW),
        )
        updateNotification()
        getSystemService(AppOpsManager::class.java)
            .startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
        app.ride.attach()
        lifecycleScope.launch {
            app.ride.metrics.map { it.phase }.distinctUntilChanged().collect { updateNotification() }
        }
        app.heartRate.connectRemembered()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_SHOW -> show()
            ACTION_HIDE -> hide()
        }
        // Every startForegroundService() call must be answered, including one that asks to stop.
        updateNotification()
        if (intent?.action == ACTION_STOP) {
            // With the id, a start() issued after this stop() keeps the service alive.
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        getSystemService(AppOpsManager::class.java).stopWatchingMode(permissionListener)
        hide()
        app.ride.detach()
        app.heartRate.stop()
        super.onDestroy()
    }

    private fun show() {
        if (overlay != null || !Settings.canDrawOverlays(this)) return
        val window = OverlayWindow(
            app,
            covered = dashboardInFront,
            onHome = { startActivity(dashboardIntent(this)) },
            onHide = { hideOverlay(this) },
        )
        if (window.show()) {
            overlay = window
            visible.value = true
        }
    }

    private fun hide() {
        overlay?.dismiss()
        overlay = null
        visible.value = false
    }

    private fun updateNotification() = startForeground(NOTIFICATION_ID, notification())

    private fun notification(): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(
                when (app.ride.metrics.value.phase) {
                    RidePhase.Ready -> "Ready to ride"
                    RidePhase.Active -> "Ride in progress"
                    RidePhase.Paused -> "Ride paused"
                },
            )
            .setContentIntent(PendingIntent.getActivity(this, 0, dashboardIntent(this), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .setShowWhen(false)
        if (overlay != null) {
            builder.addAction(0, "Hide overlay", servicePendingIntent(ACTION_HIDE))
        } else if (Settings.canDrawOverlays(this)) {
            builder.addAction(0, "Show overlay", servicePendingIntent(ACTION_SHOW))
        }
        return builder.addAction(0, "Stop", servicePendingIntent(ACTION_STOP)).build()
    }

    private fun servicePendingIntent(action: String) =
        PendingIntent.getForegroundService(this, 0, intent(this, action), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        private const val CHANNEL = "ride"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_SHOW = "dev.homelab.pelodash.SHOW_OVERLAY"
        private const val ACTION_HIDE = "dev.homelab.pelodash.HIDE_OVERLAY"
        private const val ACTION_STOP = "dev.homelab.pelodash.STOP"

        private val visible = MutableStateFlow(false)
        /** Whether the overlay is switched on, even while [dashboardInFront] keeps it out of sight. */
        val overlayVisible: StateFlow<Boolean> = visible

        /** Set by the dashboard, which shows the same numbers and needs the taps the bar would take. */
        val dashboardInFront = MutableStateFlow(false)

        /** True from the start request to the stop request, so a stop() right after start() is not lost. */
        @Volatile
        private var running = false

        /** Starts the service (sensors + ride engine) without changing overlay visibility. */
        fun start(context: Context) = send(context, null)

        /** Starts the service if needed and shows the overlay. No-op without overlay permission. */
        fun showOverlay(context: Context) {
            if (Settings.canDrawOverlays(context)) send(context, ACTION_SHOW)
        }

        fun hideOverlay(context: Context) {
            if (running) send(context, ACTION_HIDE)
        }

        /** Detaches everything and stops the service. */
        fun stop(context: Context) {
            // Not stopService(): the system crashes an app that does that before startForeground().
            if (!running) return
            send(context, ACTION_STOP)
            // A hideOverlay() that follows must not restart the stopping service.
            running = false
        }

        private fun send(context: Context, action: String?) {
            context.startForegroundService(intent(context, action))
            running = true
        }

        private fun intent(context: Context, action: String?) =
            Intent(context, RideService::class.java).setAction(action)
    }
}
