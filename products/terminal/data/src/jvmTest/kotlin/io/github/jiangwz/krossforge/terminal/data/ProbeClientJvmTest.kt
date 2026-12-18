package io.github.jiangwz.krossforge.terminal.data

import com.sun.net.httpserver.HttpServer
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

class ProbeClientJvmTest {
    @Test
    fun realLoopbackHeadBypassesSystemProxyAndStopsAtRedirect() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = CopyOnWriteArrayList<String>()
        server.createContext("/") { exchange ->
            exchange.use {
                requests += "${exchange.requestMethod} ${exchange.requestURI.path}"
                exchange.responseHeaders.add("Location", "/elsewhere")
                exchange.sendResponseHeaders(302, -1)
            }
        }
        server.start()
        val previous = ProxySelector.getDefault()
        val lookups = CopyOnWriteArrayList<URI>()
        val selector = object : ProxySelector() {
            override fun select(uri: URI): List<Proxy> {
                lookups += uri
                return listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1)))
            }

            override fun connectFailed(uri: URI, address: SocketAddress, error: IOException) = Unit
        }
        try {
            ProxySelector.setDefault(selector)
            createEndpointProbe().use { probe ->
                val endpoint = Endpoint(name = "本机", url = "http://127.0.0.1:${server.address.port}/ready")
                assertEquals(302, probe.check(endpoint, "sample").httpStatus)
                assertEquals(listOf("HEAD /ready"), requests.toList())
                assertEquals(emptyList(), lookups.filter { it.host == "127.0.0.1" })
            }
        } finally {
            ProxySelector.setDefault(previous)
            server.stop(0)
        }
    }
}
