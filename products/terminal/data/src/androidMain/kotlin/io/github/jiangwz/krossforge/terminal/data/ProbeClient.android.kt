package io.github.jiangwz.krossforge.terminal.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import java.net.Proxy

internal actual fun createEndpointProbe(): EndpointProbe = KtorEndpointProbe(
    publicClient = HttpClient(Android) { probePolicy() },
    localClient = HttpClient(Android) {
        probePolicy()
        engine { proxy = Proxy.NO_PROXY }
    },
)
