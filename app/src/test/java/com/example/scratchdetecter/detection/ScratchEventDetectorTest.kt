package com.example.scratchdetecter.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScratchEventDetectorTest {
    private val policy = ScratchDetectionPolicy(
        openThreshold = 0.70f,
        closeThreshold = 0.45f,
        openConsecutiveWindows = 2,
        closeConsecutiveWindows = 3,
        minimumEventDurationMs = 2_000,
        windowDurationMs = 2_000
    )

    @Test
    fun singleSpikeDoesNotStartEvent() {
        val detector = ScratchEventDetector(policy) { "event-1" }

        assertTrue(detector.update(0.80f, 2_000) is DetectionUpdate.Candidate)
        assertTrue(detector.update(0.20f, 3_000) is DetectionUpdate.Idle)
    }

    @Test
    fun consecutiveHighWindowsStartAndLowWindowsCloseEvent() {
        val detector = ScratchEventDetector(policy) { "event-1" }

        detector.update(0.80f, 2_000)
        val started = detector.update(0.85f, 3_000)
        assertTrue(started is DetectionUpdate.Started)

        detector.update(0.75f, 4_000)
        detector.update(0.30f, 5_000)
        detector.update(0.20f, 6_000)
        val completed = detector.update(0.10f, 7_000)

        assertTrue(completed is DetectionUpdate.Completed)
        val event = (completed as DetectionUpdate.Completed).event
        assertEquals("event-1", event.clientEventId)
        assertEquals(0L, event.startTimeMs)
        assertEquals(3_000L, event.endTimeMs)
        assertEquals(3_000L, event.durationMs)
    }

    @Test
    fun probabilityBetweenThresholdsKeepsActiveEventOpen() {
        val detector = ScratchEventDetector(policy) { "event-1" }

        detector.update(0.80f, 2_000)
        detector.update(0.82f, 3_000)
        val ongoing = detector.update(0.55f, 4_000)

        assertTrue(ongoing is DetectionUpdate.Ongoing)
    }

    @Test
    fun middleProbabilityBreaksOpeningSequence() {
        val detector = ScratchEventDetector(policy) { "event-1" }

        detector.update(0.80f, 2_000)
        assertTrue(detector.update(0.55f, 3_000) is DetectionUpdate.Idle)
        assertTrue(detector.update(0.82f, 4_000) is DetectionUpdate.Candidate)
    }
}
