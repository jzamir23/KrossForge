package io.github.jiangwz.krossforge.explorer.data

import io.github.jiangwz.krossforge.explorer.domain.RepoOwner
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Instant

internal val ExplorerJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = false
}

@Serializable
internal data class GitHubSearchResponseDto(
    @SerialName("total_count") val totalCount: Int = 0,
    val items: List<GitHubRepoDto> = emptyList(),
)

@Serializable
internal data class GitHubRepoDto(
    val id: Long,
    val name: String,
    @SerialName("full_name") val fullName: String,
    val description: String? = null,
    @SerialName("html_url") val htmlUrl: String,
    @SerialName("stargazers_count") val stargazersCount: Int = 0,
    @SerialName("forks_count") val forksCount: Int = 0,
    @SerialName("open_issues_count") val openIssuesCount: Int = 0,
    val language: String? = null,
    val topics: List<String> = emptyList(),
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("default_branch") val defaultBranch: String = "main",
    val license: GitHubLicenseDto? = null,
    val homepage: String? = null,
    val archived: Boolean = false,
    @SerialName("watchers_count") val watchersCount: Int = 0,
    val owner: GitHubOwnerDto,
)

@Serializable
internal data class GitHubOwnerDto(
    val login: String,
    @SerialName("avatar_url") val avatarUrl: String,
    @SerialName("html_url") val htmlUrl: String,
)

@Serializable
internal data class GitHubLicenseDto(
    @SerialName("spdx_id") val spdxId: String? = null,
    val name: String? = null,
)

@Serializable
internal data class GitHubReleaseDto(
    val id: Long,
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String,
)

@Serializable
internal data class GitHubContributorDto(
    val id: Long,
    val login: String,
    @SerialName("avatar_url") val avatarUrl: String,
    val contributions: Int = 0,
    @SerialName("html_url") val htmlUrl: String,
)

internal fun GitHubRepoDto.toSummary(bookmarkedIds: Set<Long>): RepositorySummary {
    val parsedUpdatedAt = parseIsoInstant(updatedAt)
    return RepositorySummary(
        id = id,
        owner = owner.login,
        name = name,
        fullName = fullName,
        description = description?.trim()?.takeIf { it.isNotEmpty() },
        ownerInfo = RepoOwner(
            login = owner.login,
            avatarUrl = owner.avatarUrl,
            htmlUrl = owner.htmlUrl,
        ),
        stars = stargazersCount.coerceAtLeast(0),
        forks = forksCount.coerceAtLeast(0),
        openIssues = openIssuesCount.coerceAtLeast(0),
        language = language?.trim()?.takeIf { it.isNotEmpty() },
        topics = topics.filter { it.isNotBlank() }.take(12),
        updatedAt = parsedUpdatedAt,
        htmlUrl = htmlUrl,
        isBookmarked = id in bookmarkedIds,
    )
}

internal fun GitHubRepoDto.toDetail(
    bookmarkedIds: Set<Long>,
    releases: List<RepositoryRelease>,
    contributors: List<RepositoryContributor>,
    fetchedAt: Instant,
): RepositoryDetail {
    val resolvedLicense = license?.spdxId?.takeIf { it.isNotBlank() && it != "NOASSERTION" }
        ?: license?.name?.takeIf { it.isNotBlank() }
    return RepositoryDetail(
        summary = toSummary(bookmarkedIds),
        defaultBranch = defaultBranch.ifBlank { "main" },
        licenseName = resolvedLicense,
        homepageUrl = homepage?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
        isArchived = archived,
        watchersCount = watchersCount.coerceAtLeast(0),
        releases = releases,
        contributors = contributors,
        fetchedAt = fetchedAt,
        partialIssue = null,
    )
}

internal fun GitHubReleaseDto.toDomain(): RepositoryRelease = RepositoryRelease(
    id = id,
    tagName = tagName,
    name = name?.trim()?.takeIf { it.isNotEmpty() },
    publishedAt = publishedAt?.let(::parseIsoInstant),
    isPrerelease = prerelease,
    htmlUrl = htmlUrl,
)

internal fun GitHubContributorDto.toDomain(): RepositoryContributor = RepositoryContributor(
    id = id,
    login = login,
    avatarUrl = avatarUrl,
    contributions = contributions.coerceAtLeast(0),
    htmlUrl = htmlUrl,
)

internal fun parseIsoInstant(raw: String): Instant = try {
    Instant.parse(raw)
} catch (error: IllegalArgumentException) {
    throw SerializationException("无效的 ISO-8601 时间格式", error)
}
