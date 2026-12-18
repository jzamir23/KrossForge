package io.github.jiangwz.krossforge.terminal.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.engine.cio.CIO
import java.net.Proxy

internal actual fun createEndpointProbe(): EndpointProbe = KtorEndpointProbe(
    publicClient = HttpClient(CIO) { probePolicy() },
    // CIO 的空代理会查询 JVM 全局 ProxySelector；此 URLConnection 引擎支持显式 DIRECT。
    localClient = HttpClient(Android) {
        probePolicy()
        engine { proxy = Proxy.NO_PROXY }
    },
)
