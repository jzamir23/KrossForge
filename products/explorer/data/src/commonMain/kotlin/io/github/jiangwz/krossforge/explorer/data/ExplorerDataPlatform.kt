package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.ktor.client.HttpClient

/** Data 层平台装配包，由各端组合根传入对应的持久化、安全存储与 HTTP 引擎工厂。 */
public class ExplorerDataPlatform internal constructor(
    public val preferences: AppPreferences,
    internal val secureStorage: SecureStorage,
    internal val localDataSource: ExplorerLocalDataSource,
    internal val createHttpClient: () -> HttpClient = ::createExplorerHttpClient,
)
