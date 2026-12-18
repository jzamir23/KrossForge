package io.github.jiangwz.krossforge.workbench.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.utils.io.ByteReadChannel

internal actual fun chatClient(): HttpClient = HttpClient(Darwin) {
    chatPolicy()
    engine {
        configureSession {
            setURLCache(null)
            setURLCredentialStorage(null)
            setHTTPCookieStorage(null)
            timeoutIntervalForRequest = EngineTimeoutMs / 1000.0
            timeoutIntervalForResource = EngineTimeoutMs / 1000.0
        }
        configureRequest { setTimeoutInterval(EngineTimeoutMs / 1000.0) }
    }
}

internal actual fun platformFailure(cause: Throwable): Wire? = null

internal actual suspend fun readResponse(
    channel: ByteReadChannel,
    encoding: String,
    budget: Int,
    send: suspend (ByteArray) -> Unit,
): Boolean = encoding in setOf("", "identity", "gzip", "deflate", "br") && readPlain(channel, budget, send)
