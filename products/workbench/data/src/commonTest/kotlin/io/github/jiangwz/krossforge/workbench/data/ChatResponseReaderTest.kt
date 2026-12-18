package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.MetricDifference
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.TargetVersion
import io.github.jiangwz.krossforge.workbench.domain.compareMetrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val First = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"你\"}}]}\n\n"
private const val Last = "data:{\"usage\":{\"total_tokens\":12},\"choices\":[{\"finish_reason\":\"stop\",\"delta\":{\"content\":\"好\"}}]}\r\n\r\n"
private const val Done = "data:[DONE]\r\r"

private class Fixture(streaming: Boolean = true, private val bytewise: Boolean = false) {
    var now = 0L
    val text = StringBuilder()
    val reader = ChatResponseReader(streaming, { now }) { text.append(it) }
    val result get() = checkNotNull(reader.result)

    fun open(time: Long = 0) {
        now = time
        reader.headers(200, "text/event-stream; charset=utf-8")
    }

    fun send(input: String, time: Long = now) {
        now = time
        val bytes = input.encodeToByteArray()
        if (bytewise) bytes.forEach { reader.feed(byteArrayOf(it)) } else reader.feed(bytes)
    }
}

class ChatResponseReaderTest {

    @Test
    fun emptyOptionalFieldsDoNotOverrideTextAndInvalidTypesAreRejected() {
        val cases = listOf(
            """"refusal":"","tool_calls":[],"function_call":{}""" to Outcome.Completed,
            """"refusal":null,"tool_calls":null,"function_call":null""" to Outcome.Completed,
            """"refusal":false""" to Outcome.ProtocolError,
            """"tool_calls":{}""" to Outcome.ProtocolError,
            """"function_call":[]""" to Outcome.ProtocolError,
            """"function_call":{"name":"private"}""" to Outcome.UnsupportedTools,
        )
        for (stream in listOf(true, false)) {
            for ((fields, expected) in cases) {
                val f = Fixture(stream)
                val key = if (stream) "delta" else "message"
                val payload = """{"choices":[{"$key":{"content":"文本",$fields},"finish_reason":"stop"}]}"""
                if (stream) {
                    f.open()
                    f.send("data:$payload\n\n$Done")
                } else {
                    f.reader.headers(200, "application/json")
                    f.send(payload)
                    f.reader.eof()
                }
                assertEquals(expected, f.result.outcome, fields)
                if (expected == Outcome.Completed) assertEquals("文本", f.text.toString())
            }
        }
    }

    @Test
    fun reproduceComparisonWithInterruptedSecondResponse() {
        assertEquals(comparison(false), comparison(true))
    }

    private fun comparison(bytewise: Boolean): MetricDifference {
        val a = Fixture(bytewise = bytewise)
        a.open(100)
        a.send("data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n", 150)
        a.send(First, 300)
        a.send(Last, 420)
        assertNull(a.reader.result)
        a.send(Done, 600)
        assertEquals("你好", a.text.toString())
        assertEquals(Outcome.Completed, a.result.outcome)
        assertEquals(12L, a.result.usage.total)
        assertEquals(600L, a.result.totalMs)
        val b = Fixture(bytewise = bytewise)
        b.open(80)
        b.send(": 心跳\n\n", 100)
        b.send(First, 200)
        b.now = 450
        b.reader.eof()
        assertEquals("你", b.text.toString())
        assertEquals(Outcome.Interrupted, b.result.outcome)
        assertEquals(450L, b.result.totalMs)
        assertNull(b.result.usage.total)
        val target = TargetVersion("provider", 1, "model-a")
        val difference = compareMetrics(a.result, b.result, target, target.copy(model = "model-b"))
        assertEquals(MetricDifference(-20, -100, null, null, null, null), difference)
        return difference
    }

    @Test
    fun splitAtEveryByteIncludingBomChineseAndCrLf() {
        val prefix = "\uFEFF: 注释\r\nevent: ping\rdata: invalid\r\rdata: {\"choices\":[]}\n\n"
        val bytes = (prefix + First.replace("[{", "[\r\ndata: {") + Last + Done).encodeToByteArray()
        for (index in 0..bytes.size) {
            val f = Fixture()
            f.open()
            f.reader.feed(bytes, index)
            f.reader.feed(bytes.copyOfRange(index, bytes.size))
            assertEquals("你好", f.text.toString(), "切分位置 $index")
            assertEquals(Outcome.Completed, f.result.outcome)
        }
    }

    @Test
    fun tailRequiresCompleteMarkerAndRejectsLateContent() {
        val f = Fixture()
        f.open()
        f.send(Last + "data: [DONE]\n")
        f.reader.eof()
        assertEquals(Outcome.Interrupted, f.result.outcome)
        assertEquals(12L, f.result.usage.total)
        val late = Fixture()
        late.open()
        late.send(Last + First + Done)
        assertEquals(Outcome.ProtocolError, late.result.outcome)
        assertEquals("好", late.text.toString())
    }

    @Test
    fun cancellationFreezesTextAndTiming() {
        val f = Fixture()
        f.open()
        f.send(First, 12)
        f.now = 15
        f.reader.stop()
        f.send(Last + Done, 18)
        f.reader.networkFailure()
        assertEquals(Outcome.Stopped, f.result.outcome)
        assertEquals("你", f.text.toString())
        assertEquals(15L, f.result.totalMs)
        assertNull(f.result.usage.total)
    }

    @Test
    fun emptyTextAndUnknownReasonAreDistinct() {
        for ((reason, expected) in mapOf("stop" to Outcome.Empty, "length" to Outcome.Truncated, "other" to Outcome.ProtocolError)) {
            val f = Fixture()
            f.open()
            f.send("data:{\"choices\":[{\"delta\":{},\"finish_reason\":\"$reason\"}]}\n\n" + Done)
            assertEquals(expected, f.result.outcome)
            assertNull(f.result.firstTextMs)
        }
    }

    @Test
    fun opaqueAndHttpFailuresStayDistinct() {
        for (code in listOf(0, 600, 429)) {
            val f = Fixture()
            f.now = 18
            f.reader.headers(code, "application/json")
            f.send("private error", 19)
            assertEquals(if (code == 429) Outcome.HttpError else Outcome.NetworkError, f.result.outcome)
            assertEquals(if (code == 429) 18L else null, f.result.headersMs)
            assertEquals(code.takeIf { it == 429 }, f.result.status)
            assertFalse(f.result.toString().contains("private"))
        }
    }

    @Test
    fun errorHasPriorityAndNoReflectedMessageEscapes() {
        for (input in listOf("event:error\ndata: private\n\n", "data:{\"choices\":[],\"error\":{\"message\":\"private\"}}\n\n")) {
            val f = Fixture()
            f.open()
            f.send(First + input + Last)
            assertEquals(Outcome.StreamError, f.result.outcome)
            assertEquals("你", f.text.toString())
            assertFalse(f.result.toString().contains("private"))
        }
    }

    @Test
    fun invalidUtf8AndBrokenJsonPreserveEarlierText() {
        for (bytes in listOf(byteArrayOf(-61, 10, 10), "data: {\n\n".encodeToByteArray())) {
            val f = Fixture()
            f.open()
            f.send(First)
            f.reader.feed(bytes)
            assertEquals(Outcome.ProtocolError, f.result.outcome)
            assertEquals("你", f.text.toString())
        }
    }

    @Test
    fun eventLimitIncludesUnterminatedComment() {
        val f = Fixture()
        f.open()
        f.send(":" + "x".repeat(MaxEventBytes - 1))
        assertNull(f.reader.result)
        f.send("x")
        assertEquals(Outcome.SizeLimit, f.result.outcome)
    }

    @Test
    fun nonStreamingLimitBeforeJsonParsing() {
        val json = """{"choices":[{"message":{"content":"完成"},"finish_reason":"stop"}],"usage":{"total_tokens":0}}"""
        val bytes = json.encodeToByteArray()
        for (extra in -1..1) {
            val f = Fixture(false)
            f.reader.headers(200, "application/json; charset=utf-8")
            f.reader.feed(bytes)
            f.reader.feed(ByteArray(MaxResponseBytes - bytes.size + extra) { 32 })
            if (extra <= 0) {
                f.reader.eof()
                assertEquals(Outcome.Completed, f.result.outcome)
                assertEquals(0L, f.result.usage.total)
                assertNull(f.result.firstTextMs)
            } else {
                assertEquals(Outcome.SizeLimit, f.result.outcome)
                assertTrue(f.text.isEmpty())
            }
        }
    }

    @Test
    fun metadataOnlyFramesDoNotRefreshIdleOrTailDeadline() {
        val f = Fixture()
        f.open()
        f.send(First, 10)
        f.send(": ping\n\ndata: {\"choices\":[]}\n\n", 45_009)
        f.send(Last, 45_010)
        assertEquals(Outcome.IdleTimeout, f.result.outcome)
        assertEquals("你", f.text.toString())
        val tail = Fixture()
        tail.open()
        tail.send(Last, 60)
        tail.send("""data:{"choices":[],"usage":{"completion_tokens":0}}""" + "\n\n", 9_000)
        tail.send(Done, 10_060)
        assertEquals(Outcome.TailTimeout, tail.result.outcome)
        assertEquals(0L, tail.result.usage.output)
        assertEquals(12L, tail.result.usage.total)
    }

    @Test
    fun invalidFinishSequenceDoesNotComplete() {
        val f = Fixture()
        f.open()
        f.send(Last + """data:{"choices":[{"finish_reason":"length"}]}""" + "\n\n" + Done)
        assertEquals(Outcome.ProtocolError, f.result.outcome)
        val missing = Fixture()
        missing.open()
        missing.send(First + Done)
        assertEquals(Outcome.ProtocolError, missing.result.outcome)
    }

    @Test
    fun refusalAndToolsOverrideOrdinaryFinishWithoutLeakingPayload() {
        val cases = listOf(
            """{"refusal":"private"}""" to Outcome.Refusal,
            """{"tool_calls":[{"id":"private"}]}""" to Outcome.UnsupportedTools,
        )
        for ((message, expected) in cases) {
            val f = Fixture(false)
            f.reader.headers(200, "application/json")
            f.send("""{"choices":[{"finish_reason":"stop","message":$message}]}""")
            f.reader.eof()
            assertEquals(expected, f.result.outcome)
            assertFalse(f.result.toString().contains("private"))
            assertTrue(f.text.isEmpty())
        }
    }

    @Test
    fun cumulativeLimitSpansEventsAndStopsBeforeMoreText() {
        val event = (":" + "x".repeat(MaxEventBytes - 3) + "\n\n").encodeToByteArray()
        val f = Fixture()
        f.open()
        repeat(MaxResponseBytes / MaxEventBytes) { f.reader.feed(event) }
        assertNull(f.reader.result)
        f.send(First)
        assertEquals(Outcome.SizeLimit, f.result.outcome)
        assertTrue(f.text.isEmpty())
    }

    @Test
    fun mediaAndChoiceShapeAreChecked() {
        val wrongType = Fixture()
        wrongType.reader.headers(200, "application/json")
        assertEquals(Outcome.ProtocolError, wrongType.result.outcome)
        for (invalid in listOf("""{"index":1,"delta":{}}""", """{"delta":{}},{"delta":{}}""", """{"delta":{"content":42}}""")) {
            val f = Fixture()
            f.open()
            f.send("""data:{"choices":[$invalid]}""" + "\n\n")
            assertEquals(Outcome.ProtocolError, f.result.outcome)
        }
    }
}
