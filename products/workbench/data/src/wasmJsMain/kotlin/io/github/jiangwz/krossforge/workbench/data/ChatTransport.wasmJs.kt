package io.github.jiangwz.krossforge.workbench.data

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.js.Js
import io.ktor.client.engine.js.JsClientEngineConfig
import io.ktor.client.engine.js.JsError
import io.ktor.utils.io.ByteReadChannel
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsException

internal actual fun chatClient(): HttpClient = HttpClient(Js) { webPolicy() }

@OptIn(ExperimentalWasmJsInterop::class)
internal fun HttpClientConfig<JsClientEngineConfig>.webPolicy() {
    chatPolicy()
    engine {
        configureRequest {
            credentials = "omit".toJsString()
            cache = "no-store".toJsString()
            redirect = "error".toJsString()
        }
    }
}

@OptIn(ExperimentalWasmJsInterop::class)
internal actual fun platformFailure(cause: Throwable): Wire? = when (cause) {
    is JsException, is JsError -> Wire.Failure
    is Error -> if (cause.cause is JsError) Wire.Failure else null
    else -> null
}

internal actual suspend fun readResponse(
    channel: ByteReadChannel,
    encoding: String,
    budget: Int,
    send: suspend (ByteArray) -> Unit,
): Boolean = encoding in setOf("", "identity", "gzip", "deflate", "br", "zstd") && readPlain(channel, budget, send)
