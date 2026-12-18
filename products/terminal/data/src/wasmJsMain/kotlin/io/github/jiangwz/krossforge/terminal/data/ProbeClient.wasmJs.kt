package io.github.jiangwz.krossforge.terminal.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.engine.js.JsError
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsException

@OptIn(ExperimentalWasmJsInterop::class)
internal actual fun createEndpointProbe(): EndpointProbe = KtorEndpointProbe(
    HttpClient(Js) {
        probePolicy()
        engine {
            configureRequest {
                redirect = "manual".toJsString()
                credentials = "omit".toJsString()
                cache = "no-store".toJsString()
            }
        }
    },
)

@OptIn(ExperimentalWasmJsInterop::class)
internal actual fun isOpaqueBrowserFailure(failure: Throwable): Boolean =
    failure is JsException || failure is JsError || (failure is Error && failure.cause is JsError)
