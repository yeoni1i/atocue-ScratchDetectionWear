package com.example.scratchdetecter.detection

import java.util.UUID
import kotlin.math.roundToInt

data class ScratchDetectionPolicy(
    val openThreshold: Float,
    val closeThreshold: Float,
    val openConsecutiveWindows: Int,
    val closeConsecutiveWindows: Int,
    val minimumEventDurationMs: Long,
    val windowDurationMs: Long
) {
    init {
        require(openThreshold in 0f..1f)
        require(closeThreshold in 0f..openThreshold)
        require(openConsecutiveWindows > 0)
        require(closeConsecutiveWindows > 0)
        require(minimumEventDurationMs > 0)
        require(windowDurationMs > 0)
    }
}

data class ScratchEvent(
    val clientEventId: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val durationMs: Long,
    val intensity: Int,
    val confidence: Float,
    val windowCount: Int
)

sealed interface DetectionUpdate {
    data class Idle(val probability: Float) : DetectionUpdate
    data class Candidate(val probability: Float, val consecutiveWindows: Int) : DetectionUpdate
    data class Started(val clientEventId: String, val probability: Float) : DetectionUpdate
    data class Ongoing(val clientEventId: String, val probability: Float) : DetectionUpdate
    data class Completed(val event: ScratchEvent) : DetectionUpdate
}

/**
 * 단일 윈도우가 아니라 연속된 확률 흐름으로 긁음 이벤트를 확정한다.
 * Android API에 의존하지 않아 JVM 단위 테스트로 정책을 검증할 수 있다.
 */
class ScratchEventDetector(
    private val policy: ScratchDetectionPolicy,
    private val idFactory: () -> String = { UUID.randomUUID().toString() }
) {
    private enum class State { IDLE, CANDIDATE, ACTIVE }

    private var state = State.IDLE
    private var candidateStartMs = 0L
    private var consecutiveOpen = 0
    private var consecutiveClose = 0
    private var closeStartedMs: Long? = null
    private var eventId = ""
    private var eventStartMs = 0L
    private var probabilitySum = 0f
    private var maxProbability = 0f
    private var windowCount = 0

    fun update(probability: Float, windowEndTimeMs: Long): DetectionUpdate {
        require(probability in 0f..1f)

        return when (state) {
            State.IDLE -> handleIdle(probability, windowEndTimeMs)
            State.CANDIDATE -> handleCandidate(probability, windowEndTimeMs)
            State.ACTIVE -> handleActive(probability, windowEndTimeMs)
        }
    }

    fun reset() {
        state = State.IDLE
        clearCandidate()
        clearActive()
    }

    private fun handleIdle(probability: Float, now: Long): DetectionUpdate {
        if (probability < policy.openThreshold) {
            return DetectionUpdate.Idle(probability)
        }

        state = State.CANDIDATE
        candidateStartMs = now - policy.windowDurationMs
        consecutiveOpen = 1
        return maybeStart(probability, now)
    }

    private fun handleCandidate(probability: Float, now: Long): DetectionUpdate {
        // 이벤트를 열 때는 반드시 open threshold를 연속으로 넘어야 한다.
        // 두 threshold 사잇값은 이미 열린 이벤트를 유지할 때만 사용한다.
        if (probability < policy.openThreshold) {
            state = State.IDLE
            clearCandidate()
            return DetectionUpdate.Idle(probability)
        }

        consecutiveOpen += 1
        return maybeStart(probability, now)
    }

    private fun maybeStart(probability: Float, now: Long): DetectionUpdate {
        val longEnough = now - candidateStartMs >= policy.minimumEventDurationMs
        if (consecutiveOpen < policy.openConsecutiveWindows || !longEnough) {
            return DetectionUpdate.Candidate(probability, consecutiveOpen)
        }

        state = State.ACTIVE
        eventId = idFactory()
        eventStartMs = candidateStartMs
        windowCount = consecutiveOpen
        probabilitySum = probability
        maxProbability = probability
        clearCandidate()
        return DetectionUpdate.Started(eventId, probability)
    }

    private fun handleActive(probability: Float, now: Long): DetectionUpdate {
        windowCount += 1
        probabilitySum += probability
        maxProbability = maxOf(maxProbability, probability)

        if (probability < policy.closeThreshold) {
            if (consecutiveClose == 0) {
                closeStartedMs = now - policy.windowDurationMs
            }
            consecutiveClose += 1
        } else {
            consecutiveClose = 0
            closeStartedMs = null
        }

        if (consecutiveClose < policy.closeConsecutiveWindows) {
            return DetectionUpdate.Ongoing(eventId, probability)
        }

        val endMs = maxOf(eventStartMs, closeStartedMs ?: now)
        val averageProbability = (probabilitySum / windowCount).coerceIn(0f, 1f)
        val event = ScratchEvent(
            clientEventId = eventId,
            startTimeMs = eventStartMs,
            endTimeMs = endMs,
            durationMs = endMs - eventStartMs,
            intensity = probabilityToIntensity(maxProbability),
            confidence = averageProbability,
            windowCount = windowCount - consecutiveClose
        )
        reset()
        return DetectionUpdate.Completed(event)
    }

    private fun probabilityToIntensity(probability: Float): Int =
        (probability.coerceIn(0f, 1f) * 4f + 1f).roundToInt().coerceIn(1, 5)

    private fun clearCandidate() {
        candidateStartMs = 0L
        consecutiveOpen = 0
    }

    private fun clearActive() {
        consecutiveClose = 0
        closeStartedMs = null
        eventId = ""
        eventStartMs = 0L
        probabilitySum = 0f
        maxProbability = 0f
        windowCount = 0
    }
}
