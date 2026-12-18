package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.explorer.domain.RepoOwner
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlin.time.Instant

@Serializable
internal data class CachedOwnerDto(
    val login: String,
    val avatarUrl: String,
    val htmlUrl: String,
)

@Serializable
internal data class CachedSummaryDto(
    val id: Long,
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String? = null,
    val ownerInfo: CachedOwnerDto,
    val stars: Int,
    val forks: Int,
    val openIssues: Int,
    val language: String? = null,
    val topics: List<String> = emptyList(),
    val updatedAtEpochSeconds: Long,
    val htmlUrl: String,
)

@Serializable
internal data class CachedReleaseDto(
    val id: Long,
    val tagName: String,
    val name: String? = null,
    val publishedAtEpochSeconds: Long? = null,
    val isPrerelease: Boolean = false,
    val htmlUrl: String,
)

@Serializable
internal data class CachedContributorDto(
    val id: Long,
    val login: String,
    val avatarUrl: String,
    val contributions: Int,
    val htmlUrl: String,
)

@Serializable
internal data class CachedDetailDto(
    val summary: CachedSummaryDto,
    val defaultBranch: String,
    val licenseName: String? = null,
    val homepageUrl: String? = null,
    val isArchived: Boolean = false,
    val watchersCount: Int = 0,
    val releases: List<CachedReleaseDto> = emptyList(),
    val contributors: List<CachedContributorDto> = emptyList(),
    val fetchedAtEpochSeconds: Long,
)

internal data class CachedDetailRecord(
    val detail: RepositoryDetail,
    val etag: String?,
)

internal interface ExplorerLocalDataSource {
    fun observeBookmarks(): Flow<List<RepositorySummary>>
    fun observeBookmarkedIds(): Flow<Set<Long>>

    suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary>
    suspend fun saveCachedRepositories(queryKey: String, items: List<RepositorySummary>, cachedAt: Instant)

    suspend fun getCachedDetail(fullName: String): CachedDetailRecord?
    suspend fun saveCachedDetail(detail: RepositoryDetail, etag: String?)

    suspend fun toggleBookmark(summary: RepositorySummary, now: Instant): Boolean

    fun close()
}

internal fun RepositorySummary.toCachedDto(): CachedSummaryDto = CachedSummaryDto(
    id = id,
    owner = owner,
    name = name,
    fullName = fullName,
    description = description,
    ownerInfo = CachedOwnerDto(ownerInfo.login, ownerInfo.avatarUrl, ownerInfo.htmlUrl),
    stars = stars,
    forks = forks,
    openIssues = openIssues,
    language = language,
    topics = topics,
    updatedAtEpochSeconds = updatedAt.epochSeconds,
    htmlUrl = htmlUrl,
)

internal fun CachedSummaryDto.toDomain(bookmarked: Boolean): RepositorySummary = RepositorySummary(
    id = id,
    owner = owner,
    name = name,
    fullName = fullName,
    description = description,
    ownerInfo = RepoOwner(ownerInfo.login, ownerInfo.avatarUrl, ownerInfo.htmlUrl),
    stars = stars,
    forks = forks,
    openIssues = openIssues,
    language = language,
    topics = topics,
    updatedAt = Instant.fromEpochSeconds(updatedAtEpochSeconds),
    htmlUrl = htmlUrl,
    isBookmarked = bookmarked,
)

internal fun RepositoryDetail.toCachedDto(): CachedDetailDto = CachedDetailDto(
    summary = summary.toCachedDto(),
    defaultBranch = defaultBranch,
    licenseName = licenseName,
    homepageUrl = homepageUrl,
    isArchived = isArchived,
    watchersCount = watchersCount,
    releases = releases.map {
        CachedReleaseDto(
            id = it.id,
            tagName = it.tagName,
            name = it.name,
            publishedAtEpochSeconds = it.publishedAt?.epochSeconds,
            isPrerelease = it.isPrerelease,
            htmlUrl = it.htmlUrl,
        )
    },
    contributors = contributors.map {
        CachedContributorDto(it.id, it.login, it.avatarUrl, it.contributions, it.htmlUrl)
    },
    fetchedAtEpochSeconds = fetchedAt.epochSeconds,
)

internal fun CachedDetailDto.toDomain(bookmarked: Boolean): RepositoryDetail = RepositoryDetail(
    summary = summary.toDomain(bookmarked),
    defaultBranch = defaultBranch,
    licenseName = licenseName,
    homepageUrl = homepageUrl,
    isArchived = isArchived,
    watchersCount = watchersCount,
    releases = releases.map {
        RepositoryRelease(
            id = it.id,
            tagName = it.tagName,
            name = it.name,
            publishedAt = it.publishedAtEpochSeconds?.let(Instant::fromEpochSeconds),
            isPrerelease = it.isPrerelease,
            htmlUrl = it.htmlUrl,
        )
    },
    contributors = contributors.map {
        RepositoryContributor(it.id, it.login, it.avatarUrl, it.contributions, it.htmlUrl)
    },
    fetchedAt = Instant.fromEpochSeconds(fetchedAtEpochSeconds),
    partialIssue = null,
)

internal fun encodeCachedSummary(summary: RepositorySummary): String =
    ExplorerJson.encodeToString(summary.toCachedDto())

internal fun decodeCachedSummary(json: String, bookmarked: Boolean): RepositorySummary =
    ExplorerJson.decodeFromString<CachedSummaryDto>(json).toDomain(bookmarked)

internal fun encodeCachedDetail(detail: RepositoryDetail): String =
    ExplorerJson.encodeToString(detail.toCachedDto())

internal fun decodeCachedDetail(json: String, bookmarked: Boolean): RepositoryDetail =
    ExplorerJson.decodeFromString<CachedDetailDto>(json).toDomain(bookmarked)
