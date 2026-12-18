package io.github.jiangwz.krossforge.explorer.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** 开源项目探索领域仓储端口，隔离网络、本地缓存、收藏与筛选偏好。 */
public interface ExplorerRepository {
    public fun observeBookmarks(): Flow<List<RepositorySummary>>
    public fun observeBookmarkedIds(): Flow<Set<Long>>
    public fun observeRateLimit(): StateFlow<RateLimitInfo?>

    public suspend fun loadFilter(): ExplorerFilter
    public suspend fun saveFilter(filter: ExplorerFilter)

    public suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary>
    public suspend fun fetchRepositories(
        filter: ExplorerFilter,
        page: Int,
        forceRefresh: Boolean = false,
    ): ExplorerResult<ExplorerPage>

    public suspend fun getCachedRepositoryDetail(fullName: String): RepositoryDetail?
    public suspend fun fetchRepositoryDetail(
        owner: String,
        repo: String,
        forceRefresh: Boolean = false,
    ): ExplorerResult<RepositoryDetail>

    /** 切换收藏状态；返回操作后是否处于已收藏状态。 */
    public suspend fun toggleBookmark(summary: RepositorySummary): Boolean
}

/** 可选 GitHub 个人令牌存储与状态契约。 */
public interface ExplorerTokenStore {
    public fun observeTokenStatus(): StateFlow<TokenStatus>
    public suspend fun initialize()
    public suspend fun saveToken(token: String): ExplorerResult<TokenStatus>
    public suspend fun clearToken(): TokenStatus
}

/** 最近搜索记录持久化端口，将存储键与序列化格式隔离在 Data 层。 */
public interface ExplorerSearchHistoryStore {
    public suspend fun load(): List<String>
    public suspend fun record(rawQuery: String): List<String>
}

/** 内存实现的搜索历史存储，适用于测试或未接入持久化偏好的覆写场景。 */
public class InMemoryExplorerSearchHistoryStore(
    private val limit: Int = ExplorerSearchHistoryLimit,
    initialEntries: List<String> = emptyList(),
) : ExplorerSearchHistoryStore {
    private var entries: List<String> = initialEntries
        .map(String::trim)
        .filter(String::isNotEmpty)
        .take(limit.coerceAtLeast(0))

    override suspend fun load(): List<String> = entries

    override suspend fun record(rawQuery: String): List<String> {
        entries = recordSearchHistory(entries, rawQuery, limit)
        return entries
    }
}
