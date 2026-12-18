package io.github.jiangwz.krossforge.terminal.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

internal actual fun createEndpointProbe(): EndpointProbe = KtorEndpointProbe(
    publicClient = darwinProbeClient(direct = false),
    localClient = darwinProbeClient(direct = true),
)

private fun darwinProbeClient(direct: Boolean): HttpClient = HttpClient(Darwin) {
    probePolicy()
    engine {
        configureSession {
            setURLCache(null)
            setURLCredentialStorage(null)
            if (direct) {
                connectionProxyDictionary = mapOf<Any?, Any?>(
                    "HTTPEnable" to false,
                    "HTTPSEnable" to false,
                    "SOCKSEnable" to false,
                    "ProxyAutoConfigEnable" to false,
                    "ProxyAutoDiscoveryEnable" to false,
                )
            }
        }
    }
}
