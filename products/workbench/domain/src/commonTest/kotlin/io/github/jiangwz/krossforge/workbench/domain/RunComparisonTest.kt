package io.github.jiangwz.krossforge.workbench.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RunComparisonTest {

    @Test
    fun signedZeroMatchesTheWireValue() {
        val a = snapshot("a", settings = ChatOptions(true, -0.0))
        val b = snapshot("b", settings = ChatOptions(true, 0.0))
        assertEquals(Difference.Same, RunComparison(a, b).temperature)
        assertEquals(0.0, a.summary.options.temperature)
    }

    @Test
    fun reuseRejectsIncompleteOriginals() {
        val draft = checkNotNull(snapshot("b").request)
        for (invalid in listOf(
            ChatRequest("a", target, "fixture", " ", options),
            ChatRequest("a", target.copy(endpoint = ""), "fixture", "user", options),
            ChatRequest("a", target.copy(endpoint = "https://EXAMPLE.com"), "fixture", "user", options),
        )) {
            val source = RunSnapshot(invalid, ChatResult.Attempt(result), "")
            assertNull(RequestReuse.prepare(source, draft))
        }
    }

    private val target = ChatTarget("s", 1, 1, 0, "https://example.com/A", false)
    private val options = ChatOptions(true)
    private val result = Diagnostics(
        Outcome.Completed, ResponseStage.Tail, 200, 3, 10, 50, FinishReason.Stop, TokenUsage(0, 3, 3), true,
    )

    private fun snapshot(
        id: String,
        service: ChatTarget = target,
        model: String = "fixture",
        settings: ChatOptions = options,
        system: String? = null,
        diagnostics: Diagnostics = result,
    ): RunSnapshot {
        val request = ChatRequest(id, service, model, "user", settings, system)
        return RunSnapshot(request, ChatResult.Attempt(diagnostics), id)
    }

    @Test
    fun swapPreservesOriginalsAndReversesOnlyComparableMetrics() {
        val a = snapshot("a")
        val b = snapshot(
            "b",
            target.copy(revision = 2),
            settings = ChatOptions(true, 0.0, 42, true),
            system = "system",
            diagnostics = result.copy(firstTextMs = 7, totalMs = 47, usage = TokenUsage(0, null, 5)),
        )
        val diff = RunComparison(a, b)
        assertSame(a, diff.a)
        assertEquals(Difference.Same, diff.endpoint)
        assertEquals(Difference.Same, diff.user)
        assertEquals(Difference.Different, diff.system)
        assertEquals(Difference.Different, diff.output)
        assertEquals(Difference.Different, diff.temperature)
        assertEquals(Difference.Different, diff.maxCompletionTokens)
        assertEquals(Difference.Different, diff.includeUsage)
        assertEquals(MetricDifference(0, -3, -3, 0, null, 2), diff.metrics)
        assertEquals(MetricDifference(0, 3, 3, 0, null, -2), RunComparison(b, a).metrics)
    }

    @Test
    fun summaryCannotRecoverTextOrAddressButPreservesUsage() {
        val a = snapshot("a")
        val summary = RunSnapshot(snapshot("b").summary)
        val diff = RunComparison(a, summary)
        assertEquals(Difference.Unavailable, diff.user)
        assertEquals(Difference.Unavailable, diff.system)
        assertEquals(Difference.Unavailable, diff.output)
        assertEquals(Difference.Unavailable, diff.endpoint)
        assertEquals(0L, diff.metrics.totalTokens)
        assertNull(RequestReuse.prepare(summary, checkNotNull(a.request)))
    }

    @Test
    fun otherTargetModelOrModeDoesNotInventComparableValues() {
        val a = snapshot("a")
        for (b in listOf(
            snapshot("b", target.copy(providerId = "other")),
            snapshot("b", target.copy(targetVersion = 2)),
            snapshot("b", target.copy(endpoint = "https://example.com/a")),
            snapshot("b", model = "other"),
        )) {
            assertNull(RunComparison(a, b).metrics.totalTokens)
            assertEquals(3L, b.summary.diagnostics.usage.total)
        }
        val b = snapshot("b", settings = ChatOptions(false), diagnostics = result.copy(outcome = Outcome.Interrupted))
        val diff = RunComparison(a, b)
        assertEquals(Difference.Different, diff.streaming)
        assertNull(diff.metrics.firstTextMs)
        assertNull(diff.metrics.completionMs)
    }

    @Test
    fun addressAuthenticationAndCredentialChangesRequireConfirmationEvenForSameService() {
        val original = snapshot("a")
        for (next in listOf(
            target.copy(endpoint = "https://new.example.com/A"),
            target.copy(endpoint = "https://example.com:8443/A"),
            target.copy(endpoint = "https://example.com/a"),
            target.copy(bearer = true),
            target.copy(credentialGeneration = 2),
        )) {
            val draft = checkNotNull(snapshot("b", next).request)
            assertTrue(checkNotNull(RequestReuse.prepare(original, draft)).requiresConfirmation)
        }
    }
}
