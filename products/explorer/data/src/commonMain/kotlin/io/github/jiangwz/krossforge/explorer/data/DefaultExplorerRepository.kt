package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.info
import io.github.jiangwz.krossforge.core.logging.warn
import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerPage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSort
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTopic
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.buildFilterCacheKey
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Instant

internal class DefaultExplorerRepository(
    private val api: GitHubApiClient,
    private val local: ExplorerLocalDataSource,
    private val preferences: AppPreferences,
    private val tokenStore: DefaultExplorerTokenStore,
    private val logger: AppLogger,
    private val now: () -> Instant = { Clock.System.now() },
) : ExplorerRepository {
    private val rateLimitFlow = MutableStateFlow<RateLimitInfo?>(null)

    override fun observeBookmarks(): Flow<List<RepositorySummary>> = local.observeBookmarks()

    override fun observeBookmarkedIds(): Flow<Set<Long>> = local.observeBookmarkedIds()

    override fun observeRateLimit(): StateFlow<RateLimitInfo?> = rateLimitFlow.asStateFlow()

    override suspend fun loadFilter(): ExplorerFilter {
        val topic = preferences.getString(KeyFilterTopic)
            ?.let { raw -> ExplorerTopic.entries.firstOrNull { it.name == raw } }
        val sort = preferences.getString(KeyFilterSort)
            ?.let { raw -> ExplorerSort.entries.firstOrNull { it.name == raw } }
            ?: ExplorerSort.Stars
        val query = preferences.getString(KeyFilterQuery).orEmpty()
        return ExplorerFilter(topic = topic, sort = sort, searchQuery = query)
    }

    override suspend fun saveFilter(filter: ExplorerFilter) {
        val topic = filter.topic
        if (topic == null) preferences.remove(KeyFilterTopic) else preferences.putString(KeyFilterTopic, topic.name)
        preferences.putString(KeyFilterSort, filter.sort.name)
        preferences.putString(KeyFilterQuery, filter.searchQuery)
    }

    override suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary> =
        local.getCachedRepositories(queryKey)

    override suspend fun fetchRepositories(
        filter: ExplorerFilter,
        page: Int,
        forceRefresh: Boolean,
    ): ExplorerResult<ExplorerPage> {
        val tokenSnapshot = tokenStore.currentSnapshot()
        val bookmarkedIds = local.observeBookmarkedIds().first()
        val response = api.searchRepositories(
            filter = filter,
            page = page,
            token = tokenSnapshot.token,
            bookmarkedIds = bookmarkedIds,
        )
        response.rateLimit?.let { rateLimitFlow.value = it }
        return when (val result = response.result) {
            is ExplorerResult.Ok -> {
                if (page == 1) {
                    local.saveCachedRepositories(
                        queryKey = buildFilterCacheKey(filter),
                        items = result.value.items,
                        cachedAt = result.value.fetchedAt,
                    )
                }
                logger.info(Tag) { "搜索仓库成功：page=$page, count=${result.value.items.size}" }
                result
            }

            is ExplorerResult.Failed -> {
                tokenStore.handleAuthRejection(result.issue, tokenSnapshot.stored)
                logger.warn(Tag) { "搜索仓库失败：page=$page, issue=${result.issue::class.simpleName}" }
                result
            }
        }
    }

    override suspend fun getCachedRepositoryDetail(fullName: String): RepositoryDetail? =
        local.getCachedDetail(fullName)?.detail

    override suspend fun fetchRepositoryDetail(
        owner: String,
        repo: String,
        forceRefresh: Boolean,
    ): ExplorerResult<RepositoryDetail> = coroutineScope {
        val fullName = "$owner/$repo"
        val cached = local.getCachedDetail(fullName)
        val cachedEtag = if (forceRefresh) null else cached?.etag
        val tokenSnapshot = tokenStore.currentSnapshot()
        val bookmarkedIds = local.observeBookmarkedIds().first()

        val repoCall = async { api.fetchRepo(owner, repo, tokenSnapshot.token, cachedEtag) }
        val releasesCall = async { api.fetchReleases(owner, repo, tokenSnapshot.token) }
        val contributorsCall = async { api.fetchContributors(owner, repo, tokenSnapshot.token) }

        val repoResponse = repoCall.await()
        val releasesResponse = releasesCall.await()
        val contributorsResponse = contributorsCall.await()

        listOfNotNull(repoResponse.rateLimit, releasesResponse.rateLimit, contributorsResponse.rateLimit)
            .lastOrNull()
            ?.let { rateLimitFlow.value = it }

        val repoResult = repoResponse.result
        if (repoResult is ExplorerResult.Failed) {
            tokenStore.handleAuthRejection(repoResult.issue, tokenSnapshot.stored)
            logger.warn(Tag) { "拉取仓库详情失败：repo=$fullName, issue=${repoResult.issue::class.simpleName}" }
            return@coroutineScope repoResult
        }

        val outcome = (repoResult as ExplorerResult.Ok).value
        val releasesOk = releasesResponse.result as? ExplorerResult.Ok
        val contributorsOk = contributorsResponse.result as? ExplorerResult.Ok
        val partialIssue = (releasesResponse.result as? ExplorerResult.Failed)?.issue
            ?: (contributorsResponse.result as? ExplorerResult.Failed)?.issue

        val fetchedAt = now()
        val detail = when (outcome) {
            is RepoDetailFetchOutcome.NotModified -> {
                val base = cached?.detail ?: return@coroutineScope ExplorerResult.Failed(ExplorerIssue.InvalidResponse)
                base.copy(
                    summary = base.summary.copy(isBookmarked = base.summary.id in bookmarkedIds),
                    releases = releasesOk?.value ?: base.releases,
                    contributors = contributorsOk?.value ?: base.contributors,
                    fetchedAt = fetchedAt,
                    partialIssue = partialIssue,
                )
            }

            is RepoDetailFetchOutcome.Fresh -> outcome.dto.toDetail(
                bookmarkedIds = bookmarkedIds,
                releases = releasesOk?.value ?: cached?.detail?.releases.orEmpty(),
                contributors = contributorsOk?.value ?: cached?.detail?.contributors.orEmpty(),
                fetchedAt = fetchedAt,
            ).copy(partialIssue = partialIssue)
        }
        val etagToStore = when (outcome) {
            is RepoDetailFetchOutcome.Fresh -> outcome.etag
            is RepoDetailFetchOutcome.NotModified -> outcome.etag
        }
        local.saveCachedDetail(detail, etagToStore)
        logger.info(Tag) { "拉取仓库详情完成：repo=$fullName, notModified=${outcome is RepoDetailFetchOutcome.NotModified}" }
        ExplorerResult.Ok(detail)
    }

    override suspend fun toggleBookmark(summary: RepositorySummary): Boolean =
        local.toggleBookmark(summary, now())

    private companion object {
        const val Tag = "GitHubExplorer"
        const val KeyFilterTopic = "explorer.filter.topic"
        const val KeyFilterSort = "explorer.filter.sort"
        const val KeyFilterQuery = "explorer.filter.query"
    }
}
