package com.argodrivequest

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class TripPoint(val recordedAt: Long, val latitude: Double, val longitude: Double, val accuracyMeters: Float?)
data class TripSummary(val id: Long, val startedAt: Long, val endedAt: Long?, val pointCount: Int, val distanceMeters: Double)
data class TripStats(val acceptedPoints: List<TripPoint>, val distanceMeters: Double)

/** Display/statistics filtering only; never use this as proof of road traversal. */
object TripStatsCalculator {
    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val MAX_REASONABLE_SPEED_MPS = 70.0
    private const val MAX_ACCURACY_METERS = 50f

    fun calculate(samples: List<TripPoint>): TripStats {
        val ordered = samples.filter { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 && (it.accuracyMeters == null || it.accuracyMeters <= MAX_ACCURACY_METERS) }.sortedBy { it.recordedAt }
        val accepted = mutableListOf<TripPoint>()
        var distance = 0.0
        for (point in ordered) {
            val previous = accepted.lastOrNull()
            if (previous != null) {
                val elapsed = (point.recordedAt - previous.recordedAt) / 1000.0
                if (elapsed <= 0.0) continue
                val segment = distanceMeters(previous, point)
                if (segment > elapsed * MAX_REASONABLE_SPEED_MPS + 50.0) continue
                val noiseFloor = maxOf(3.0, ((previous.accuracyMeters ?: 10f) + (point.accuracyMeters ?: 10f)) * 0.25)
                if (segment > noiseFloor) distance += segment
            }
            accepted += point
        }
        return TripStats(accepted, distance)
    }

    private fun distanceMeters(a: TripPoint, b: TripPoint): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2.0 * EARTH_RADIUS_METERS * atan2(sqrt(h), sqrt(1.0 - h))
    }
}