package com.argodrivequest

/**
 * Stable-enough, direction-independent identity for a mapped OSM road segment.
 *
 * Valhalla's internal edge.id is deliberately not used: it belongs to a particular
 * routing graph build. Keep the OSM data version alongside this key for audit/re-match.
 */
data class RoadSegmentIdentity(
    val wayId: Long,
    val firstNodeId: Long,
    val secondNodeId: Long
) {
    val key: String
        get() = "osm:$wayId:$firstNodeId:$secondNodeId"

    companion object {
        fun fromOsm(wayId: Long, beginNodeId: Long, endNodeId: Long): RoadSegmentIdentity {
            require(wayId > 0L) { "OSM way id must be positive" }
            require(beginNodeId > 0L && endNodeId > 0L) { "OSM node ids must be positive" }
            require(beginNodeId != endNodeId) { "A segment must connect two different nodes" }
            return RoadSegmentIdentity(
                wayId = wayId,
                firstNodeId = minOf(beginNodeId, endNodeId),
                secondNodeId = maxOf(beginNodeId, endNodeId)
            )
        }
    }
}

/**
 * Quality summary derived from Valhalla trace_attributes matched_points and edges.
 * The service does not provide one universally meaningful confidence score, so
 * acceptance is based on explicit, auditable evidence rather than a guessed score.
 */
data class MatchedTraceQuality(
    val inputPointCount: Int,
    val matchedPointCount: Int,
    val meanOffsetMeters: Double,
    val maxOffsetMeters: Double,
    val discontinuityCount: Int,
    val allEdgesDriveable: Boolean
)

data class RoadMatchPolicy(
    val minimumInputPoints: Int = 5,
    val minimumMatchedRatio: Double = 0.75,
    val maximumMeanOffsetMeters: Double = 25.0,
    val maximumSingleOffsetMeters: Double = 60.0,
    val maximumDiscontinuities: Int = 0
) {
    init {
        require(minimumInputPoints >= 2)
        require(minimumMatchedRatio in 0.0..1.0)
        require(maximumMeanOffsetMeters >= 0.0)
        require(maximumSingleOffsetMeters >= maximumMeanOffsetMeters)
        require(maximumDiscontinuities >= 0)
    }
}

enum class RoadMatchRejection {
    TOO_FEW_INPUT_POINTS,
    LOW_MATCHED_RATIO,
    MEAN_OFFSET_TOO_HIGH,
    SINGLE_OFFSET_TOO_HIGH,
    TRACE_DISCONTINUITY,
    NON_DRIVEABLE_EDGE,
    INVALID_QUALITY_DATA
}

sealed interface RoadMatchDecision {
    data object Accepted : RoadMatchDecision
    data class Rejected(val reason: RoadMatchRejection) : RoadMatchDecision
}

/** Conservative gate before a matched trace can affect discovery progress. */
object RoadMatchQualityGate {
    fun evaluate(
        quality: MatchedTraceQuality,
        policy: RoadMatchPolicy = RoadMatchPolicy()
    ): RoadMatchDecision {
        if (quality.inputPointCount < policy.minimumInputPoints ||
            quality.matchedPointCount < 0 ||
            quality.matchedPointCount > quality.inputPointCount ||
            !quality.meanOffsetMeters.isFinite() ||
            !quality.maxOffsetMeters.isFinite() ||
            quality.meanOffsetMeters < 0.0 ||
            quality.maxOffsetMeters < 0.0 ||
            quality.discontinuityCount < 0
        ) return RoadMatchDecision.Rejected(RoadMatchRejection.INVALID_QUALITY_DATA)

        if (quality.matchedPointCount.toDouble() / quality.inputPointCount < policy.minimumMatchedRatio) {
            return RoadMatchDecision.Rejected(RoadMatchRejection.LOW_MATCHED_RATIO)
        }
        if (quality.meanOffsetMeters > policy.maximumMeanOffsetMeters) {
            return RoadMatchDecision.Rejected(RoadMatchRejection.MEAN_OFFSET_TOO_HIGH)
        }
        if (quality.maxOffsetMeters > policy.maximumSingleOffsetMeters) {
            return RoadMatchDecision.Rejected(RoadMatchRejection.SINGLE_OFFSET_TOO_HIGH)
        }
        if (quality.discontinuityCount > policy.maximumDiscontinuities) {
            return RoadMatchDecision.Rejected(RoadMatchRejection.TRACE_DISCONTINUITY)
        }
        if (!quality.allEdgesDriveable) {
            return RoadMatchDecision.Rejected(RoadMatchRejection.NON_DRIVEABLE_EDGE)
        }
        return RoadMatchDecision.Accepted
    }
}
