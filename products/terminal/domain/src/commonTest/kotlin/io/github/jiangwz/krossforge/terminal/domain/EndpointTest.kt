package io.github.jiangwz.krossforge.terminal.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EndpointTest {
    private fun endpoint(url: String) = Endpoint(name = "开发服务", url = url)

    @Test
    fun localHttpRequiresAnUnambiguousPrivateOrLoopbackAddress() {
        for (host in listOf("localhost", "127.2.3.4", "10.1.2.3", "172.31.0.1", "192.168.1.1", "169.254.1.1", "[::1]", "[fd12::a]", "[febf::abcd]")) {
            assertTrue(endpoint("http://$host:8080/health?ready=1").isLocalTarget, host)
        }
        for (host in listOf("localhost.example", "172.32.0.1", "100.64.0.1", "[2606:4700::1111]", "[fec0::1]")) {
            assertFailsWith<IllegalArgumentException>(host) { endpoint("http://$host/") }
            assertFalse(endpoint("https://$host/").isLocalTarget)
        }
    }

    @Test
    fun malformedHostsAndAmbiguousAuthoritiesAreRejected() {
        for (url in listOf("https://127.1", "https://0x7f000001", "https://0177.0.0.1", "https://256.0.0.1", "https://a@b", "https://a\\@b", "https://a:0", "https://a:65536", "https://[::1::1]", "https://[abcd]", "https://a/#fragment", "https://a/\n", "ftp://localhost")) {
            assertFailsWith<IllegalArgumentException>(url) { endpoint(url) }
        }
    }

    @Test
    fun settingsAndStableIdsAreValidatedOnCreateAndEdit() {
        val first = endpoint("https://example.test")
        assertNotEquals(first.id, endpoint(first.url).id)
        assertEquals(first.id, first.copy(name = "新名称").id)
        for (invalid in listOf("", "untrusted/slot", first.id.uppercase() + "x")) {
            assertFailsWith<IllegalArgumentException> { first.copy(id = invalid) }
        }
        assertFailsWith<IllegalArgumentException> { first.copy(name = " ") }
        assertFailsWith<IllegalArgumentException> { first.copy(intervalSeconds = 1) }
        assertFailsWith<IllegalArgumentException> { first.copy(timeoutMillis = 15_001) }
        assertFailsWith<IllegalArgumentException> { first.copy(slowMillis = 0) }
        assertFailsWith<IllegalArgumentException> { first.copy(slowMillis = first.timeoutMillis + 1) }
        assertEquals(60, first.copy(intervalSeconds = 60, timeoutMillis = 15_000).intervalSeconds)
        assertTrue(isValidTerminalToken("x".repeat(512)))
        for (invalid in listOf("", "x".repeat(513), "a\rb", "a b", "a\u0000b", "é")) assertFalse(isValidTerminalToken(invalid))
    }

    @Test
    fun summaryDistinguishesFailedUnknownAndSlowResponses() {
        val records = listOf(
            ProbeRecord(EndpointProbeStatus.Unreachable, 3, 10, null),
            ProbeRecord(EndpointProbeStatus.Degraded, 2, 20, 200),
            ProbeRecord(EndpointProbeStatus.Unknown, 1, 0, null),
        )
        val summary = ProbeSummary.from(records)
        assertEquals(0.5, summary.availability)
        assertEquals(20.0, summary.averageLatencyMillis)
        assertEquals(1, summary.consecutiveFailures)
        assertNull(ProbeSummary.from(emptyList()).availability)
        assertNull(ProbeSummary.from(emptyList()).averageLatencyMillis)
    }
}
