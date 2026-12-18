package io.github.jiangwz.krossforge.explorer.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 验证 JVM 端 HTTP 代理 URL 解析与异常输入拦截。 */
class JvmProxyResolutionTest {
    @Test
    fun parseHttpProxyUrlHandlesValidAndInvalidInputs() {
        val standard = parseHttpProxyUrl("http://127.0.0.1:7899")
        assertEquals("127.0.0.1", standard?.host)
        assertEquals(7899, standard?.port)

        val withTrailingSlash = parseHttpProxyUrl(" https://proxy.example.com:8443/ ")
        assertEquals("proxy.example.com", withTrailingSlash?.host)
        assertEquals(8443, withTrailingSlash?.port)

        val bareHostPort = parseHttpProxyUrl("127.0.0.1:7899")
        assertEquals("127.0.0.1", bareHostPort?.host)
        assertEquals(7899, bareHostPort?.port)

        assertNull(parseHttpProxyUrl(null))
        assertNull(parseHttpProxyUrl("   "))
        assertNull(parseHttpProxyUrl("socks5://127.0.0.1:7899"))
        assertNull(parseHttpProxyUrl("http://127.0.0.1:99999"))
    }
}
