package com.argodrivequest

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ValhallaTraceAttributesTest {
    @Test
    fun buildsAutoMapSnapRequestWithRequiredEvidenceFields() {
        val request = ValhallaTraceAttributes.buildRequest(
            listOf(
                ValhallaTraceSample(55.75, 37.61, 8f),
                ValhallaTraceSample(55.751, 37.611, 12f)
            )
        )
        assertEquals("auto", request.getString("costing"))
        assertEquals("map_snap", request.getString("shape_match"))
        assertEquals(2, request.getJSONArray("shape").length())
        val filters = request.getJSONObject("filters").getJSONArray("attributes")
        assertTrue((0 until filters.length()).map { filters.getString(it) }.contains("edge.way_id"))
        assertTrue((0 until filters.length()).map { filters.getString(it) }.contains("edge.begin_osm_node_id"))
    }

    @Test
    fun rejectsInvalidCoordinatesAndOversizedTrace() {
        assertTrue(runCatching {
            ValhallaTraceAttributes.buildRequest(listOf(
                ValhallaTraceSample(91.0, 0.0, 5f),
                ValhallaTraceSample(0.0, 0.0, 5f)
            ))
        }.isFailure)
        assertTrue(runCatching {
            ValhallaTraceAttributes.buildRequest(
                (0..1_000).map { ValhallaTraceSample(50.0, 4.0, 5f) }
            )
        }.isFailure)
    }

    @Test
    fun parsesDriveableEdgesAndMatchedPointQuality() {
        val response = JSONObject().apply {
            put("osm_changeset", 1234)
            put("shape", "encoded")
            put("edges", JSONArray().put(JSONObject().apply {
                put("way_id", 77)
                put("node_id", 100)
                put("end_node", JSONObject().put("node_id", 101))
                put("travel_mode", "drive")
                put("use", "road")
                put("road_class", "residential")
                put("length", 0.12)
                put("begin_shape_index", 0)
                put("end_shape_index", 4)
            }))
            put("matched_points", JSONArray().apply {
                repeat(5) {
                    put(JSONObject().put("type", "matched").put("distance_from_trace_point", 5.0))
                }
            })
        }
        val result = ValhallaTraceAttributes.parseResponse(response, 5)
        assertEquals(1234L, result.osmChangeset)
        assertEquals("osm:77:100:101", result.edges.single().identity?.key)
        assertEquals(5, result.quality.matchedPointCount)
        assertEquals(5.0, result.quality.meanOffsetMeters, 0.001)
        assertTrue(result.quality.allEdgesDriveable)
        assertEquals(RoadMatchDecision.Accepted, RoadMatchQualityGate.evaluate(result.quality))
    }

    @Test
    fun rejectsWalkingEdgeAndMissingOsmNodeIdentity() {
        val response = JSONObject().apply {
            put("edges", JSONArray().put(JSONObject().apply {
                put("way_id", 77)
                put("travel_mode", "pedestrian")
                put("use", "footway")
            }))
            put("matched_points", JSONArray().apply {
                repeat(5) { put(JSONObject().put("type", "matched").put("distance_from_trace_point", 2.0)) }
            })
        }
        val result = ValhallaTraceAttributes.parseResponse(response, 5)
        assertFalse(result.quality.allEdgesDriveable)
        assertNull(result.edges.single().identity)
        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.NON_DRIVEABLE_EDGE),
            RoadMatchQualityGate.evaluate(result.quality)
        )
    }

    @Test
    fun rejectsDiscontinuousTraceAndMissingOffsets() {
        val response = JSONObject().apply {
            put("edges", JSONArray().put(JSONObject().apply {
                put("way_id", 77); put("node_id", 1)
                put("end_node", JSONObject().put("node_id", 2))
                put("travel_mode", "drive"); put("use", "road")
            }))
            put("matched_points", JSONArray().apply {
                repeat(5) {
                    put(JSONObject().put("type", "matched").put("distance_from_trace_point", 4.0))
                }
                put(2, JSONObject().put("type", "matched").put("distance_from_trace_point", 4.0)
                    .put("begin_route_discontinuity", true))
            })
        }
        val result = ValhallaTraceAttributes.parseResponse(response, 5)
        assertEquals(1, result.quality.discontinuityCount)
        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.TRACE_DISCONTINUITY),
            RoadMatchQualityGate.evaluate(result.quality)
        )
    }
}
