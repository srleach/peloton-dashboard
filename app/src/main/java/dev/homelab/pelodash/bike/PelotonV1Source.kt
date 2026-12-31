package dev.homelab.pelodash.bike

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.SystemClock
import android.util.Log
import dev.homelab.pelodash.core.BikeSample
import dev.homelab.pelodash.core.BikeSource
import dev.homelab.pelodash.core.LinkState
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reads the original Peloton Bike through the sensor service already on the tablet.
 *
 * Strictly read-only: that service also accepts commands that move or recalibrate the bike, so
 * only [REGISTER] and [UNREGISTER] may ever be sent to it.
 */
class PelotonV1Source(context: Context, private val scope: CoroutineScope) : BikeSource {
    private val context = context.applicationContext ?: context
    private val lock = Any()
    private val sessions = Mutex()

    private val mutableState = MutableStateFlow(LinkState.Idle)
    override val state = mutableState.asStateFlow()

    private val mutableSamples = MutableSharedFlow<BikeSample>(
        replay = 1,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val samples = mutableSamples.asSharedFlow()

    @Volatile private var job: Job? = null
    /** Zero until the current session has delivered a reading. */
    @Volatile private var lastSampleMs = 0L
    private val decoder = ReadingDecoder()

    /** The service identifies clients by this object, so register and unregister must share it. */
    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in ON_SENSOR_DATA..ON_CALIBRATION_STATUS) return super.onTransact(code, data, reply, flags)
            try {
                data.enforceInterface(CALLBACK_DESCRIPTOR)
                when (code) {
                    ON_SENSOR_DATA -> if (data.readInt() != 0) onBikeData(data)
                    ON_SENSOR_ERROR -> Log.w(TAG, "Bike sensor error ${data.readLong()}")
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Unreadable sensor callback $code", e)
            }
            if (flags and IBinder.FLAG_ONEWAY == 0) reply?.writeNoException()
            return true
        }
    }

    override fun start() = synchronized(lock) {
        if (job?.isActive == true) return
        mutableState.value = LinkState.Connecting
        job = scope.launch(Dispatchers.IO) {
            // The callback is shared, so an old session must finish unregistering it first.
            sessions.withLock { stayConnected() }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun stop() = synchronized(lock) {
        job?.cancel()
        mutableSamples.resetReplayCache()
        mutableState.value = LinkState.Idle
    }

    private suspend fun stayConnected() {
        var backoffMs = MIN_BACKOFF_MS
        while (true) {
            lastSampleMs = 0
            try {
                runSession()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Bike link lost: $e")
            }
            val hadData = lastSampleMs != 0L
            if (hadData) backoffMs = MIN_BACKOFF_MS
            // Failed then holds through later attempts, so the UI does not flicker between the two.
            publish(if (hadData) LinkState.Connecting else LinkState.Failed)
            delay(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
        }
    }

    /** Runs one bind-to-unbind cycle. Always ends by throwing. */
    private suspend fun runSession() {
        val connected = CompletableDeferred<IBinder>()
        val lost = CompletableDeferred<String>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                connected.complete(service)
            }
            override fun onServiceDisconnected(name: ComponentName) = end("service disconnected")
            override fun onBindingDied(name: ComponentName) = end("binding died")
            override fun onNullBinding(name: ComponentName) = end("service returned no binder")

            private fun end(reason: String) {
                lost.complete(reason)
                connected.completeExceptionally(IOException(reason))
            }
        }
        try {
            val intent = Intent(SERVICE_DESCRIPTOR).setComponent(ComponentName(SERVICE_PACKAGE, SERVICE_CLASS))
            if (!context.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
                throw IOException("sensor service unavailable")
            }
            val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { connected.await() }
                ?: throw IOException("sensor service did not connect")
            try {
                register(service)
                watch(service, lost)
            } finally {
                unregister(service)
            }
        } finally {
            // A refused bind still has to be released, but may never have been recorded.
            try {
                context.unbindService(connection)
            } catch (e: IllegalArgumentException) {
                Log.d(TAG, "Nothing to unbind")
            }
        }
    }

    private suspend fun watch(service: IBinder, lost: CompletableDeferred<String>) {
        val startedMs = SystemClock.elapsedRealtime()
        var registeredMs = startedMs
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val lastActivityMs = maxOf(lastSampleMs, startedMs)
            if (now - lastActivityMs >= STALE_AFTER_MS) {
                publish(LinkState.Stale)
            } else if (lastSampleMs != 0L) {
                publish(LinkState.Connected)
            }
            if (now - maxOf(lastActivityMs, registeredMs) >= STALE_AFTER_MS + REREGISTER_AFTER_MS) {
                Log.w(TAG, "No bike data, registering again")
                unregister(service)
                register(service)
                registeredMs = now
            }
            withTimeoutOrNull(WATCH_INTERVAL_MS) { lost.await() }?.let { throw IOException(it) }
        }
    }

    private suspend fun publish(next: LinkState) {
        val self = currentCoroutineContext().job
        synchronized(lock) { if (self.isActive) mutableState.value = next }
    }

    /** Runs on a binder thread. Reads only the leading fields of the service's BikeData parcel. */
    private fun onBikeData(data: Parcel) {
        if (job?.isActive != true) return
        val rpm = data.readLong()
        val centiwatts = data.readLong()
        data.readLong() // stepper position
        data.readLong() // load cell
        val resistance = data.readInt()
        val now = SystemClock.elapsedRealtime()
        val sample = synchronized(decoder) { decoder.decode(now, rpm, centiwatts, resistance) }
        lastSampleMs = now
        mutableSamples.tryEmit(sample)
    }

    private fun register(service: IBinder) {
        synchronized(decoder) { decoder.reset() }
        send(service, REGISTER)
    }

    private fun unregister(service: IBinder) {
        try {
            send(service, UNREGISTER)
        } catch (e: Exception) {
            Log.d(TAG, "Unregister failed: $e")
        }
    }

    private fun send(service: IBinder, code: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeStrongBinder(callback)
            data.writeString(CLIENT_NAME)
            if (!service.transact(code, data, reply, 0)) throw IOException("transaction $code not supported")
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private companion object {
        const val TAG = "PelotonV1Source"
        const val CLIENT_NAME = "PeloDash"

        const val SERVICE_PACKAGE = "com.onepeloton.affernetservice"
        const val SERVICE_CLASS = "$SERVICE_PACKAGE.AffernetService"
        const val SERVICE_DESCRIPTOR = "$SERVICE_PACKAGE.IV1Interface"
        const val CALLBACK_DESCRIPTOR = "$SERVICE_PACKAGE.IV1Callback"

        const val REGISTER = 1
        const val UNREGISTER = 2

        const val ON_SENSOR_DATA = 1
        const val ON_SENSOR_ERROR = 2
        const val ON_CALIBRATION_STATUS = 3

        const val BIND_TIMEOUT_MS = 10_000L
        const val WATCH_INTERVAL_MS = 500L
        const val STALE_AFTER_MS = 5_000L
        const val REREGISTER_AFTER_MS = 15_000L
        const val MIN_BACKOFF_MS = 1_000L
        const val MAX_BACKOFF_MS = 30_000L
    }
}
