package io.github.jiangwz.krossforge.showcase.explorer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerPage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSearchHistoryStore
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTab
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.TokenPersistenceMode
import io.github.jiangwz.krossforge.explorer.domain.TokenStatus
import io.github.jiangwz.krossforge.explorer.domain.applyBookmarkState
import io.github.jiangwz.krossforge.explorer.domain.buildFilterCacheKey
import io.github.jiangwz.krossforge.explorer.domain.mergeRepositoryPages
import io.github.jiangwz.krossforge.explorer.domain.recordSearchHistory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ExplorerListUiState(
    val tab: ExplorerTab = ExplorerTab.Explore,
    val filter: ExplorerFilter = ExplorerFilter(),
    val searchDraft: String = "",
    val searchHistory: List<String> = emptyList(),
    val items: List<RepositorySummary> = emptyList(),
    val bookmarks: List<RepositorySummary> = emptyList(),
    val currentPage: Int = 0,
    val hasNextPage: Boolean = false,
    val totalCount: Int = 0,
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val showingCachedData: Boolean = false,
    val issue: ExplorerIssue? = null,
    val rateLimit: RateLimitInfo? = null,
    val tokenStatus: TokenStatus = TokenStatus(false, TokenPersistenceMode.SessionMemory, false),
)

internal class ExplorerListViewModel(
    private val repository: ExplorerRepository,
    private val tokenStore: ExplorerTokenStore,
    private val searchHistoryStore: ExplorerSearchHistoryStore,
) : ViewModel() {
    private val stateFlow = MutableStateFlow(
        ExplorerListUiState(
            rateLimit = repository.observeRateLimit().value,
            tokenStatus = tokenStore.observeTokenStatus().value,
        ),
    )
    val state: StateFlow<ExplorerListUiState> = stateFlow.asStateFlow()

    private var activeLoadJob: Job? = null
    private var loadGeneration: Long = 0L

    init {
        observeRepositoryStreams()
        viewModelScope.launch {
            tokenStore.initialize()
            val savedFilter = repository.loadFilter()
            val savedHistory = searchHistoryStore.load()
            stateFlow.update {
                it.copy(
                    filter = savedFilter,
                    searchDraft = savedFilter.searchQuery,
                    searchHistory = savedHistory,
                )
            }
            loadFirstPage(savedFilter, forceRefresh = false, asPullRefresh = false)
        }
    }

    fun selectTab(tab: ExplorerTab) {
        stateFlow.update { it.copy(tab = tab) }
    }

    fun updateSearchDraft(value: String) {
        stateFlow.update { it.copy(searchDraft = value) }
    }

    fun submitSearch(rawQuery: String) {
        val query = rawQuery.trim()
        if (query.isNotEmpty()) {
            stateFlow.update {
                it.copy(searchHistory = recordSearchHistory(it.searchHistory, query))
            }
            viewModelScope.launch {
                val persisted = searchHistoryStore.record(query)
                stateFlow.update { it.copy(searchHistory = persisted) }
            }
        }
        val filter = stateFlow.value.filter.copy(searchQuery = query)
        val previousFilter = stateFlow.value.filter
        applyFilter(filter)
        if (filter == previousFilter && query.isNotEmpty()) refresh(asPullRefresh = false)
    }

    fun applyFilter(filter: ExplorerFilter) {
        val normalized = filter.copy(searchQuery = filter.searchQuery.trim())
        if (stateFlow.value.filter == normalized && stateFlow.value.tab == ExplorerTab.Explore) {
            stateFlow.update { it.copy(searchDraft = normalized.searchQuery) }
            return
        }
        viewModelScope.launch { repository.saveFilter(normalized) }
        stateFlow.update {
            it.copy(
                tab = ExplorerTab.Explore,
                filter = normalized,
                searchDraft = normalized.searchQuery,
                items = emptyList(),
                currentPage = 0,
                hasNextPage = false,
                totalCount = 0,
                showingCachedData = false,
            )
        }
        loadFirstPage(normalized, forceRefresh = false, asPullRefresh = false)
    }

    fun refresh(asPullRefresh: Boolean = true) {
        loadFirstPage(stateFlow.value.filter, forceRefresh = true, asPullRefresh = asPullRefresh)
    }

    fun loadNextPage() {
        val snapshot = stateFlow.value
        if (snapshot.tab != ExplorerTab.Explore || !snapshot.hasNextPage) return
        if (snapshot.isInitialLoading || snapshot.isRefreshing || snapshot.isLoadingMore) return

        val generation = ++loadGeneration
        val nextPage = snapshot.currentPage + 1
        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            stateFlow.update { it.copy(isLoadingMore = true, issue = null) }
            val result = repository.fetchRepositories(snapshot.filter, page = nextPage)
            if (generation != loadGeneration) return@launch
            when (result) {
                is ExplorerResult.Ok -> {
                    val bookmarkedIds = stateFlow.value.bookmarks.map { it.id }.toSet()
                    val merged = mergeRepositoryPages(stateFlow.value.items, result.value.items, bookmarkedIds)
                    stateFlow.update {
                        it.copy(
                            items = merged,
                            currentPage = result.value.page,
                            hasNextPage = result.value.hasNextPage,
                            totalCount = result.value.totalCount,
                            isLoadingMore = false,
                            issue = null,
                        )
                    }
                }

                is ExplorerResult.Failed -> {
                    stateFlow.update { it.copy(isLoadingMore = false, issue = result.issue) }
                }
            }
        }
    }

    fun toggleBookmark(summary: RepositorySummary) {
        viewModelScope.launch { repository.toggleBookmark(summary) }
    }

    fun saveToken(rawToken: String, onFinished: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            when (tokenStore.saveToken(rawToken)) {
                is ExplorerResult.Ok -> {
                    onFinished(true)
                    loadFirstPage(stateFlow.value.filter, forceRefresh = true, asPullRefresh = false)
                }

                is ExplorerResult.Failed -> onFinished(false)
            }
        }
    }

    fun clearToken() {
        viewModelScope.launch { tokenStore.clearToken() }
    }

    private fun loadFirstPage(filter: ExplorerFilter, forceRefresh: Boolean, asPullRefresh: Boolean) {
        val generation = ++loadGeneration
        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            val cached = if (forceRefresh) emptyList() else repository.getCachedRepositories(buildFilterCacheKey(filter))
            if (generation != loadGeneration) return@launch
            stateFlow.update { it.withFirstPageLoading(cached, asPullRefresh) }
            val result = repository.fetchRepositories(filter, page = 1, forceRefresh = forceRefresh)
            if (generation != loadGeneration) return@launch
            stateFlow.update { it.withFirstPageResult(result) }
        }
    }

    private fun observeRepositoryStreams() {
        viewModelScope.launch {
            repository.observeBookmarks().collect { bookmarks ->
                val ids = bookmarks.map { it.id }.toSet()
                stateFlow.update { current ->
                    current.copy(bookmarks = bookmarks, items = applyBookmarkState(current.items, ids))
                }
            }
        }
        viewModelScope.launch {
            repository.observeRateLimit().collect { limit -> stateFlow.update { it.copy(rateLimit = limit) } }
        }
        viewModelScope.launch {
            tokenStore.observeTokenStatus().collect { status -> stateFlow.update { it.copy(tokenStatus = status) } }
        }
    }
}

private fun ExplorerListUiState.withFirstPageLoading(
    cached: List<RepositorySummary>,
    asPullRefresh: Boolean,
): ExplorerListUiState = if (cached.isNotEmpty()) {
    copy(
        items = cached,
        currentPage = 1,
        hasNextPage = false,
        showingCachedData = true,
        isInitialLoading = false,
        isRefreshing = asPullRefresh,
        isLoadingMore = false,
        issue = null,
    )
} else {
    copy(
        isInitialLoading = !asPullRefresh && items.isEmpty(),
        isRefreshing = asPullRefresh || items.isNotEmpty(),
        isLoadingMore = false,
        issue = null,
    )
}

private fun ExplorerListUiState.withFirstPageResult(result: ExplorerResult<ExplorerPage>): ExplorerListUiState = when (result) {
    is ExplorerResult.Ok -> {
        val bookmarkedIds = bookmarks.map { it.id }.toSet()
        copy(
            items = applyBookmarkState(result.value.items, bookmarkedIds),
            currentPage = result.value.page,
            hasNextPage = result.value.hasNextPage,
            totalCount = result.value.totalCount,
            isInitialLoading = false,
            isRefreshing = false,
            isLoadingMore = false,
            showingCachedData = false,
            issue = null,
        )
    }

    is ExplorerResult.Failed -> {
        copy(
            isInitialLoading = false,
            isRefreshing = false,
            isLoadingMore = false,
            issue = result.issue,
        )
    }
}
