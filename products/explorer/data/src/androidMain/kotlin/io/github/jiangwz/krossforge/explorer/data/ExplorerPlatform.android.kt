package io.github.jiangwz.krossforge.explorer.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.createSecureStorage
import io.github.jiangwz.krossforge.explorer.data.db.ExplorerDatabase
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.android.Android
import kotlinx.coroutines.Dispatchers

internal actual fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Android, config)

public fun createExplorerDataPlatform(context: Context): ExplorerDataPlatform {
    val appContext = context.applicationContext
    val driver = AndroidSqliteDriver(
        schema = ExplorerDatabase.Schema,
        context = appContext,
        name = "krossforge_explorer.db",
    )
    return ExplorerDataPlatform(
        preferences = createAppPreferences(appContext, name = "krossforge_prefs"),
        secureStorage = createSecureStorage(
            appContext,
            service = "io.github.jiangwz.krossforge.showcase.security",
            account = "github-token",
        ),
        localDataSource = SqlDelightExplorerLocalDataSource(driver, Dispatchers.IO),
    )
}
