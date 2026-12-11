package com.argodrivequest

import org.json.JSONArray
import org.json.JSONObject

data class ValhallaTraceSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?
)

data class ValhallaTraceRequestConfig(
    val costing: String = "auto",
    val shapeMatch: String = "map_snap",
    val searchRadiusMeters: Int = 50,
    val breakageDistanceMeters: Int = 200
)

data class ValhallaMatchedEdge(
    val identity: RoadSegmentIdentity?,
    val roadClass: String?,
    val use: String?,
    val lengthKilometers: Double?,
    val beginShapeIndex: Int?,
    val endShapeIndex: Int?
)

data class ValhallaTraceResult(
    val osmChangeset: Long?,
    val edges: List<ValhallaMatchedEdge>,
    val quality: MatchedTraceQuality,
    val matchedShape: String?
)

/**
 * Builds and parses Valhalla /trace_attributes payloads.
 *
 * This class does not perform HTTP requests. The caller must use a configured,
 * rate-limited endpoint and must not send traces without explicit user consent.
 */
object ValhallaTraceAttributes {
    private const val MAX_POINTS_PER_REQUEST = 1_000

    private val requestedAttributes = JSONArray().apply {
        put("edge.way_id")
        put("edge.begin_osm_node_id")
        put("edge.end_osm_node_id")
        put("edge.begin_shape_index")
        put("edge.end_shape_index")
        put("edge.road_class")
        put("edge.use")
        put("edge.travel_mode")
        put("edge.length")
        put("matched.point")
        put("matched.type")
        put("matched.begin_route_discontinuity")
        put("matched.end_route_discontinuity")
        put("matched.distance_from_trace_point")
        put("osm_changeset")
        put("shape")
    }

    fun buildRequest(
        samples: List<ValhallaTraceSample>,
        config: ValhallaTraceRequestConfig = ValhallaTraceRequestConfig()
    ): JSONObject {
        require(samples.size in 2..MAX_POINTS_PER_REQUEST) {
            "Valhalla request must contain 2..$MAX_POINTS_PER_REQUEST points"
        }
        require(config.costing == "auto") { "DriveQuest discovery only supports auto costing" }
        require(config.shapeMatch == "map_snap") { "GPS traces must use map_snap" }
        require(config.searchRadiusMeters in 5..200)
        require(config.breakageDistanceMeters in 30..2_000)
        samples.forEach {
            require(it.latitude.isFinite() && it.latitude in -90.0..90.0)
            require(it.longitude.isFinite() && it.longitude in -180.0..180.0)
            require(it.accuracyMeters == null || (it.accuracyMeters.isFinite() && it.accuracyMeters > 0f))
        }

        val shape = JSONArray()
        samples.forEach { sample ->
            shape.put(JSONObject().apply {
                put("lat", sample.latitude)
                put("lon", sample.longitude)
            })
        }
        val gpsAccuracy = samples.mapNotNull { it.accuracyMeters?.toDouble() }
            .sorted().let { values ->
                if (values.isEmpty()) 15.0 else values[values.size / 2].coerceIn(5.0, 100.0)
            }

        return JSONObject().apply {
            put("shape", shape)
            put("costing", config.costing)
            put("shape_match", config.shapeMatch)
            put("trace_options", JSONObject().apply {
                put("gps_accuracy", gpsAccuracy)
                put("search_radius", config.searchRadiusMeters)
                put("breakage_distance", config.breakageDistanceMeters)
            })
            put("filters", JSONObject().apply {
                put("action", "include")
                put("attributes", JSONArray(requestedAttributes.toString()))
            })
        }
    }

    fun parseResponse(response: JSONObject, inputPointCount: Int): ValhallaTraceResult {
        require(inputPointCount >= 2)
        val edgeArray = response.optJSONArray("edges")
            ?: throw IllegalArgumentException("Valhalla response has no edges array")
        val matchedArray = response.optJSONArray("matched_points")
            ?: throw IllegalArgumentException("Valhalla response has no matched_points array")

        var matchedCount = 0
        var offsetTotal = 0.0
        var maxOffset = 0.0
        var offsetCount = 0
        var discontinuities = 0

        for (index in 0 until matchedArray.length()) {
            val point = matchedArray.optJSONObject(index) ?: continue
            when (point.optString("type")) {
                "matched" -> matchedCount++
                // Interpolated points are not independent GPS evidence.
            }
            if (point.optBoolean("begin_route_discontinuity") ||
                point.optBoolean("end_route_discontinuity")
            ) discontinuities++

            if (point.optString("type") == "matched" && point.has("distance_from_trace_point")) {
                val offset = point.optDouble("distance_from_trace_point", Double.NaN)
                if (offset.isFinite() && offset >= 0.0) {
                    offsetTotal += offset
                    maxOffset = maxOf(maxOffset, offset)
                    offsetCount++
                }
            }
        }

        val edges = mutableListOf<ValhallaMatchedEdge>()
        var allEdgesDriveable = edgeArray.length() > 0
        for (index in 0 until edgeArray.length()) {
            val edge = edgeArray.optJSONObject(index)
            if (edge == null) {
                allEdgesDriveable = false
                continue
            }
            val travelMode = edge.optString("travel_mode", "")
            val use = edge.optString("use", "")
            if (travelMode != "drive" || use !in DRIVEABLE_USES) allEdgesDriveable = false

            val wayId = edge.optLong("way_id", -1L)
            val beginNodeId = edge.optLong("node_id", -1L)
            val endNodeId = edge.optJSONObject("end_node")?.optLong("node_id", -1L) ?: -1L
            val identity = if (wayId > 0 && beginNodeId > 0 && endNodeId > 0 &&
                beginNodeId != endNodeId
            ) {
                RoadSegmentIdentity.fromOsm(wayId, beginNodeId, endNodeId)
            } else null

            if (identity == null) allEdgesDriveable = false
            edges += ValhallaMatchedEdge(
                identity = identity,
                roadClass = edge.optString("road_class").takeIf { it.isNotBlank() },
                use = use.takeIf { it.isNotBlank() },
                lengthKilometers = edge.optDouble("length", Double.NaN).takeIf { it.isFinite() && it >= 0.0 },
                beginShapeIndex = edge.optInt("begin_shape_index", -1).takeIf { it >= 0 },
                endShapeIndex = edge.optInt("end_shape_index", -1).takeIf { it >= 0 }
            )
        }

        val meanOffset = if (offsetCount == matchedCount && offsetCount > 0) {
            offsetTotal / offsetCount
        } else Double.NaN

        return ValhallaTraceResult(
            osmChangeset = response.optLong("osm_changeset", -1L).takeIf { it >= 0L },
            edges = edges,
            quality = MatchedTraceQuality(
                inputPointCount = inputPointCount,
                matchedPointCount = if (matchedArray.length() == inputPointCount) matchedCount else -1,
                meanOffsetMeters = meanOffset,
                maxOffsetMeters = if (offsetCount == matchedCount && offsetCount > 0) maxOffset else Double.NaN,
                discontinuityCount = discontinuities,
                allEdgesDriveable = allEdgesDriveable
            ),
            matchedShape = response.optString("shape").takeIf { it.isNotBlank() }
        )
    }

    private val DRIVEABLE_USES = setOf(
        "road", "ramp", "turn_channel", "driveway", "alley",
        "parking_aisle", "emergency_access", "drive_through", "culdesac"
    )
}
