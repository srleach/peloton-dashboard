package dev.homelab.pelodash.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import dev.homelab.pelodash.App
import dev.homelab.pelodash.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UpdateState {
    data object Unknown : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    /** Waiting for the rider to confirm in Android's own dialog. */
    data class Confirming(val release: Release) : UpdateState
    /** [release] is set when trying the install again makes sense. */
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * Finds newer releases on GitHub and hands them to Android's installer. Android itself refuses an
 * APK signed with a different key, so a tampered release cannot replace this app.
 */
class Updater(private val context: Context, private val scope: CoroutineScope, private val automatic: () -> Boolean) {
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    val state: StateFlow<UpdateState> = mutableState.asStateFlow()
    private val busy = AtomicBoolean(false)

    suspend fun watch() {
        delay(FIRST_CHECK_MS)
        while (true) {
            if (automatic()) check(quiet = true)
            delay(CHECK_EVERY_MS)
        }
    }

    fun checkNow() {
        scope.launch { check(quiet = false) }
    }

    /** A [quiet] check leaves the state alone if GitHub can't be reached. */
    private suspend fun check(quiet: Boolean) = exclusively {
        val before = mutableState.value
        if (quiet && before is UpdateState.Confirming) return@exclusively
        if (!quiet) mutableState.value = UpdateState.Checking
        mutableState.value = try {
            val release = fetchLatest()
            val current = Version.parse(BuildConfig.VERSION_NAME)
            when {
                release == null && quiet -> before
                release == null -> UpdateState.Failed("No published release found.")
                current == null || release.version > current -> UpdateState.Available(release)
                else -> UpdateState.UpToDate
            }
        } catch (e: IOException) {
            Log.i(TAG, "Update check failed", e)
            if (quiet) before else UpdateState.Failed("Couldn't reach GitHub. Check the tablet's Wi-Fi.")
        }
    }

    fun install(release: Release) {
        scope.launch {
            exclusively {
                mutableState.value = UpdateState.Downloading(release, 0)
                try {
                    downloadAndCommit(release)
                    mutableState.value = UpdateState.Confirming(release)
                } catch (e: IOException) {
                    Log.w(TAG, "Update failed", e)
                    mutableState.value = UpdateState.Failed("The download didn't finish. Try again.", release)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Update refused", e)
                    mutableState.value = UpdateState.Failed("The download doesn't match the release, so it was not installed.")
                }
            }
        }
    }

    private suspend fun exclusively(block: suspend () -> Unit) {
        if (!busy.compareAndSet(false, true)) return
        try {
            withContext(Dispatchers.IO) { block() }
        } finally {
            busy.set(false)
        }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "PeloDash")
    }

    private fun fetchLatest(): Release? {
        val connection = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            return when (val code = connection.responseCode) {
                200 -> parseRelease(connection.inputStream.bufferedReader().readText(), BuildConfig.UPDATE_REPO)
                404 -> null
                else -> throw IOException("GitHub answered $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Streams into an installer session, so nothing is left behind if any step fails. */
    private fun downloadAndCommit(release: Release) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(release.sizeBytes)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                val digest = MessageDigest.getInstance("SHA-256")
                val connection = open(release.apkUrl)
                try {
                    if (connection.responseCode != 200) throw IOException("Download answered ${connection.responseCode}")
                    session.openWrite("app.apk", 0, release.sizeBytes).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        connection.inputStream.use { input ->
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                done += n
                                if (done > release.sizeBytes) throw SecurityException("Larger than published")
                                out.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                mutableState.value = UpdateState.Downloading(release, (done * 100 / release.sizeBytes).toInt())
                            }
                        }
                        if (done < release.sizeBytes) throw IOException("Download cut short")
                        session.fsync(out)
                    }
                } finally {
                    connection.disconnect()
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != release.sha256) throw SecurityException("Checksum differs")
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    // The installer adds its answer to the intent.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val result = Intent(context, InstallResultReceiver::class.java)
                session.commit(PendingIntent.getBroadcast(context, id, result, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    internal fun onInstallFailed(status: Int, detail: String?) {
        Log.w(TAG, "Install ended with $status: $detail")
        val release = (mutableState.value as? UpdateState.Confirming)?.release
        mutableState.value = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> release?.let(UpdateState::Available) ?: UpdateState.Unknown
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateState.Failed("Not enough free space for the update.", release)
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                UpdateState.Failed("This update can't replace the installed app. It may be signed with a different key.")
            else -> UpdateState.Failed("Android didn't install the update.", release)
        }
    }

    private companion object {
        const val TAG = "Updater"
        const val FIRST_CHECK_MS = 20_000L
        const val CHECK_EVERY_MS = 12 * 60 * 60_000L
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            (context.applicationContext as App).updater.onInstallFailed(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }
}
