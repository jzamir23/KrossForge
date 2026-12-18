package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerPage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerPageSize
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import io.github.jiangwz.krossforge.explorer.domain.buildGitHubSearchQuery
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLPathPart
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlin.time.Clock
import kotlin.time.Instant

internal expect fun platformHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient
internal expect fun isBrowserTransportFailure(failure: Throwable): Boolean
internal expect val sendExplicitUserAgent: Boolean

internal fun HttpClientConfig<*>.explorerHttpPolicy() {
    followRedirects = true
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = RequestTimeoutMillis
        connectTimeoutMillis = ConnectTimeoutMillis
        socketTimeoutMillis = SocketTimeoutMillis
    }
}

public fun createExplorerHttpClient(): HttpClient = platformHttpClient { explorerHttpPolicy() }

internal sealed interface RepoDetailFetchOutcome {
    data class Fresh(val dto: GitHubRepoDto, val etag: String?) : RepoDetailFetchOutcome
    data class NotModified(val etag: String?) : RepoDetailFetchOutcome
}

internal data class ApiResponse<T>(
    val result: ExplorerResult<T>,
    val rateLimit: RateLimitInfo?,
)

internal class GitHubApiClient(
    private val client: HttpClient,
    private val now: () -> Instant = { Clock.System.now() },
) {
    suspend fun searchRepositories(
        filter: ExplorerFilter,
        page: Int,
        token: String?,
        bookmarkedIds: Set<Long>,
    ): ApiResponse<ExplorerPage> = executeGet(
        url = "$GitHubApiBaseUrl/search/repositories",
        token = token,
        parameters = listOf(
            "q" to buildGitHubSearchQuery(filter),
            "sort" to filter.sort.apiValue,
            "order" to "desc",
            "per_page" to ExplorerPageSize.toString(),
            "page" to page.toString(),
        ),
    ) { _, bytes ->
        val dto = ExplorerJson.decodeFromString<GitHubSearchResponseDto>(bytes.decodeToString(throwOnInvalidSequence = true))
        val items = dto.items.map { it.toSummary(bookmarkedIds) }
        val loadedSoFar = (page - 1) * ExplorerPageSize + items.size
        val hasNext = items.size >= ExplorerPageSize && loadedSoFar < dto.totalCount && page < MaxGitHubSearchPages
        ExplorerPage(
            items = items,
            page = page,
            hasNextPage = hasNext,
            totalCount = dto.totalCount.coerceAtLeast(0),
            fetchedAt = now(),
            fromCache = false,
        )
    }

    suspend fun fetchRepo(
        owner: String,
        repo: String,
        token: String?,
        cachedEtag: String?,
    ): ApiResponse<RepoDetailFetchOutcome> {
        val path = "/repos/${owner.encodeURLPathPart()}/${repo.encodeURLPathPart()}"
        return executeGet(
            url = "$GitHubApiBaseUrl$path",
            token = token,
            ifNoneMatch = cachedEtag,
            allowNotModified = true,
        ) { response, bytes ->
            val etag = response.headers[HttpHeaders.ETag] ?: cachedEtag
            if (response.status == HttpStatusCode.NotModified) {
                RepoDetailFetchOutcome.NotModified(etag)
            } else {
                val dto = ExplorerJson.decodeFromString<GitHubRepoDto>(bytes.decodeToString(throwOnInvalidSequence = true))
                RepoDetailFetchOutcome.Fresh(dto, etag)
            }
        }
    }

    suspend fun fetchReleases(
        owner: String,
        repo: String,
        token: String?,
    ): ApiResponse<List<RepositoryRelease>> {
        val path = "/repos/${owner.encodeURLPathPart()}/${repo.encodeURLPathPart()}/releases"
        return executeGet(
            url = "$GitHubApiBaseUrl$path",
            token = token,
            parameters = listOf("per_page" to "5"),
        ) { _, bytes ->
            ExplorerJson.decodeFromString<List<GitHubReleaseDto>>(bytes.decodeToString(throwOnInvalidSequence = true))
                .map { it.toDomain() }
        }
    }

    suspend fun fetchContributors(
        owner: String,
        repo: String,
        token: String?,
    ): ApiResponse<List<RepositoryContributor>> {
        val path = "/repos/${owner.encodeURLPathPart()}/${repo.encodeURLPathPart()}/contributors"
        return executeGet(
            url = "$GitHubApiBaseUrl$path",
            token = token,
            parameters = listOf("per_page" to "8"),
        ) { _, bytes ->
            ExplorerJson.decodeFromString<List<GitHubContributorDto>>(bytes.decodeToString(throwOnInvalidSequence = true))
                .map { it.toDomain() }
        }
    }

    private suspend fun <T> executeGet(
        url: String,
        token: String?,
        parameters: List<Pair<String, String>> = emptyList(),
        ifNoneMatch: String? = null,
        allowNotModified: Boolean = false,
        decode: (HttpResponse, ByteArray) -> T,
    ): ApiResponse<T> {
        val outcome = runCatching {
            client.prepareGet(url) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header("X-GitHub-Api-Version", "2022-11-28")
                if (sendExplicitUserAgent) {
                    header(HttpHeaders.UserAgent, "KrossForge-Explorer")
                }
                if (!token.isNullOrBlank()) {
                    bearerAuth(token)
                }
                if (!ifNoneMatch.isNullOrBlank()) {
                    header(HttpHeaders.IfNoneMatch, ifNoneMatch)
                }
                for ((key, value) in parameters) {
                    parameter(key, value)
                }
            }.execute { response ->
                handleResponse(response, token != null, allowNotModified, decode)
            }
        }
        val failure = outcome.exceptionOrNull() ?: return outcome.getOrThrow()
        currentCoroutineContext().ensureActive()
        if (failure is CancellationException) throw failure
        if (failure is IOException || isBrowserTransportFailure(failure)) {
            return ApiResponse(ExplorerResult.Failed(classifyTransportFailure(failure)), null)
        }
        throw failure
    }

    private suspend fun <T> handleResponse(
        response: HttpResponse,
        authenticated: Boolean,
        allowNotModified: Boolean,
        decode: (HttpResponse, ByteArray) -> T,
    ): ApiResponse<T> {
        val rateLimit = parseRateLimitHeader(response, authenticated)
        val issue = mapHttpStatusToIssue(response.status.value, rateLimit, allowNotModified)
        if (issue != null) {
            return ApiResponse(ExplorerResult.Failed(issue), rateLimit)
        }
        if (response.status == HttpStatusCode.NotModified) {
            return ApiResponse(ExplorerResult.Ok(decode(response, ByteArray(0))), rateLimit)
        }
        val bytes = response.bodyAsChannel().readBuffer(MaxResponseBytes + 1).readByteArray()
        if (bytes.size > MaxResponseBytes) {
            return ApiResponse(ExplorerResult.Failed(ExplorerIssue.InvalidResponse), rateLimit)
        }
        val decoded = withContext(Dispatchers.Default) { decodePayloadSafely(response, bytes, decode) }
        return ApiResponse(decoded, rateLimit)
    }

    fun close() {
        client.close()
    }
}

private fun <T> decodePayloadSafely(
    response: HttpResponse,
    bytes: ByteArray,
    decode: (HttpResponse, ByteArray) -> T,
): ExplorerResult<T> = try {
    ExplorerResult.Ok(decode(response, bytes))
} catch (_: SerializationException) {
    ExplorerResult.Failed(ExplorerIssue.InvalidResponse)
} catch (_: CharacterCodingException) {
    ExplorerResult.Failed(ExplorerIssue.InvalidResponse)
} catch (_: IllegalArgumentException) {
    ExplorerResult.Failed(ExplorerIssue.InvalidResponse)
}

private fun mapHttpStatusToIssue(
    statusCode: Int,
    rateLimit: RateLimitInfo?,
    allowNotModified: Boolean,
): ExplorerIssue? = when {
    statusCode == 200 -> null
    allowNotModified && statusCode == 304 -> null
    statusCode == 401 -> ExplorerIssue.Unauthorized
    statusCode == 429 -> ExplorerIssue.RateLimited(rateLimit?.resetAt)
    statusCode == 403 && rateLimit?.remaining == 0 -> ExplorerIssue.RateLimited(rateLimit.resetAt)
    statusCode == 403 -> ExplorerIssue.AccessDenied
    statusCode == 404 -> ExplorerIssue.NotFound
    else -> ExplorerIssue.Upstream(statusCode)
}

private fun parseRateLimitHeader(response: HttpResponse, authenticated: Boolean): RateLimitInfo? {
    val limit = response.headers["X-RateLimit-Limit"]?.toIntOrNull() ?: return null
    val remaining = response.headers["X-RateLimit-Remaining"]?.toIntOrNull() ?: return null
    val resetEpoch = response.headers["X-RateLimit-Reset"]?.toLongOrNull()
    val resetAt = resetEpoch?.takeIf { it > 0L }?.let(Instant::fromEpochSeconds)
    return RateLimitInfo(
        limit = limit.coerceAtLeast(0),
        remaining = remaining.coerceAtLeast(0),
        resetAt = resetAt,
        authenticated = authenticated,
    )
}

private fun classifyTransportFailure(failure: Throwable): ExplorerIssue = when (failure) {
    is ConnectTimeoutException, is SocketTimeoutException, is HttpRequestTimeoutException -> ExplorerIssue.Timeout
    else -> ExplorerIssue.Network
}

private const val GitHubApiBaseUrl = "https://api.github.com"
private const val RequestTimeoutMillis = 15_000L
private const val ConnectTimeoutMillis = 5_000L
private const val SocketTimeoutMillis = 12_000L
private const val MaxResponseBytes = 4L * 1024 * 1024
private const val MaxGitHubSearchPages = 50
