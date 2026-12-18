package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

class GitHubApiClientTest {
    @Test
    fun searchParsesRepositoriesRateLimitAndPagination() = runTest {
        val engine = MockEngine { request ->
            assertEquals("torvalds/linux", request.url.parameters["q"])
            assertEquals("/search/repositories", request.url.encodedPath)
            assertEquals("stars", request.url.parameters["sort"])
            assertEquals("desc", request.url.parameters["order"])
            assertEquals("20", request.url.parameters["per_page"])
            assertEquals("1", request.url.parameters["page"])
            assertEquals("Bearer ghp_validtoken12345", request.headers[HttpHeaders.Authorization])

            respond(
                content = searchPayload(itemCount = 20, totalCount = 45),
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    "X-RateLimit-Limit" to listOf("5000"),
                    "X-RateLimit-Remaining" to listOf("4998"),
                    "X-RateLimit-Reset" to listOf("1796370000"),
                ),
            )
        }
        val api = GitHubApiClient(HttpClient(engine), now = { Instant.fromEpochSeconds(1_796_360_000) })
        try {
            val response = api.searchRepositories(
                filter = ExplorerFilter(searchQuery = "torvalds/linux"),
                page = 1,
                token = "ghp_validtoken12345",
                bookmarkedIds = setOf(1L),
            )
            val ok = assertIs<ExplorerResult.Ok<*>>(response.result)
            val page = ok.value as io.github.jiangwz.krossforge.explorer.domain.ExplorerPage
            assertEquals(20, page.items.size)
            assertTrue(page.items.first().isBookmarked)
            assertFalse(page.items[1].isBookmarked)
            assertTrue(page.hasNextPage)
            assertEquals(45, page.totalCount)
            assertEquals(4998, response.rateLimit?.remaining)
            assertEquals(true, response.rateLimit?.authenticated)
        } finally {
            api.close()
        }
    }

    @Test
    fun mapsUnauthorizedRateLimitedNotFoundAndMalformedPayloads() = runTest {
        val engine = MockEngine { request ->
            when (request.url.parameters["page"]) {
                "1" -> respondError(HttpStatusCode.Unauthorized, """{"message":"Bad credentials"}""")
                "2" -> respond(
                    content = """{"message":"API rate limit exceeded"}""",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf(
                        "X-RateLimit-Limit" to listOf("60"),
                        "X-RateLimit-Remaining" to listOf("0"),
                        "X-RateLimit-Reset" to listOf("1796375000"),
                    ),
                )
                "3" -> respond(
                    content = """{"message":"Forbidden"}""",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf(
                        "X-RateLimit-Limit" to listOf("60"),
                        "X-RateLimit-Remaining" to listOf("40"),
                    ),
                )
                else -> respond("{not-json", HttpStatusCode.OK)
            }
        }
        val api = GitHubApiClient(HttpClient(engine))
        try {
            val unauthorized = api.searchRepositories(ExplorerFilter(), page = 1, token = null, bookmarkedIds = emptySet())
            assertEquals(ExplorerResult.Failed(ExplorerIssue.Unauthorized), unauthorized.result)

            val rateLimited = api.searchRepositories(ExplorerFilter(), page = 2, token = null, bookmarkedIds = emptySet())
            val rateIssue = assertIs<ExplorerResult.Failed>(rateLimited.result).issue
            assertIs<ExplorerIssue.RateLimited>(rateIssue)
            assertEquals(Instant.fromEpochSeconds(1_796_375_000), rateIssue.resetAt)

            val forbidden = api.searchRepositories(ExplorerFilter(), page = 3, token = null, bookmarkedIds = emptySet())
            assertEquals(ExplorerResult.Failed(ExplorerIssue.AccessDenied), forbidden.result)

            val invalid = api.searchRepositories(ExplorerFilter(), page = 4, token = null, bookmarkedIds = emptySet())
            assertEquals(ExplorerResult.Failed(ExplorerIssue.InvalidResponse), invalid.result)
        } finally {
            api.close()
        }
    }

    @Test
    fun fetchRepoHonorsIfNoneMatchAnd304NotModified() = runTest {
        val engine = MockEngine { request ->
            assertEquals("W/\"etag-1\"", request.headers[HttpHeaders.IfNoneMatch])
            respond(
                content = "",
                status = HttpStatusCode.NotModified,
                headers = headersOf(HttpHeaders.ETag to listOf("W/\"etag-1\"")),
            )
        }
        val api = GitHubApiClient(HttpClient(engine))
        try {
            val result = api.fetchRepo("JetBrains", "kotlin", token = null, cachedEtag = "W/\"etag-1\"").result
            val outcome = assertIs<ExplorerResult.Ok<RepoDetailFetchOutcome>>(result).value
            assertEquals(RepoDetailFetchOutcome.NotModified("W/\"etag-1\""), outcome)
        } finally {
            api.close()
        }
    }

    @Test
    fun cancellationIsNotSwallowedAsNetworkFailure() = runTest {
        val engine = MockEngine { throw CancellationException("cancelled") }
        val api = GitHubApiClient(HttpClient(engine))
        try {
            assertFailsWith<CancellationException> {
                api.searchRepositories(ExplorerFilter(), page = 1, token = null, bookmarkedIds = emptySet())
            }
        } finally {
            api.close()
        }
    }

    private fun searchPayload(itemCount: Int, totalCount: Int): String {
        val items = (1..itemCount).joinToString(",") { id ->
            """
            {
              "id": $id,
              "name": "repo-$id",
              "full_name": "owner/repo-$id",
              "description": "Description $id",
              "html_url": "https://github.com/owner/repo-$id",
              "stargazers_count": ${1000 - id},
              "forks_count": 20,
              "open_issues_count": 3,
              "language": "Kotlin",
              "topics": ["kotlin-multiplatform"],
              "updated_at": "2026-12-01T10:00:00Z",
              "default_branch": "main",
              "owner": {
                "login": "owner",
                "avatar_url": "https://avatars.githubusercontent.com/u/1?v=4",
                "html_url": "https://github.com/owner"
              }
            }
            """.trimIndent()
        }
        return """{"total_count":$totalCount,"items":[$items]}"""
    }
}
