package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSort
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTopic
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.TokenStatus
import io.github.jiangwz.krossforge.explorer.domain.buildFilterCacheKey
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DefaultExplorerRepositoryTest {
    @Test
    fun repositoryCachesListSavesFiltersAndDegradesDetailPartialFailures() = runTest {
        val logs = mutableListOf<String>()
        val logger = AppLogger { _, _, message -> logs += message() }
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/search/repositories" -> respond(
                    content = searchJson(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType to listOf("application/json")),
                )
                "/repos/JetBrains/compose-multiplatform" -> respond(
                    content = repoJson(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/json"),
                        HttpHeaders.ETag to listOf("W/\"detail-1\""),
                    ),
                )
                "/repos/JetBrains/compose-multiplatform/releases" -> respondError(HttpStatusCode.InternalServerError)
                "/repos/JetBrains/compose-multiplatform/contributors" -> respond(
                    content = """[{"id":7,"login":"alice","avatar_url":"https://avatars.githubusercontent.com/u/7","contributions":42,"html_url":"https://github.com/alice"}]""",
                    status = HttpStatusCode.OK,
                )
                else -> respondError(HttpStatusCode.NotFound)
            }
        }
        val fixedNow = Instant.fromEpochSeconds(1_796_360_000)
        val local = FakeLocalDataSource()
        val prefs = InMemoryAppPreferences()
        val tokenStore = DefaultExplorerTokenStore(InMemorySecureStorage(), logger)
        val api = GitHubApiClient(HttpClient(engine), now = { fixedNow })
        val repo = DefaultExplorerRepository(
            api = api,
            local = local,
            preferences = prefs,
            tokenStore = tokenStore,
            logger = logger,
            now = { fixedNow },
        )

        val filter = ExplorerFilter(ExplorerTopic.ComposeMultiplatform, ExplorerSort.Updated, "kmp")
        assertEquals(ExplorerFilter(), repo.loadFilter())
        repo.saveFilter(filter)
        assertEquals(filter, repo.loadFilter())
        val unrestricted = filter.copy(topic = null)
        repo.saveFilter(unrestricted)
        assertEquals(unrestricted, repo.loadFilter())

        val pageResult = repo.fetchRepositories(filter, page = 1)
        assertIs<ExplorerResult.Ok<*>>(pageResult)
        val cachedList = repo.getCachedRepositories(buildFilterCacheKey(filter))
        assertEquals(1, cachedList.size)
        assertEquals("JetBrains/compose-multiplatform", cachedList.single().fullName)

        assertTrue(repo.toggleBookmark(cachedList.single()))
        assertEquals(setOf(101L), repo.observeBookmarkedIds().first())

        val detailResult = repo.fetchRepositoryDetail("JetBrains", "compose-multiplatform")
        val detail = assertIs<ExplorerResult.Ok<RepositoryDetail>>(detailResult).value
        assertEquals(ExplorerIssue.Upstream(500), detail.partialIssue)
        assertEquals(1, detail.contributors.size)
        assertTrue(detail.summary.isBookmarked)
        assertNotNull(repo.getCachedRepositoryDetail("JetBrains/compose-multiplatform"))

        assertTrue(logs.none { "ghp_" in it })
        api.close()
    }

    @Test
    fun unauthorizedResponseClearsStoredTokenAndLogsWithoutSecret() = runTest {
        val secretToken = "ghp_secret_should_never_log_123"
        val logs = mutableListOf<String>()
        val logger = AppLogger { _, _, message -> logs += message() }
        val tokenStore = DefaultExplorerTokenStore(InMemorySecureStorage(), logger)
        val engine = MockEngine { request ->
            assertEquals("Bearer $secretToken", request.headers[HttpHeaders.Authorization])
            respondError(HttpStatusCode.Unauthorized)
        }
        val api = GitHubApiClient(HttpClient(engine))
        val repo = DefaultExplorerRepository(
            api = api,
            local = FakeLocalDataSource(),
            preferences = InMemoryAppPreferences(),
            tokenStore = tokenStore,
            logger = logger,
        )

        val saved = assertIs<ExplorerResult.Ok<TokenStatus>>(tokenStore.saveToken(secretToken))
        assertTrue(saved.value.configured)
        assertTrue(tokenStore.observeTokenStatus().value.configured)

        val failed = repo.fetchRepositories(ExplorerFilter(), page = 1)
        assertEquals(ExplorerResult.Failed(ExplorerIssue.Unauthorized), failed)
        assertFalse(tokenStore.observeTokenStatus().value.configured)
        assertTrue(logs.none { secretToken in it })
        api.close()
    }

    private fun searchJson() = """
        {
          "total_count": 1,
          "items": [
            ${repoJson()}
          ]
        }
    """.trimIndent()

    private fun repoJson() = """
        {
          "id": 101,
          "name": "compose-multiplatform",
          "full_name": "JetBrains/compose-multiplatform",
          "description": "Compose Multiplatform UI framework",
          "html_url": "https://github.com/JetBrains/compose-multiplatform",
          "stargazers_count": 18000,
          "forks_count": 1300,
          "open_issues_count": 210,
          "language": "Kotlin",
          "topics": ["compose", "kotlin-multiplatform"],
          "updated_at": "2026-12-03T12:00:00Z",
          "default_branch": "master",
          "license": { "spdx_id": "Apache-2.0", "name": "Apache License 2.0" },
          "homepage": "https://www.jetbrains.com/compose-multiplatform/",
          "archived": false,
          "watchers_count": 18000,
          "owner": {
            "login": "JetBrains",
            "avatar_url": "https://avatars.githubusercontent.com/u/878437?v=4",
            "html_url": "https://github.com/JetBrains"
          }
        }
    """.trimIndent()

    private class FakeLocalDataSource : ExplorerLocalDataSource {
        private val listCache = mutableMapOf<String, List<RepositorySummary>>()
        private val detailCache = mutableMapOf<String, CachedDetailRecord>()
        private val bookmarks = MutableStateFlow<List<RepositorySummary>>(emptyList())

        override fun observeBookmarks(): Flow<List<RepositorySummary>> = bookmarks.asStateFlow()

        override fun observeBookmarkedIds(): Flow<Set<Long>> =
            bookmarks.map { list -> list.map { it.id }.toSet() }

        override suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary> =
            listCache[queryKey].orEmpty()

        override suspend fun saveCachedRepositories(
            queryKey: String,
            items: List<RepositorySummary>,
            cachedAt: Instant,
        ) {
            listCache[queryKey] = items
        }

        override suspend fun getCachedDetail(fullName: String): CachedDetailRecord? = detailCache[fullName]

        override suspend fun saveCachedDetail(detail: RepositoryDetail, etag: String?) {
            detailCache[detail.summary.fullName] = CachedDetailRecord(detail, etag)
        }

        override suspend fun toggleBookmark(summary: RepositorySummary, now: Instant): Boolean {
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

        override fun close() = Unit
    }
}
