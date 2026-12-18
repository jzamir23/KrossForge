package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlin.time.Instant

@Serializable
private data class BrowserBookmarkDto(
    val summary: CachedSummaryDto,
    val bookmarkedAtEpochSeconds: Long,
)

@Serializable
private data class BrowserDetailEntryDto(
    val detail: CachedDetailDto,
    val etag: String? = null,
)

internal class BrowserExplorerLocalDataSource(
    private val preferences: AppPreferences,
) : ExplorerLocalDataSource {
    private val mutex = Mutex()
    private val bookmarks = MutableStateFlow(loadBookmarkDtos().map { it.summary.toDomain(bookmarked = true) })

    override fun observeBookmarks(): Flow<List<RepositorySummary>> = bookmarks.asStateFlow()

    override fun observeBookmarkedIds(): Flow<Set<Long>> =
        bookmarks.map { list -> list.map { it.id }.toSet() }

    override suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary> = mutex.withLock {
        val raw = preferences.getString(browserListCacheKey(queryKey)) ?: return@withLock emptyList()
        val ids = bookmarks.value.map { it.id }.toSet()
        decodeBrowserJson<List<CachedSummaryDto>>(raw)
            ?.map { it.toDomain(bookmarked = it.id in ids) }
            .orEmpty()
    }

    override suspend fun saveCachedRepositories(
        queryKey: String,
        items: List<RepositorySummary>,
        cachedAt: Instant,
    ) {
        mutex.withLock {
            val encoded = ExplorerJson.encodeToString(items.map { it.toCachedDto() })
            preferences.putString(browserListCacheKey(queryKey), encoded)
            pruneBrowserIndex(preferences, ListIndexKey, queryKey, MaxBrowserListQueries) { evicted ->
                preferences.remove(browserListCacheKey(evicted))
            }
        }
    }

    override suspend fun getCachedDetail(fullName: String): CachedDetailRecord? = mutex.withLock {
        val raw = preferences.getString(browserDetailCacheKey(fullName)) ?: return@withLock null
        val entry = decodeBrowserJson<BrowserDetailEntryDto>(raw) ?: return@withLock null
        val isBookmarked = bookmarks.value.any { it.id == entry.detail.summary.id }
        CachedDetailRecord(entry.detail.toDomain(isBookmarked), entry.etag)
    }

    override suspend fun saveCachedDetail(detail: RepositoryDetail, etag: String?) {
        mutex.withLock {
            val entry = BrowserDetailEntryDto(detail.toCachedDto(), etag)
            preferences.putString(browserDetailCacheKey(detail.summary.fullName), ExplorerJson.encodeToString(entry))
            pruneBrowserIndex(preferences, DetailIndexKey, detail.summary.fullName, MaxBrowserDetails) { evicted ->
                preferences.remove(browserDetailCacheKey(evicted))
            }
        }
    }

    override suspend fun toggleBookmark(summary: RepositorySummary, now: Instant): Boolean = mutex.withLock {
        val current = loadBookmarkDtos().toMutableList()
        val existingIndex = current.indexOfFirst { it.summary.id == summary.id }
        val result = if (existingIndex >= 0) {
            current.removeAt(existingIndex)
            false
        } else {
            current.add(0, BrowserBookmarkDto(summary.toCachedDto(), now.epochSeconds))
            true
        }
        preferences.putString(BookmarksKey, ExplorerJson.encodeToString(current))
        bookmarks.value = current.map { it.summary.toDomain(bookmarked = true) }
        result
    }

    override fun close() = Unit

    private fun loadBookmarkDtos(): List<BrowserBookmarkDto> {
        val raw = preferences.getString(BookmarksKey) ?: return emptyList()
        return decodeBrowserJson<List<BrowserBookmarkDto>>(raw)
            ?.sortedWith(compareByDescending<BrowserBookmarkDto> { it.bookmarkedAtEpochSeconds }.thenByDescending { it.summary.id })
            .orEmpty()
    }

    private companion object {
        const val BookmarksKey = "explorer.bookmarks"
        const val ListIndexKey = "explorer.cache.list.index"
        const val DetailIndexKey = "explorer.cache.detail.index"
        const val MaxBrowserListQueries = 8
        const val MaxBrowserDetails = 15
    }
}

private fun pruneBrowserIndex(
    preferences: AppPreferences,
    indexKey: String,
    activeKey: String,
    maxEntries: Int,
    onEvict: (String) -> Unit,
) {
    val current = preferences.getString(indexKey)
        ?.let { decodeBrowserJson<List<String>>(it) }
        .orEmpty()
        .filter { it != activeKey }
    val updated = listOf(activeKey) + current
    val kept = updated.take(maxEntries)
    for (evicted in updated.drop(maxEntries)) {
        onEvict(evicted)
    }
    preferences.putString(indexKey, ExplorerJson.encodeToString(kept))
}

private inline fun <reified T> decodeBrowserJson(raw: String): T? = try {
    ExplorerJson.decodeFromString<T>(raw)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

private fun browserListCacheKey(queryKey: String): String = "explorer.cache.list.$queryKey"
private fun browserDetailCacheKey(fullName: String): String = "explorer.cache.detail.$fullName"
