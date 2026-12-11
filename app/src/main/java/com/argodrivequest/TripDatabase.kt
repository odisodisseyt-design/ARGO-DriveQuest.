package com.argodrivequest

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Small local-first trip store. Raw GPS samples are retained with accuracy metadata;
 * they are not treated as proof that a road segment has been discovered.
 */
class TripDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE trips (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at INTEGER NOT NULL,
                ended_at INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE track_points (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                trip_id INTEGER NOT NULL,
                recorded_at INTEGER NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                accuracy_m REAL,
                speed_mps REAL,
                bearing_deg REAL,
                provider TEXT,
                FOREIGN KEY(trip_id) REFERENCES trips(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_track_points_trip_time ON track_points(trip_id, recorded_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun startTrip(now: Long = System.currentTimeMillis()): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Recover from a previous process death by closing an orphaned active trip.
            db.execSQL("UPDATE trips SET ended_at = ? WHERE ended_at IS NULL", arrayOf(now))
            val values = ContentValues().apply { put("started_at", now) }
            val id = db.insertOrThrow("trips", null, values)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun activeTripId(): Long? {
        readableDatabase.rawQuery(
            "SELECT id FROM trips WHERE ended_at IS NULL ORDER BY id DESC LIMIT 1",
            null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else null
        }
    }

    fun insertPoint(
        tripId: Long,
        timestamp: Long,
        latitude: Double,
        longitude: Double,
        accuracy: Float?,
        speed: Float?,
        bearing: Float?,
        provider: String?
    ) {
        val values = ContentValues().apply {
            put("trip_id", tripId)
            put("recorded_at", timestamp)
            put("latitude", latitude)
            put("longitude", longitude)
            if (accuracy != null) put("accuracy_m", accuracy)
            if (speed != null) put("speed_mps", speed)
            if (bearing != null) put("bearing_deg", bearing)
            put("provider", provider)
        }
        writableDatabase.insertOrThrow("track_points", null, values)
    }

    fun finishTrip(tripId: Long, now: Long = System.currentTimeMillis()) {
        val values = ContentValues().apply { put("ended_at", now) }
        writableDatabase.update("trips", values, "id = ? AND ended_at IS NULL", arrayOf(tripId.toString()))
    }

    fun getTrackPoints(tripId: Long): List<TripPoint> {
        val points = mutableListOf<TripPoint>()
        readableDatabase.rawQuery("SELECT recorded_at, latitude, longitude, accuracy_m FROM track_points WHERE trip_id = ? ORDER BY recorded_at ASC, id ASC", arrayOf(tripId.toString())).use { cursor ->
            while (cursor.moveToNext()) points += TripPoint(cursor.getLong(0), cursor.getDouble(1), cursor.getDouble(2), if (cursor.isNull(3)) null else cursor.getFloat(3))
        }
        return points
    }

    fun getTripSummaries(): List<TripSummary> {
        val trips = mutableListOf<Triple<Long, Long, Long?>>()
        readableDatabase.rawQuery("SELECT id, started_at, ended_at FROM trips ORDER BY started_at DESC", null).use { cursor ->
            while (cursor.moveToNext()) trips += Triple(cursor.getLong(0), cursor.getLong(1), if (cursor.isNull(2)) null else cursor.getLong(2))
        }
        return trips.map { (id, startedAt, endedAt) ->
            val points = getTrackPoints(id)
            TripSummary(id, startedAt, endedAt, points.size, TripStatsCalculator.calculate(points).distanceMeters)
        }
    }

    override fun close() {
        super.close()
    }

    companion object {
        private const val DATABASE_NAME = "drivequest_trips.db"
        private const val DATABASE_VERSION = 1
    }
}
