package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.explorer.domain.RepoOwner
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class SqlDelightExplorerLocalDataSourceTest {
    @Test
    fun cachesRepositoriesDetailsAndPersistsBookmarksInRealSqlite() = runTest {
        val local = createInMemorySqlDelightDataSource()
        try {
            val now = Instant.fromEpochSeconds(1_796_360_000)
            val summary = RepositorySummary(
                id = 42L,
                owner = "JetBrains",
                name = "kotlin",
                fullName = "JetBrains/kotlin",
                description = "The Kotlin Programming Language",
                ownerInfo = RepoOwner("JetBrains", "https://avatars.githubusercontent.com/u/878437", "https://github.com/JetBrains"),
                stars = 50000,
                forks = 6000,
                openIssues = 300,
                language = "Kotlin",
                topics = listOf("kotlin", "compiler"),
                updatedAt = now,
                htmlUrl = "https://github.com/JetBrains/kotlin",
            )
            val queryKey = "Kotlin|Stars|"
            local.saveCachedRepositories(queryKey, listOf(summary), now)
            assertEquals(listOf("JetBrains/kotlin"), local.getCachedRepositories(queryKey).map { it.fullName })
            assertFalse(local.getCachedRepositories(queryKey).single().isBookmarked)

            assertTrue(local.toggleBookmark(summary, now))
            assertEquals(setOf(42L), local.observeBookmarkedIds().first())
            assertEquals(listOf("JetBrains/kotlin"), local.observeBookmarks().first().map { it.fullName })
            // 缓存读取时自动映射最新收藏状态。
            assertTrue(local.getCachedRepositories(queryKey).single().isBookmarked)

            val detail = RepositoryDetail(
                summary = summary,
                defaultBranch = "master",
                licenseName = "Apache-2.0",
                homepageUrl = "https://kotlinlang.org",
                isArchived = false,
                watchersCount = 50000,
                releases = listOf(
                    RepositoryRelease(1L, "v2.4.21", "Kotlin 2.4.21", now, false, "https://github.com/JetBrains/kotlin/releases/tag/v2.4.21"),
                ),
                contributors = listOf(
                    RepositoryContributor(2L, "contributor", "https://avatars.githubusercontent.com/u/2", 120, "https://github.com/contributor"),
                ),
                fetchedAt = now,
            )
            local.saveCachedDetail(detail, "W/\"etag-sql\"")
            val loadedDetail = assertNotNull(local.getCachedDetail("JetBrains/kotlin"))
            assertEquals("W/\"etag-sql\"", loadedDetail.etag)
            assertTrue(loadedDetail.detail.summary.isBookmarked)
            assertEquals(1, loadedDetail.detail.releases.size)

            assertFalse(local.toggleBookmark(summary, now))
            assertTrue(local.observeBookmarks().first().isEmpty())
            assertFalse(local.getCachedRepositories(queryKey).single().isBookmarked)
        } finally {
            local.close()
        }
    }
}
