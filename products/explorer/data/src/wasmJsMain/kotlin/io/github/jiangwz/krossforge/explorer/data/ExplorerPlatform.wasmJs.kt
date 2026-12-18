package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.js.Js
import io.ktor.client.engine.js.JsError
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsException

internal actual fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Js, config)

// Ktor 的 Wasm 引擎将 fetch 拒绝包装为 Error(JsError)，直接互操作失败则可能是 JsException。
@OptIn(ExperimentalWasmJsInterop::class)
internal actual fun isBrowserTransportFailure(failure: Throwable): Boolean =
    failure is JsException || failure is JsError || (failure is Error && failure.cause is JsError)

// 浏览器禁止或预检拦截自定义 User-Agent 头，由浏览器自身附带即可。
internal actual val sendExplicitUserAgent: Boolean = false

public fun createExplorerDataPlatform(): ExplorerDataPlatform {
    val preferences = createAppPreferences(namespace = "krossforge", legacyKeyGroups = setOf("showcase", "explorer"))
    return ExplorerDataPlatform(
        preferences = preferences,
        secureStorage = createSecureStorage(),
        localDataSource = BrowserExplorerLocalDataSource(preferences),
    )
}
