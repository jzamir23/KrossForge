package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.core.security.SecureStorage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSearchHistoryStore
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.dsl.onClose

/** 构建 Explorer 业务所需的数据层 Koin 模块，生命周期由调用方隔离容器管理。 */
public fun explorerDataModule(platform: ExplorerDataPlatform, logger: AppLogger): Module = module {
    single<AppLogger> { logger }
    single<AppPreferences> { platform.preferences }
    single<SecureStorage> { platform.secureStorage }
    single<ExplorerLocalDataSource> { platform.localDataSource } onClose { it?.close() }
    single { GitHubApiClient(platform.createHttpClient()) } onClose { it?.close() }
    single { DefaultExplorerTokenStore(get(), get()) }
    single<ExplorerTokenStore> { get<DefaultExplorerTokenStore>() }
    single<ExplorerSearchHistoryStore> { PreferencesSearchHistoryStore(get()) }
    single<ExplorerRepository> {
        DefaultExplorerRepository(
            api = get(),
            local = get(),
            preferences = get(),
            tokenStore = get(),
            logger = get(),
        )
    }
}
