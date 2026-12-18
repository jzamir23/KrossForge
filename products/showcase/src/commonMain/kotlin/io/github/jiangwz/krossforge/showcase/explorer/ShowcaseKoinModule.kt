package io.github.jiangwz.krossforge.showcase.explorer

import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSearchHistoryStore
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import io.github.jiangwz.krossforge.explorer.domain.InMemoryExplorerSearchHistoryStore
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

internal fun showcaseExplorerModule(): Module = module {
    viewModel { ExplorerListViewModel(get(), get(), get()) }
    viewModel { (owner: String, repo: String) -> ExplorerDetailViewModel(owner, repo, get()) }
}

internal fun showcaseOverrideModule(
    repository: ExplorerRepository,
    tokenStore: ExplorerTokenStore,
    searchHistoryStore: ExplorerSearchHistoryStore = InMemoryExplorerSearchHistoryStore(),
): Module = module {
    single<ExplorerRepository> { repository }
    single<ExplorerTokenStore> { tokenStore }
    single<ExplorerSearchHistoryStore> { searchHistoryStore }
}
