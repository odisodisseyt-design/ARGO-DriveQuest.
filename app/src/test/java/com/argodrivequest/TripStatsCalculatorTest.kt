package com.argodrivequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TripStatsCalculatorTest {
    @Test fun calculatesDistanceBetweenValidPoints() {
        val result = TripStatsCalculator.calculate(listOf(TripPoint(1000, 52.0, 4.0, 5f), TripPoint(11000, 52.001, 4.0, 5f)))
        assertEquals(2, result.acceptedPoints.size)
        assertTrue(result.distanceMeters in 110.0..112.5)
    }
    @Test fun ignoresPoorAccuracySamples() {
        val result = TripStatsCalculator.calculate(listOf(TripPoint(1000, 52.0, 4.0, 5f), TripPoint(6000, 52.001, 4.0, 80f), TripPoint(11000, 52.002, 4.0, 5f)))
        assertEquals(2, result.acceptedPoints.size)
        assertTrue(result.distanceMeters in 220.0..223.0)
    }
    @Test fun rejectsImpossibleJump() {
        val result = TripStatsCalculator.calculate(listOf(TripPoint(1000, 52.0, 4.0, 5f), TripPoint(2000, 52.1, 4.0, 5f), TripPoint(11000, 52.001, 4.0, 5f)))
        assertEquals(2, result.acceptedPoints.size)
        assertTrue(result.distanceMeters in 110.0..112.5)
    }
    @Test fun ignoresDuplicateTimestamps() {
        val result = TripStatsCalculator.calculate(listOf(TripPoint(1000, 52.0, 4.0, 5f), TripPoint(1000, 52.001, 4.0, 5f), TripPoint(11000, 52.001, 4.0, 5f)))
        assertEquals(2, result.acceptedPoints.size)
        assertEquals(0.0, result.distanceMeters, 0.01)
    }
}