package io.github.jiangwz.krossforge.explorer.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.explorer.data.db.ExplorerDatabase
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

internal actual fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) {
    config()
    engine {
        configureSession {
            setURLCache(null)
            setURLCredentialStorage(null)
        }
    }
}

public fun createExplorerDataPlatform(): ExplorerDataPlatform {
    val driver = NativeSqliteDriver(
        schema = ExplorerDatabase.Schema,
        name = "krossforge_explorer.db",
    )
    return ExplorerDataPlatform(
        preferences = createAppPreferences(name = "io.github.jiangwz.krossforge.prefs"),
        secureStorage = createSecureStorage(
            service = "io.github.jiangwz.krossforge.showcase.security",
            account = "github-token",
        ),
        localDataSource = SqlDelightExplorerLocalDataSource(driver, Dispatchers.IO),
    )
}
