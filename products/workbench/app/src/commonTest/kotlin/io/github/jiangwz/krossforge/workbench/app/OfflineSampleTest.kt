package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.Difference
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OfflineSampleTest {
    @Test
    fun roleAndHeartbeatDoNotCountAsText() {
        val (a, b) = samples
        assertEquals("", a.outputAt(299))
        assertEquals("你", a.outputAt(300))
        assertEquals("你好", a.outputAt(420))
        assertEquals("", b.outputAt(199))
        assertEquals("你", b.outputAt(450))
        assertEquals(100L, a.metrics.headersMs)
        assertEquals(80L, b.metrics.headersMs)
        assertEquals(600L, a.metrics.totalMs)
        assertEquals(450L, b.metrics.totalMs)
        assertEquals(Outcome.Completed, a.metrics.outcome)
        assertEquals(Outcome.Interrupted, b.metrics.outcome)
        assertEquals(12L, a.metrics.usage.total)
        assertNull(b.metrics.usage.total)
    }

    @Test
    fun swappingPreservesUnknownUsageAndDoesNotRankInterruptedRuns() {
        val result = compareSamples(swapped = false)
        assertEquals(Difference.Different, result.model)
        assertEquals(Difference.Same, result.user)
        assertEquals(-100L, result.metrics.firstTextMs)
        assertNull(result.metrics.completionMs)
        assertNull(result.metrics.totalTokens)
        val swapped = compareSamples(swapped = true)
        assertEquals(100L, swapped.metrics.firstTextMs)
        assertEquals("你", swapped.a.output)
        assertEquals("你好", swapped.b.output)
        assertNull(swapped.metrics.completionMs)
        assertNull(swapped.metrics.totalTokens)
    }
}
