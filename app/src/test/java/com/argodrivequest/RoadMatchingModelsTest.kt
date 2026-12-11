package com.argodrivequest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadMatchingModelsTest {
    @Test
    fun segmentIdentityIsDirectionIndependent() {
        val forward = RoadSegmentIdentity.fromOsm(123L, 900L, 100L)
        val reverse = RoadSegmentIdentity.fromOsm(123L, 100L, 900L)

        assertEquals(forward, reverse)
        assertEquals("osm:123:100:900", forward.key)
    }

    @Test
    fun segmentIdentityRejectsInvalidOsmIds() {
        assertTrue(runCatching { RoadSegmentIdentity.fromOsm(0L, 1L, 2L) }.isFailure)
        assertTrue(runCatching { RoadSegmentIdentity.fromOsm(1L, 2L, 2L) }.isFailure)
    }

    @Test
    fun acceptsTraceWithSufficientEvidence() {
        val quality = MatchedTraceQuality(
            inputPointCount = 20,
            matchedPointCount = 19,
            meanOffsetMeters = 8.5,
            maxOffsetMeters = 24.0,
            discontinuityCount = 0,
            allEdgesDriveable = true
        )
        assertEquals(RoadMatchDecision.Accepted, RoadMatchQualityGate.evaluate(quality))
    }

    @Test
    fun rejectsTraceWithLowMatchedRatio() {
        val quality = MatchedTraceQuality(20, 10, 5.0, 10.0, 0, true)
        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.LOW_MATCHED_RATIO),
            RoadMatchQualityGate.evaluate(quality)
        )
    }

    @Test
    fun rejectsTraceWithLargeOffset() {
        val quality = MatchedTraceQuality(20, 20, 12.0, 75.0, 0, true)
        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.SINGLE_OFFSET_TOO_HIGH),
            RoadMatchQualityGate.evaluate(quality)
        )
    }

    @Test
    fun rejectsTraceWithDiscontinuityOrNonDrivingEdges() {
        val discontinuous = MatchedTraceQuality(20, 20, 8.0, 20.0, 1, true)
        val nonDriving = MatchedTraceQuality(20, 20, 8.0, 20.0, 0, false)

        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.TRACE_DISCONTINUITY),
            RoadMatchQualityGate.evaluate(discontinuous)
        )
        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.NON_DRIVEABLE_EDGE),
            RoadMatchQualityGate.evaluate(nonDriving)
        )
    }

    @Test
    fun rejectsInvalidQualityValues() {
        val quality = MatchedTraceQuality(20, 21, Double.NaN, 10.0, 0, true)
        assertEquals(
            RoadMatchDecision.Rejected(RoadMatchRejection.INVALID_QUALITY_DATA),
            RoadMatchQualityGate.evaluate(quality)
        )
    }
}
