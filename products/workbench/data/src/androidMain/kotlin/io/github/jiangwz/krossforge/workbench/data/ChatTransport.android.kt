package io.github.jiangwz.krossforge.workbench.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.utils.io.ByteReadChannel

internal actual fun chatClient(): HttpClient = HttpClient(Android) {
    chatPolicy()
    engine {
        connectTimeout = EngineTimeoutMs
        socketTimeout = EngineTimeoutMs
        requestConfig = { useCaches = false }
    }
}

internal actual fun platformFailure(cause: Throwable): Wire? = null

internal actual suspend fun readResponse(
    channel: ByteReadChannel,
    encoding: String,
    budget: Int,
    send: suspend (ByteArray) -> Unit,
): Boolean = (encoding.isEmpty() || encoding == "identity") && readPlain(channel, budget, send)
