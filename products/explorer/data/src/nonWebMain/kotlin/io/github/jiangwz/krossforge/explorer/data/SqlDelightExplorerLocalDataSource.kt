package io.github.jiangwz.krossforge.explorer.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import io.github.jiangwz.krossforge.explorer.data.db.ExplorerDatabase
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlin.time.Instant

internal class SqlDelightExplorerLocalDataSource(
    private val driver: SqlDriver,
    private val ioDispatcher: CoroutineDispatcher,
) : ExplorerLocalDataSource {
    private val queries = ExplorerDatabase(driver).explorerDatabaseQueries

    override fun observeBookmarks(): Flow<List<RepositorySummary>> =
        queries.selectBookmarks()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.mapNotNull(::decodeBookmarkSafely) }

    override fun observeBookmarkedIds(): Flow<Set<Long>> =
        queries.selectBookmarkIds()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { it.toSet() }

    override suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary> =
        withContext(ioDispatcher) {
            val bookmarkedIds = queries.selectBookmarkIds().executeAsList().toSet()
            queries.selectCachedRepositoriesByQuery(queryKey)
                .executeAsList()
                .mapNotNull { row -> decodeSummarySafely(row.summary_json, bookmarkedIds) }
        }

    override suspend fun saveCachedRepositories(
        queryKey: String,
        items: List<RepositorySummary>,
        cachedAt: Instant,
    ) {
        withContext(ioDispatcher) {
            queries.transaction {
                queries.deleteCachedRepositoriesByQuery(queryKey)
                items.forEachIndexed { index, summary ->
                    queries.insertCachedRepository(
                        query_key = queryKey,
                        position = index.toLong(),
                        repo_id = summary.id,
                        summary_json = encodeCachedSummary(summary),
                        cached_at_epoch_seconds = cachedAt.epochSeconds,
                    )
                }
            }
        }
    }

    override suspend fun getCachedDetail(fullName: String): CachedDetailRecord? =
        withContext(ioDispatcher) {
            val row = queries.selectCachedDetail(fullName).executeAsOneOrNull() ?: return@withContext null
            val bookmarkedIds = queries.selectBookmarkIds().executeAsList().toSet()
            decodeDetailSafely(row.detail_json, bookmarkedIds)?.let { detail ->
                CachedDetailRecord(detail, row.etag)
            }
        }

    override suspend fun saveCachedDetail(detail: RepositoryDetail, etag: String?) {
        withContext(ioDispatcher) {
            queries.upsertCachedDetail(
                full_name = detail.summary.fullName,
                detail_json = encodeCachedDetail(detail),
                etag = etag,
                cached_at_epoch_seconds = detail.fetchedAt.epochSeconds,
            )
        }
    }

    override suspend fun toggleBookmark(summary: RepositorySummary, now: Instant): Boolean =
        withContext(ioDispatcher) {
            queries.transactionWithResult {
                val exists = queries.existsBookmark(summary.id).executeAsOneOrNull() != null
                if (exists) {
                    queries.deleteBookmark(summary.id)
                    false
                } else {
                    queries.upsertBookmark(
                        repo_id = summary.id,
                        full_name = summary.fullName,
                        summary_json = encodeCachedSummary(summary),
                        bookmarked_at_epoch_seconds = now.epochSeconds,
                    )
                    true
                }
            }
        }

    override fun close() {
        driver.close()
    }

    private fun decodeBookmarkSafely(json: String): RepositorySummary? = try {
        decodeCachedSummary(json, bookmarked = true)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun decodeSummarySafely(json: String, bookmarkedIds: Set<Long>): RepositorySummary? = try {
        val decoded = decodeCachedSummary(json, bookmarked = false)
        decoded.copy(isBookmarked = decoded.id in bookmarkedIds)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun decodeDetailSafely(json: String, bookmarkedIds: Set<Long>): RepositoryDetail? = try {
        val decoded = decodeCachedDetail(json, bookmarked = false)
        decoded.copy(summary = decoded.summary.copy(isBookmarked = decoded.summary.id in bookmarkedIds))
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
