package io.github.jiangwz.krossforge.explorer.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.MacKeychainIdentity
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.explorer.data.db.ExplorerDatabase
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.ProxyBuilder
import io.ktor.client.engine.ProxyConfig
import io.ktor.client.engine.cio.CIO
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI
import java.net.URISyntaxException
import java.nio.file.Files
import java.nio.file.Path

private val GITHUB_API_PROXY_TARGET = URI("https://api.github.com")

internal actual fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(CIO) {
    config()
    engine {
        resolveJvmHttpProxy()?.let { proxy = it }
        endpoint.connectAttempts = 1
    }
}

internal fun parseHttpProxyUrl(raw: String?): Url? = raw
    ?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?.let { if ("://" in it) it else "http://$it" }
    ?.let(::parseProxyUri)
    ?.let(::proxyUriToHttpUrl)

private fun resolveJvmHttpProxy(): ProxyConfig? = (
    resolvePropertyProxyUrl("https.proxyHost", "https.proxyPort", 443)
        ?: resolvePropertyProxyUrl("http.proxyHost", "http.proxyPort", 80)
        ?: resolveEnvironmentProxyUrl()
        ?: resolveSystemSelectorProxyUrl()
    )?.let(ProxyBuilder::http)

private fun resolvePropertyProxyUrl(hostKey: String, portKey: String, defaultPort: Int): Url? {
    val host = System.getProperty(hostKey)?.trim()?.takeIf { it.isNotEmpty() }
    val rawPort = System.getProperty(portKey)?.trim()
    val port = if (rawPort.isNullOrEmpty()) defaultPort else rawPort.toIntOrNull()
    return buildHttpProxyUrl(host, port)
}

private fun resolveEnvironmentProxyUrl(): Url? = listOf("HTTPS_PROXY", "https_proxy", "HTTP_PROXY", "http_proxy")
    .asSequence()
    .mapNotNull { key -> parseHttpProxyUrl(System.getenv(key)) }
    .firstOrNull()

private fun resolveSystemSelectorProxyUrl(): Url? = try {
    ProxySelector.getDefault()
        ?.select(GITHUB_API_PROXY_TARGET)
        ?.firstOrNull { it.type() == Proxy.Type.HTTP }
        ?.address()
        ?.let { it as? InetSocketAddress }
        ?.let { buildHttpProxyUrl(it.hostString, it.port) }
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun parseProxyUri(candidate: String): URI? = try {
    URI(candidate)
} catch (_: URISyntaxException) {
    null
}

private fun proxyUriToHttpUrl(uri: URI): Url? {
    val scheme = uri.scheme?.lowercase()
    val port = when (uri.port) {
        in 1..65535 -> uri.port
        -1 -> if (scheme == "https") 443 else 80
        else -> null
    }
    return if (scheme == "http" || scheme == "https") {
        buildHttpProxyUrl(uri.host, port)
    } else {
        null
    }
}

private fun buildHttpProxyUrl(rawHost: String?, port: Int?): Url? {
    val host = rawHost?.trim()?.takeIf { it.isNotEmpty() }
    return if (host != null && port != null && port in 1..65535) {
        val bracketedHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
        URLBuilder(protocol = URLProtocol.HTTP, host = bracketedHost, port = port).build()
    } else {
        null
    }
}

public fun createExplorerDataPlatform(databasePath: Path? = null): ExplorerDataPlatform {
    val resolved = databasePath ?: Path.of(System.getProperty("user.home"), ".krossforge", "explorer.db")
    resolved.parent?.let(Files::createDirectories)
    val driver = JdbcSqliteDriver(
        url = "jdbc:sqlite:${resolved.toAbsolutePath()}",
        schema = ExplorerDatabase.Schema,
    )
    return ExplorerDataPlatform(
        preferences = createAppPreferences(name = "io/github/jiangwz/krossforge/prefs"),
        secureStorage = createSecureStorage(
            service = "io.github.jiangwz.krossforge.showcase.security",
            account = "github-token",
            macIdentity = MacKeychainIdentity(
                appBundleName = "KrossForge.app",
                executableName = "KrossForge",
                signingIdentifier = "io.github.jiangwz.krossforge.showcase",
            ),
        ),
        localDataSource = SqlDelightExplorerLocalDataSource(driver, Dispatchers.IO),
    )
}

internal fun createInMemorySqlDelightDataSource(): ExplorerLocalDataSource {
    val driver = JdbcSqliteDriver(
        url = JdbcSqliteDriver.IN_MEMORY,
        schema = ExplorerDatabase.Schema,
    )
    return SqlDelightExplorerLocalDataSource(driver, Dispatchers.IO)
}
