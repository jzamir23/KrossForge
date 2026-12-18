package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatOptions
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.ChatTarget
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val FirstEvent = "data:{\"choices\":[{\"delta\":{\"content\":\"首\"}}]}\n\n"
private const val FinishEvent = "data:{\"choices\":[{\"delta\":{\"content\":\"尾\"},\"finish_reason\":\"stop\"}]}\n\ndata:[DONE]\n\n"

class CioStreamingTest {
    @Test
    fun dnsResolverWithNoAddressesDoesNotLeakAnException() = runBlocking {
        val resolved = CompletableDeferred<String>()
        val client = HttpClient(CIO) {
            cioPolicy()
            engine {
                proxy = null
                dnsResolver = {
                    resolved.complete(it)
                    emptyList()
                }
            }
        }
        checkFailure(client, "https://127.0.0.1/", Outcome.NetworkError)
        assertTrue(resolved.isCompleted)
        assertEquals("127.0.0.1", resolved.await())
    }

    @Test
    fun untrustedCertificateDoesNotEscapeTheTransport() = runBlocking {
        val (context, _) = fixtureTls()
        loopback(context) { server, url ->
            val peer = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    try {
                        assertEquals(-1, socket.getInputStream().read())
                    } catch (_: IOException) {
                        // 客户端拒绝证书时，服务端也可能直接收到握手失败。
                    }
                }
            }
            checkFailure(chatClient(), url, Outcome.NetworkError)
            peer.await()
        }
    }

    @Test
    fun invalidHttpStatusLineIsAProtocolFailure() = runBlocking {
        val (context, trust) = fixtureTls()
        loopback(context) { server, url ->
            val peer = async(Dispatchers.IO) {
                server.accept().use { socket ->
                    socket.soTimeout = 5000
                    socket.readPost()
                    socket.getOutputStream().write("HTTP/1.1 20 Invalid\r\n\r\n".encodeToByteArray())
                }
            }
            val client = HttpClient(CIO) {
                cioPolicy()
                engine { https { trustManager = trust } }
            }
            checkFailure(client, url, Outcome.ProtocolError)
            peer.await()
        }
    }

    @Test
    fun redirectsNeverContactTheDestination() = runBlocking {
        val (context, trust) = fixtureTls()
        loopback(context) { server, url ->
            val client = HttpClient(CIO) {
                cioPolicy()
                engine { https { trustManager = trust } }
            }
            val target = ChatTarget("s", 1, 1, 0, url, false)
            KtorChatExecutor(client, { ChatAccess(target) }).use { executor ->
                for (code in listOf(307, 308)) {
                    val peer = async(Dispatchers.IO) {
                        server.accept().use { socket ->
                            socket.soTimeout = 5000
                            socket.readPost()
                            val reply = "HTTP/1.1 $code Redirect\r\nLocation: $url/trap\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            socket.getOutputStream().write(reply.encodeToByteArray())
                        }
                    }
                    val req = ChatRequest("redirect-$code", target, "fixture", "synthetic", ChatOptions(true))
                    val result = withTimeout(8000) { executor.execute(req) {} } as ChatResult.Attempt
                    assertEquals(code, result.diagnostics.status)
                    peer.await()
                }
                server.soTimeout = 300
                assertFailsWith<SocketTimeoutException> { server.accept().close() }
            }
        }
    }

    @Test
    fun onlyKnownHandshakeFailuresAreMapped() {
        val handshake = IllegalStateException("Unsupported cipher suite TLS_RSA_WITH_AES_128_CBC_SHA in SERVER_HELLO")
        assertEquals(Wire.Failure, platformFailure(handshake))
        assertNull(platformFailure(IllegalStateException("unexpected")))
    }

    private suspend fun checkFailure(client: HttpClient, url: String, expected: Outcome) {
        val target = ChatTarget("s", 1, 1, 0, url, false)
        val req = ChatRequest("test", target, "fixture", "synthetic", ChatOptions(true))
        KtorChatExecutor(client, { ChatAccess(target) }).use { executor ->
            val response = withTimeout(8000) { executor.execute(req) { error("不可读响应不应产生事件") } }
            val diagnostics = (response as ChatResult.Attempt).diagnostics
            assertEquals(expected, diagnostics.outcome)
            assertNull(diagnostics.status)
            assertNull(diagnostics.headersMs)
        }
    }

    private suspend fun loopback(context: SSLContext, run: suspend (SSLServerSocket, String) -> Unit) {
        val server = context.serverSocketFactory.createServerSocket(0, 4, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
        server.use {
            server.soTimeout = 8000
            server.enabledProtocols = arrayOf("TLSv1.2")
            run(server, "https://127.0.0.1:${server.localPort}/chat")
        }
    }

    @Test
    fun realTlsGzipDeliversBeforeReleaseAndClosesOnStopOrLimit() {
        val (context, trust) = fixtureTls()
        val server = context.serverSocketFactory.createServerSocket(0, 4, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
        server.use {
            server.soTimeout = 8000
            server.enabledProtocols = arrayOf("TLSv1.2")
            val target = ChatTarget("s", 1, 1, 0, "https://127.0.0.1:${server.localPort}/chat", false)
            val client = HttpClient(CIO) {
                cioPolicy()
                engine { https { trustManager = trust } }
            }
            KtorChatExecutor(client, { ChatAccess(target) }).use { executor ->
                for (outcome in listOf(Outcome.Completed, Outcome.Stopped, Outcome.SizeLimit)) {
                    exercise(server, executor, target, outcome)
                }
                checkErrorRelease(server, executor, target, 1)
                checkErrorRelease(server, executor, target, ErrorBytes)
            }
        }
    }

    private fun checkErrorRelease(
        server: SSLServerSocket,
        executor: KtorChatExecutor,
        target: ChatTarget,
        size: Int,
    ) = runBlocking {
        val peer = async(Dispatchers.IO) {
            server.accept().use { socket ->
                socket.soTimeout = 5000
                socket.readPost()
                val out = socket.getOutputStream()
                out.write(
                    ("HTTP/1.1 400 Bad Request\r\nContent-Type: application/json\r\n" +
                        "Content-Encoding: gzip\r\nConnection: close\r\n\r\n").encodeToByteArray(),
                )
                val gzip = GZIPOutputStream(out, true)
                gzip.write(ByteArray(size) { 32 })
                gzip.flush()
                assertEquals(-1, socket.getInputStream().read())
            }
        }
        val req = ChatRequest("error-$size", target, "fixture", "synthetic", ChatOptions(true))
        val response = executor.execute(req) {} as ChatResult.Attempt
        assertEquals(Outcome.HttpError, response.diagnostics.outcome)
        assertEquals(400, response.diagnostics.status)
        peer.await()
    }

    private fun exercise(
        server: SSLServerSocket,
        executor: KtorChatExecutor,
        target: ChatTarget,
        expected: Outcome,
    ) = runBlocking {
        val firstReceived = CompletableDeferred<Unit>()
        val peer = async(Dispatchers.IO) {
            server.accept().use { socket ->
                socket.soTimeout = 6000
                socket.readPost()
                val out = socket.getOutputStream()
                out.write(
                    ("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\n" +
                        "Content-Encoding: gzip\r\nConnection: close\r\n\r\n").encodeToByteArray(),
                )
                val gzip = GZIPOutputStream(out, true)
                gzip.write(FirstEvent.encodeToByteArray())
                gzip.flush()
                withTimeout(5000) { firstReceived.await() }
                when (expected) {
                    Outcome.Completed -> {
                        gzip.write(FinishEvent.encodeToByteArray())
                        gzip.finish()
                        gzip.flush()
                    }
                    Outcome.SizeLimit -> {
                        gzip.write(ByteArray(MaxEventBytes + 1) { 120 })
                        gzip.flush()
                    }
                    else -> Unit
                }
                // 对端继续保持静默，只有客户端主动释放后才能读到 EOF。
                if (expected != Outcome.Completed) assertEquals(-1, socket.getInputStream().read())
            }
        }
        val text = StringBuilder()
        val req = ChatRequest("one", target, "fixture", "synthetic", ChatOptions(true))
        val response = async {
            executor.execute(req) { event ->
                if (event is ChatEvent.Text) {
                    text.append(event.value)
                    firstReceived.complete(Unit)
                }
            } as ChatResult.Attempt
        }
        withTimeout(8000) {
            firstReceived.await()
            if (expected == Outcome.Stopped) {
                delay(50)
                executor.stop(req.runId)
            }
            assertEquals(expected, response.await().diagnostics.outcome)
            assertEquals(if (expected == Outcome.Completed) "首尾" else "首", text.toString())
            peer.await()
        }
    }
}

private fun Socket.readPost() {
    val input = getInputStream().bufferedReader(Charsets.US_ASCII)
    assertEquals("POST /chat HTTP/1.1", input.readLine())
    val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
    val size = lines.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
    repeat(size) { check(input.read() >= 0) }
}

// 仅在本次测试的 JVM 中信任临时回环证书，不修改系统信任链。
private fun fixtureTls(): Pair<SSLContext, TrustManager> {
    val dir = Files.createTempDirectory("workbench-cio-")
    val file = dir.resolve("fixture.p12")
    val password = UUID.randomUUID().toString()
    val keys = KeyStore.getInstance("PKCS12")
    try {
        val tool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString()
        val command = ProcessBuilder(
            tool, "-genkeypair", "-alias", "fixture", "-keyalg", "RSA", "-keysize", "2048",
            "-storetype", "PKCS12", "-keystore", file.toString(), "-storepass:env", "FIXTURE_PASS",
            "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1", "-validity", "1",
        )
        command.environment()["FIXTURE_PASS"] = password
        val process = command.start()
        try {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0)
        } finally {
            process.destroy()
        }
        Files.newInputStream(file).use { keys.load(it, password.toCharArray()) }
    } finally {
        Files.deleteIfExists(file)
        Files.deleteIfExists(dir)
    }
    val factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    factory.init(keys, password.toCharArray())
    val context = SSLContext.getInstance("TLS").apply { init(factory.keyManagers, null, null) }
    val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keys) }
    return context to trust.trustManagers.single()
}
