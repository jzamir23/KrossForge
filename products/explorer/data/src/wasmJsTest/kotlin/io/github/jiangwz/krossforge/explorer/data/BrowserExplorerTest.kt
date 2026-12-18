@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.RepoOwner
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.js.JsAny
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class BrowserExplorerTest {
    @Test
    fun browserTransportMapsRejectedFetchAndRecovers() = runTest {
        val state = interceptGitHubFetch(searchResponseJson())
        val api = GitHubApiClient(createExplorerHttpClient())
        try {
            val first = api.searchRepositories(ExplorerFilter(), page = 1, token = null, bookmarkedIds = emptySet())
            assertIs<ExplorerResult.Ok<*>>(first.result)

            setFetchReachable(state, false)
            val failed = api.searchRepositories(ExplorerFilter(), page = 1, token = null, bookmarkedIds = emptySet())
            assertEquals(ExplorerResult.Failed(ExplorerIssue.Network), failed.result)

            setFetchReachable(state, true)
            val recovered = api.searchRepositories(ExplorerFilter(), page = 1, token = null, bookmarkedIds = emptySet())
            assertIs<ExplorerResult.Ok<*>>(recovered.result)
        } finally {
            restoreFetch(state)
            api.close()
        }
    }

    @Test
    fun browserLocalDataSourceStoresBookmarksAndCachedLists() = runTest {
        val local = BrowserExplorerLocalDataSource(InMemoryAppPreferences())
        val now = Instant.fromEpochSeconds(1_796_360_000)
        val summary = RepositorySummary(
            id = 77L,
            owner = "JetBrains",
            name = "compose-multiplatform",
            fullName = "JetBrains/compose-multiplatform",
            description = "Compose Multiplatform",
            ownerInfo = RepoOwner("JetBrains", "https://avatars.githubusercontent.com/u/878437", "https://github.com/JetBrains"),
            stars = 1234,
            forks = 123,
            openIssues = 10,
            language = "Kotlin",
            topics = listOf("compose"),
            updatedAt = now,
            htmlUrl = "https://github.com/JetBrains/compose-multiplatform",
        )
        local.saveCachedRepositories("ComposeMultiplatform|Stars|", listOf(summary), now)
        assertTrue(local.toggleBookmark(summary, now))
        assertEquals(setOf(77L), local.observeBookmarkedIds().first())
        assertTrue(local.getCachedRepositories("ComposeMultiplatform|Stars|").single().isBookmarked)
        assertFalse(local.toggleBookmark(summary, now))
        assertTrue(local.observeBookmarks().first().isEmpty())
    }

    private fun searchResponseJson() = """
        {
          "total_count": 1,
          "items": [
            {
              "id": 77,
              "name": "compose-multiplatform",
              "full_name": "JetBrains/compose-multiplatform",
              "description": "Compose Multiplatform",
              "html_url": "https://github.com/JetBrains/compose-multiplatform",
              "stargazers_count": 1234,
              "forks_count": 123,
              "open_issues_count": 10,
              "language": "Kotlin",
              "topics": ["compose"],
              "updated_at": "2026-12-01T00:00:00Z",
              "default_branch": "master",
              "owner": {
                "login": "JetBrains",
                "avatar_url": "https://avatars.githubusercontent.com/u/878437",
                "html_url": "https://github.com/JetBrains"
              }
            }
          ]
        }
    """.trimIndent()
}

private fun interceptGitHubFetch(body: String): JsAny = js(
    """{
    const state = { original: globalThis.fetch, reachable: true };
    globalThis.fetch = (input, init) => {
        const url = new URL(typeof input === 'string' ? input : input.url, globalThis.location?.href);
        if (url.origin !== 'https://api.github.com') return state.original.call(globalThis, input, init);
        if (!state.reachable) return Promise.reject(new TypeError('Failed to fetch'));
        return Promise.resolve(new Response(body, {
            status: 200,
            headers: { 'Content-Type': 'application/json', 'X-RateLimit-Limit': '60', 'X-RateLimit-Remaining': '59' }
        }));
    };
    return state;
}""",
)

private fun setFetchReachable(state: JsAny, reachable: Boolean): Unit = js("{ state.reachable = reachable; }")

private fun restoreFetch(state: JsAny): Unit = js("{ globalThis.fetch = state.original; }")
