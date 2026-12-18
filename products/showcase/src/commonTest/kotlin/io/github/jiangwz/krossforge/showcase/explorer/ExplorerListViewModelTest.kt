package io.github.jiangwz.krossforge.showcase.explorer

import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerPage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSort
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTab
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTopic
import io.github.jiangwz.krossforge.explorer.domain.InMemoryExplorerSearchHistoryStore
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RepoOwner
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.TokenPersistenceMode
import io.github.jiangwz.krossforge.explorer.domain.TokenStatus
import io.github.jiangwz.krossforge.explorer.domain.buildFilterCacheKey
import io.github.jiangwz.krossforge.explorer.domain.isValidGitHubToken
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ExplorerListViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun searchHistoryKeepsFiveUniqueEntriesAndRestoresThem() = runTest(testDispatcher) {
        val repo = FakeExplorerRepository()
        val tokenStore = FakeExplorerTokenStore(repo)
        val historyStore = InMemoryExplorerSearchHistoryStore()
        val viewModel = ExplorerListViewModel(repo, tokenStore, historyStore)
        advanceUntilIdle()

        (1..6).forEach { viewModel.submitSearch("repo-$it") }
        viewModel.submitSearch(" Repo-4 ")
        viewModel.submitSearch("   ")
        advanceUntilIdle()
        val expected = listOf("Repo-4", "repo-6", "repo-5", "repo-3", "repo-2")
        assertEquals(expected, viewModel.state.value.searchHistory)
        val reopened = ExplorerListViewModel(repo, tokenStore, historyStore)
        advanceUntilIdle()
        assertEquals(expected, reopened.state.value.searchHistory)
    }

    @Test
    fun showsCachedListImmediatelyThenUpdatesFromRemoteAndSupportsPagingAndBookmarks() = runTest(testDispatcher) {
        val repo = FakeExplorerRepository()
        val tokenStore = FakeExplorerTokenStore(repo)
        val cached = summary(1L, "owner/cached")
        val remote1 = summary(2L, "owner/remote-1")
        val remote2 = summary(3L, "owner/remote-2")
        val defaultKey = buildFilterCacheKey(ExplorerFilter())
        repo.cachedLists[defaultKey] = listOf(cached)
        val firstFetchGate = CompletableDeferred<Unit>()
        repo.onFetchList = { _, page ->
            if (page == 1) {
                firstFetchGate.await()
                ExplorerResult.Ok(ExplorerPage(listOf(remote1), 1, true, 2, FixedInstant))
            } else {
                ExplorerResult.Ok(ExplorerPage(listOf(remote2), 2, false, 2, FixedInstant))
            }
        }

        val viewModel = ExplorerListViewModel(repo, tokenStore, InMemoryExplorerSearchHistoryStore())
        testScheduler.runCurrent()
        assertEquals(listOf("owner/cached"), viewModel.state.value.items.map { it.fullName })
        assertTrue(viewModel.state.value.showingCachedData)

        firstFetchGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("owner/remote-1"), viewModel.state.value.items.map { it.fullName })
        assertFalse(viewModel.state.value.showingCachedData)
        assertTrue(viewModel.state.value.hasNextPage)

        viewModel.loadNextPage()
        advanceUntilIdle()
        assertEquals(listOf("owner/remote-1", "owner/remote-2"), viewModel.state.value.items.map { it.fullName })
        assertFalse(viewModel.state.value.hasNextPage)

        viewModel.toggleBookmark(remote1)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.items.first().isBookmarked)
        viewModel.selectTab(ExplorerTab.Bookmarks)
        assertEquals(listOf(2L), viewModel.state.value.bookmarks.map { it.id })
    }

    @Test
    fun filterChangeCancelsOlderInFlightRequestAndPersistsFilter() = runTest(testDispatcher) {
        val repo = FakeExplorerRepository()
        val tokenStore = FakeExplorerTokenStore(repo)
        val slowFirst = CompletableDeferred<ExplorerResult<ExplorerPage>>()
        val fastSecond = CompletableDeferred<ExplorerResult<ExplorerPage>>()
        repo.onFetchList = { filter, _ ->
            if (filter.topic == null) slowFirst.await() else fastSecond.await()
        }

        val viewModel = ExplorerListViewModel(repo, tokenStore, InMemoryExplorerSearchHistoryStore())
        testScheduler.runCurrent()

        val targetFilter = ExplorerFilter(ExplorerTopic.ComposeMultiplatform, ExplorerSort.Updated, "ui")
        viewModel.applyFilter(targetFilter)
        testScheduler.runCurrent()

        fastSecond.complete(
            ExplorerResult.Ok(
                ExplorerPage(listOf(summary(10L, "JetBrains/compose-multiplatform")), 1, false, 1, FixedInstant),
            ),
        )
        advanceUntilIdle()

        // 即使旧请求后完成也不得覆盖新筛选的结果。
        slowFirst.complete(
            ExplorerResult.Ok(
                ExplorerPage(listOf(summary(99L, "stale/item")), 1, false, 1, FixedInstant),
            ),
        )
        advanceUntilIdle()
        assertEquals(listOf("JetBrains/compose-multiplatform"), viewModel.state.value.items.map { it.fullName })
        assertEquals(targetFilter, repo.savedFilter)
    }

    @Test
    fun saveAndClearTokenUpdateStatusAndTriggerReload() = runTest(testDispatcher) {
        val repo = FakeExplorerRepository()
        val tokenStore = FakeExplorerTokenStore(repo)
        repo.onFetchList = { _, _ -> ExplorerResult.Failed(ExplorerIssue.RateLimited(null)) }
        val viewModel = ExplorerListViewModel(repo, tokenStore, InMemoryExplorerSearchHistoryStore())
        advanceUntilIdle()
        assertEquals(ExplorerIssue.RateLimited(null), viewModel.state.value.issue)

        repo.onFetchList = { _, _ ->
            ExplorerResult.Ok(
                ExplorerPage(listOf(summary(1L, "owner/unlocked")), 1, false, 1, FixedInstant),
            )
        }
        var callbackResult = false
        viewModel.saveToken("ghp_validtoken123456") { callbackResult = it }
        advanceUntilIdle()
        assertTrue(callbackResult)
        assertTrue(viewModel.state.value.tokenStatus.configured)
        assertNull(viewModel.state.value.issue)
        assertEquals(listOf("owner/unlocked"), viewModel.state.value.items.map { it.fullName })

        viewModel.clearToken()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.tokenStatus.configured)
    }
}

internal val FixedInstant: Instant = Instant.fromEpochSeconds(1_796_360_000)

internal fun summary(id: Long, fullName: String, bookmarked: Boolean = false): RepositorySummary = RepositorySummary(
    id = id,
    owner = fullName.substringBefore('/'),
    name = fullName.substringAfter('/'),
    fullName = fullName,
    description = "Description for $fullName",
    ownerInfo = RepoOwner(
        login = fullName.substringBefore('/'),
        avatarUrl = "https://avatars.githubusercontent.com/u/$id",
        htmlUrl = "https://github.com/$fullName",
    ),
    stars = 1200,
    forks = 140,
    openIssues = 8,
    language = "Kotlin",
    topics = listOf("kotlin-multiplatform"),
    updatedAt = FixedInstant,
    htmlUrl = "https://github.com/$fullName",
    isBookmarked = bookmarked,
)

internal class FakeExplorerRepository : ExplorerRepository {
    val cachedLists = mutableMapOf<String, List<RepositorySummary>>()
    val cachedDetails = mutableMapOf<String, RepositoryDetail>()
    var savedFilter = ExplorerFilter()
    var onFetchList: suspend (ExplorerFilter, Int) -> ExplorerResult<ExplorerPage> = { _, page ->
        ExplorerResult.Ok(ExplorerPage(emptyList(), page, false, 0, FixedInstant))
    }
    var onFetchDetail: suspend (String, String) -> ExplorerResult<RepositoryDetail> = { _, _ ->
        ExplorerResult.Failed(ExplorerIssue.NotFound)
    }

    private val bookmarks = MutableStateFlow<List<RepositorySummary>>(emptyList())
    val rateLimit = MutableStateFlow<RateLimitInfo?>(RateLimitInfo(60, 59, FixedInstant, false))

    override fun observeBookmarks(): Flow<List<RepositorySummary>> = bookmarks.asStateFlow()

    override fun observeBookmarkedIds(): Flow<Set<Long>> =
        bookmarks.map { list -> list.map { it.id }.toSet() }

    override fun observeRateLimit(): StateFlow<RateLimitInfo?> = rateLimit.asStateFlow()

    override suspend fun loadFilter(): ExplorerFilter = savedFilter

    override suspend fun saveFilter(filter: ExplorerFilter) {
        savedFilter = filter
    }

    override suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary> =
        cachedLists[queryKey].orEmpty()

    override suspend fun fetchRepositories(
        filter: ExplorerFilter,
        page: Int,
        forceRefresh: Boolean,
    ): ExplorerResult<ExplorerPage> = onFetchList(filter, page)

    override suspend fun getCachedRepositoryDetail(fullName: String): RepositoryDetail? =
        cachedDetails[fullName]

    override suspend fun fetchRepositoryDetail(
        owner: String,
        repo: String,
        forceRefresh: Boolean,
    ): ExplorerResult<RepositoryDetail> = onFetchDetail(owner, repo)

    override suspend fun toggleBookmark(summary: RepositorySummary): Boolean {
        val current = bookmarks.value.toMutableList()
        val idx = current.indexOfFirst { it.id == summary.id }
        return if (idx >= 0) {
            current.removeAt(idx)
            bookmarks.value = current
            false
        } else {
            current.add(0, summary.copy(isBookmarked = true))
            bookmarks.value = current
            true
        }
    }
}

internal class FakeExplorerTokenStore(
    private val repo: FakeExplorerRepository,
) : ExplorerTokenStore {
    private val statusFlow = MutableStateFlow(TokenStatus(false, TokenPersistenceMode.DeviceKeystore, true))

    override fun observeTokenStatus(): StateFlow<TokenStatus> = statusFlow.asStateFlow()

    override suspend fun initialize() = Unit

    override suspend fun saveToken(token: String): ExplorerResult<TokenStatus> {
        if (!isValidGitHubToken(token)) return ExplorerResult.Failed(ExplorerIssue.Unauthorized)
        val updated = TokenStatus(true, TokenPersistenceMode.DeviceKeystore, true)
        statusFlow.value = updated
        repo.rateLimit.value = RateLimitInfo(5000, 4999, FixedInstant, true)
        return ExplorerResult.Ok(updated)
    }

    override suspend fun clearToken(): TokenStatus {
        val updated = TokenStatus(false, TokenPersistenceMode.DeviceKeystore, true)
        statusFlow.value = updated
        repo.rateLimit.value = RateLimitInfo(60, 59, FixedInstant, false)
        return updated
    }
}
