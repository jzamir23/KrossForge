package io.github.jiangwz.krossforge.workbench.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatRequestTest {
    @Test
    fun canonicalTargetsAreUnambiguous() {
        assertEquals("https://example.com/", canonicalChatEndpoint("https://EXAMPLE.com:443"))
        assertEquals("https://[::1]:9443/A", canonicalChatEndpoint("https://[0:0:0:0:0:0:0:1]:9443/A"))
        assertEquals("https://[2001:db8::1]/", canonicalChatEndpoint("https://[2001:DB8::1]"))
        for (host in listOf("127.1", "0127.0.0.1", "0x7f000001", "127.0.0.256", "a..b", "[1:::2]", "user@host", "host:0", "host:65536")) {
            assertNull(canonicalChatEndpoint("https://$host/"))
        }
        for (path in listOf("/./b", "/a/..", "//b", "/%2F", "/%252e", "/x?token=1", "/x#y", "/x\\b", "/x\ny")) {
            assertNull(canonicalChatEndpoint("https://example.com$path"))
        }
        assertNull(canonicalChatEndpoint("http://localhost/"))
    }

    @Test
    fun validatesCombinedUtf8LengthAndParameters() {
        val target = ChatTarget("s", 1, 1, 0, "https://example.com/", false)
        fun valid(user: String, options: ChatOptions = ChatOptions(true)) =
            ChatRequest("a", target, "fixture", user, options, system = "你").validInput()
        assertTrue(valid("a".repeat(65533)))
        assertFalse(valid("a".repeat(65534)))
        assertFalse(valid("  "))
        assertFalse(valid("x", ChatOptions(false, includeUsage = true)))
        assertFalse(valid("x", ChatOptions(true, temperature = Double.NaN)))
        assertFalse(valid("x", ChatOptions(true, maxCompletionTokens = 0)))
    }
}
