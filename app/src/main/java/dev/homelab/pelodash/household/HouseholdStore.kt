package dev.homelab.pelodash.household

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.content.edit
import androidx.core.database.getFloatOrNull
import androidx.core.database.getLongOrNull
import androidx.core.database.getStringOrNull
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Riders and their saved rides. All database work runs on one background thread. */
@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdStore(context: Context, scope: CoroutineScope) : RideSink {
    private val db = Db(context)
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val prefs = context.getSharedPreferences("household", Context.MODE_PRIVATE)

    private val mutableRiders = MutableStateFlow<List<Rider>>(emptyList())
    private val mutableRides = MutableStateFlow<List<RideRecord>>(emptyList())
    private val mutableLoaded = MutableStateFlow(false)
    private val mutableActiveId = MutableStateFlow(prefs.getLong(ACTIVE, 0).takeIf { it != 0L })

    val riders: StateFlow<List<Rider>> = mutableRiders.asStateFlow()
    /** Newest first. */
    val rides: StateFlow<List<RideRecord>> = mutableRides.asStateFlow()
    /** Null means riding as a guest. */
    val activeRiderId: StateFlow<Long?> = mutableActiveId.asStateFlow()
    /** False until the first read, so callers can tell "no riders" from "not known yet". */
    val loaded: StateFlow<Boolean> get() = mutableLoaded

    init {
        scope.launch(io) {
            reload()
            mutableLoaded.value = true
        }
    }

    fun setActiveRider(id: Long?) {
        prefs.edit { putLong(ACTIVE, id ?: 0) }
        mutableActiveId.value = id
    }

    /** Inserts when [Rider.id] is 0, otherwise updates. Returns the rider's id. */
    suspend fun saveRider(rider: Rider): Long = withContext(io) {
        val values = ContentValues().apply {
            put("name", rider.name.trim())
            put("color", rider.colorIndex)
            put("seat_height", rider.seatHeight.trim())
            put("seat_depth", rider.seatDepth.trim())
            put("bar_height", rider.handlebarHeight.trim())
            put("hr_address", rider.hrAddress)
            put("hr_name", rider.hrName)
        }
        val id = if (rider.id == 0L) {
            db.writableDatabase.insertOrThrow("rider", null, values)
        } else {
            db.writableDatabase.update("rider", values, "id=?", arrayOf(rider.id.toString()))
            rider.id
        }
        reload()
        id
    }

    /** Also deletes the rider's rides. */
    suspend fun deleteRider(id: Long) = withContext(io) {
        db.writableDatabase.transaction {
            delete("ride", "rider_id=?", arrayOf(id.toString()))
            delete("rider", "id=?", arrayOf(id.toString()))
        }
        if (mutableActiveId.value == id) setActiveRider(null)
        reload()
    }

    override suspend fun saveRide(ride: RideRecord): Long = withContext(io) {
        val values = ContentValues().apply {
            put("rider_id", ride.riderId)
            put("started_at", ride.startedAtMs)
            put("duration_ms", ride.durationMs)
            put("distance_mi", ride.distanceMi)
            put("output_kj", ride.outputKj)
            put("calories", ride.caloriesKcal)
            put("avg_power", ride.avgPowerW)
            put("max_power", ride.maxPowerW)
            put("avg_cadence", ride.avgCadenceRpm)
            put("avg_hr", ride.avgHeartRate)
            put("max_hr", ride.maxHeartRate)
        }
        val id = if (ride.id == 0L) {
            db.writableDatabase.insertOrThrow("ride", null, values)
        } else {
            db.writableDatabase.update("ride", values, "id=?", arrayOf(ride.id.toString()))
            ride.id
        }
        reload()
        id
    }

    /** Null puts the ride back among the unclaimed ones. */
    suspend fun assignRide(id: Long, riderId: Long?) = withContext(io) {
        db.writableDatabase.update("ride", ContentValues().apply { put("rider_id", riderId) }, "id=?", arrayOf(id.toString()))
        reload()
    }

    suspend fun deleteRide(id: Long) = withContext(io) {
        db.writableDatabase.delete("ride", "id=?", arrayOf(id.toString()))
        reload()
    }

    private fun reload() {
        mutableRiders.value = db.readableDatabase
            .rawQuery("SELECT * FROM rider ORDER BY name COLLATE NOCASE", null).readAll { it.toRider() }
        mutableRides.value = db.readableDatabase
            .rawQuery("SELECT * FROM ride ORDER BY started_at DESC", null).readAll { it.toRide() }
    }

    private fun <T> Cursor.readAll(read: (Cursor) -> T): List<T> =
        use { c -> buildList { while (c.moveToNext()) add(read(c)) } }

    private fun Cursor.col(name: String) = getColumnIndexOrThrow(name)

    private fun Cursor.toRider() = Rider(
        id = getLong(col("id")),
        name = getString(col("name")),
        colorIndex = getInt(col("color")),
        seatHeight = getString(col("seat_height")),
        seatDepth = getString(col("seat_depth")),
        handlebarHeight = getString(col("bar_height")),
        hrAddress = getStringOrNull(col("hr_address")),
        hrName = getStringOrNull(col("hr_name")),
    )

    private fun Cursor.toRide() = RideRecord(
        id = getLong(col("id")),
        riderId = getLongOrNull(col("rider_id")),
        startedAtMs = getLong(col("started_at")),
        durationMs = getLong(col("duration_ms")),
        distanceMi = getFloat(col("distance_mi")),
        outputKj = getFloat(col("output_kj")),
        caloriesKcal = getFloat(col("calories")),
        avgPowerW = getFloat(col("avg_power")),
        maxPowerW = getFloat(col("max_power")),
        avgCadenceRpm = getFloat(col("avg_cadence")),
        avgHeartRate = getFloatOrNull(col("avg_hr")),
        maxHeartRate = getFloatOrNull(col("max_hr")),
    )

    private class Db(context: Context) : SQLiteOpenHelper(context, "household.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE rider(
                    id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, color INTEGER NOT NULL,
                    seat_height TEXT NOT NULL, seat_depth TEXT NOT NULL, bar_height TEXT NOT NULL,
                    hr_address TEXT, hr_name TEXT)"""
            )
            db.execSQL(
                """CREATE TABLE ride(
                    id INTEGER PRIMARY KEY AUTOINCREMENT, rider_id INTEGER, started_at INTEGER NOT NULL,
                    duration_ms INTEGER NOT NULL, distance_mi REAL NOT NULL, output_kj REAL NOT NULL,
                    calories REAL NOT NULL, avg_power REAL NOT NULL, max_power REAL NOT NULL,
                    avg_cadence REAL NOT NULL, avg_hr REAL, max_hr REAL)"""
            )
            db.execSQL("CREATE INDEX ride_started ON ride(started_at)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val ACTIVE = "activeRider"
    }
}
