package io.github.jiangwz.krossforge.workbench.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResponseTimelineTest {
    @Test
    fun headersAndFirstTextHaveSeparateDeadlines() {
        val run = ResponseTimeline(true)
        assertTrue(run.active(34_999))
        run.headers(35_000, 200)
        assertEquals(80_000L, run.deadlineMs)
        run.metadata(79_999, null, TokenUsage(total = 0), false, false)
        assertFalse(run.text(80_000))
        assertEquals(Outcome.FirstTextTimeout, run.result?.outcome)
        assertNull(run.result?.firstTextMs)
        assertEquals(0L, run.result?.usage?.total)
        assertNull(run.deadlineMs)
    }

    @Test
    fun expiryWinsAtTheBoundaryAndLateEventsDoNothing() {
        val run = ResponseTimeline(true)
        run.headers(45_000, 200)
        run.terminate(45_001, Outcome.Stopped)
        run.complete(46_000)
        assertEquals(Outcome.HeadersTimeout, run.result?.outcome)
        assertNull(run.result?.status)
        assertNull(run.result?.headersMs)
    }

    @Test
    fun idleAndTailOnlyAdvanceOnMeaningfulChanges() {
        val run = ResponseTimeline(true)
        run.headers(0, 200)
        run.text(1)
        run.text(45_000)
        assertEquals(90_000L, run.deadlineMs)
        run.metadata(89_999, FinishReason.Stop, null, false, false)
        run.metadata(92_000, FinishReason.Stop, TokenUsage(total = 12), false, false)
        assertEquals(99_999L, run.deadlineMs)
        run.complete(99_999)
        assertEquals(Outcome.TailTimeout, run.result?.outcome)
        assertEquals(12L, run.result?.usage?.total)
        assertEquals(1L, run.result?.firstTextMs)
    }

    @Test
    fun totalTimeoutWinsWhenBothDeadlinesExpireTogether() {
        val run = ResponseTimeline(true)
        run.headers(30_000, 200)
        for (now in listOf(60_000L, 100_000L, 135_000L)) assertTrue(run.text(now))
        assertTrue(run.active(179_999))
        assertFalse(run.active(180_000))
        assertEquals(Outcome.TotalTimeout, run.result?.outcome)
    }

    @Test
    fun slowNonStreamingHeadersUseTotalDeadline() {
        val run = ResponseTimeline(false)
        run.headers(103_000, 200)
        assertEquals(180_000L, run.deadlineMs)
        run.text(103_001)
        run.metadata(103_001, FinishReason.Stop, TokenUsage(output = 1), false, false)
        run.complete(103_001)
        assertNull(run.result?.firstTextMs)
        assertEquals(Outcome.Completed, run.result?.outcome)
    }

    @Test
    fun missingUsageIsNotZeroAndModelOrTargetChangesPreventTokenDiffs() {
        val a = Diagnostics(Outcome.Completed, ResponseStage.Tail, 200, 8, 10, 20, FinishReason.Stop, TokenUsage(1, 0), true)
        val b = a.copy(usage = TokenUsage(0, 3, 3), totalMs = 19)
        val target = TargetVersion("A", 1, "model")
        assertEquals(MetricDifference(0, 0, -1, -1, 3, null), compareMetrics(a, b, target, target))
        for (other in listOf(null, target.copy(providerId = "B"), target.copy(version = 2), target.copy(model = "other"))) {
            assertEquals(MetricDifference(0, 0, -1, null, null, null), compareMetrics(a, b, target, other))
        }
        assertNull(compareMetrics(a, b, null, null).inputTokens)
    }
}
