package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.data.createWorkbenchRepository
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.KeyUpdate
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import io.github.jiangwz.krossforge.workbench.domain.ServiceConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.InetAddress
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// 仅子进程使用临时证书和空白用户目录，避免占用开发者的凭据、数据库或全局信任设置。
class LoopbackTest {
    @Test
    fun productionWiringStreamsOnePostAndRestartsWithOnlySummary() {
        val dir = Files.createTempDirectory("workbench-app-")
        try {
            val loader = LoopbackWorker::class.java.classLoader as? URLClassLoader
            val classpath = loader?.getURLs()?.joinToString(File.pathSeparator) { File(it.toURI()).path }
                ?: System.getProperty("java.class.path")
            val args = dir.resolve("worker.args")
            Files.writeString(args, "-cp \"" + classpath.replace('\\', '/') + "\"")
            val java = Path.of(System.getProperty("java.home"), "bin", "java")
            val log = dir.resolve("worker.log")
            val worker = ProcessBuilder(
                java.toString(), "@$args", "-Duser.home=$dir", LoopbackWorker::class.java.name,
            ).redirectErrorStream(true).redirectOutput(log.toFile()).start()
            try {
                assertTrue(worker.waitFor(45, TimeUnit.SECONDS))
                assertEquals(0, worker.exitValue(), Files.readString(log).takeLast(1200))
                val files = dir.resolve(".krossforge").toFile().walk().filter { it.isFile } + log.toFile()
                files.forEach { file ->
                    val raw = file.readBytes().decodeToString()
                    assertTrue(listOf("fixture-system-marker", "fixture-user-marker", "fixture-output-marker").none { it in raw })
                }
            } finally {
                if (worker.isAlive) worker.destroyForcibly().waitFor()
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}

internal object LoopbackWorker {
    @JvmStatic
    fun main(args: Array<String>) {
        val context = loopbackContext()
        val local = InetAddress.getByName("127.0.0.1")
        val server = context.serverSocketFactory.createServerSocket(0, 2, local) as SSLServerSocket
        server.use {
            it.enabledProtocols = arrayOf("TLSv1.2")
            it.soTimeout = 8000
            runBlocking { withTimeout(20000) { exercise(it) } }
        }
    }

    private suspend fun exercise(server: SSLServerSocket) = kotlinx.coroutines.coroutineScope {
        val model = WorkbenchModel(this) { createWorkbenchRepository() }
        try {
            val address = "https://127.0.0.1:" + server.localPort + "/chat"
            model.save(ServiceConfig("local", address, "test", false), null, KeyUpdate.Keep)
            val initial = model.state.first { !it.busy }
            check(initial.services.size == 1 && initial.history.isEmpty())
            model.edit(initial.draft.copy(system = "fixture-system-marker", user = "fixture-user-marker"))
            val peer = async(Dispatchers.IO) { respond(server, model) }
            model.send()
            model.send()
            val result = model.state.first { !it.running && !it.busy }
            check((result.run?.result as? ChatResult.Attempt)?.diagnostics?.outcome == Outcome.Completed)
            check(result.run.output == "你fixture-output-marker")
            check(result.history.single().snapshot.request != null)
            peer.await()
        } finally {
            model.close()
        }
        createWorkbenchRepository().use { repo ->
            val snapshot = repo.refresh().history.single().snapshot
            check(snapshot.request == null && snapshot.output == null)
            repo.clearHistory()
        }
    }

    private suspend fun respond(server: SSLServerSocket, model: WorkbenchModel) {
        server.accept().use { socket ->
            socket.soTimeout = 6000
            val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
            check(input.readLine() == "POST /chat HTTP/1.1")
            val lines = generateSequence { input.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            check(lines.none { it.startsWith("Authorization:", true) })
            val length = lines.single { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
            val body = buildString { repeat(length) { append(input.read().toChar()) } }
            check("fixture-user-marker" in body && "fixture-system-marker" in body)
            val out = socket.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nConnection: close\r\n\r\n".encodeToByteArray())
            out.write("data:{\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n".encodeToByteArray())
            out.flush()
            withTimeout(5000) { model.state.first { it.running && it.run?.output == "你" } }
            val last = "data:{\"choices\":[{\"delta\":{\"content\":\"fixture-output-marker\"},\"finish_reason\":\"stop\"}]}\n\n"
            out.write((last + "data:[DONE]\n\n").encodeToByteArray())
            out.flush()
        }
        server.soTimeout = 300
        kotlin.test.assertFailsWith<java.net.SocketTimeoutException> { server.accept().close() }
    }
}

private fun loopbackContext(): SSLContext {
    val file = Path.of(System.getProperty("user.home"), "fixture.p12")
    val pass = UUID.randomUUID().toString()
    val tool = Path.of(System.getProperty("java.home"), "bin", "keytool")
    val command = ProcessBuilder(
        tool.toString(), "-genkeypair", "-alias", "test", "-keyalg", "RSA", "-keysize", "2048",
        "-storetype", "PKCS12", "-keystore", file.toString(), "-storepass:env", "FIXTURE_PASS",
        "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1", "-validity", "1",
    )
    command.environment()["FIXTURE_PASS"] = pass
    val process = command.start()
    try {
        check(process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0)
    } finally {
        process.destroy()
    }
    val keys = KeyStore.getInstance("PKCS12")
    Files.newInputStream(file).use { keys.load(it, pass.toCharArray()) }
    val factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    factory.init(keys, pass.toCharArray())
    System.setProperty("javax.net.ssl.trustStore", file.toString())
    System.setProperty("javax.net.ssl.trustStorePassword", pass)
    return SSLContext.getInstance("TLS").apply { init(factory.keyManagers, null, null) }
}
