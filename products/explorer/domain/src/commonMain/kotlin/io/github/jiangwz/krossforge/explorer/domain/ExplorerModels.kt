package io.github.jiangwz.krossforge.explorer.domain

import kotlin.time.Instant

public enum class ExplorerTopic(public val queryQualifier: String) {
    KotlinMultiplatform("kotlin multiplatform"),
    ComposeMultiplatform("compose multiplatform"),
    Android("language:kotlin topic:android"),
    Kotlin("language:kotlin"),
}

public enum class ExplorerSort(public val apiValue: String) {
    Stars("stars"),
    Updated("updated"),
    Forks("forks"),
}

public enum class ExplorerTab {
    Explore,
    Bookmarks,
}

public enum class TokenPersistenceMode {
    DeviceKeystore,
    SessionMemory,
}

public data class RepoOwner(
    public val login: String,
    public val avatarUrl: String,
    public val htmlUrl: String,
)

public data class RepositorySummary(
    public val id: Long,
    public val owner: String,
    public val name: String,
    public val fullName: String,
    public val description: String?,
    public val ownerInfo: RepoOwner,
    public val stars: Int,
    public val forks: Int,
    public val openIssues: Int,
    public val language: String?,
    public val topics: List<String>,
    public val updatedAt: Instant,
    public val htmlUrl: String,
    public val isBookmarked: Boolean = false,
) {
    init {
        require(id > 0)
        require(owner.isNotBlank() && name.isNotBlank() && fullName.isNotBlank())
        require(stars >= 0 && forks >= 0 && openIssues >= 0)
    }
}

public data class RepositoryRelease(
    public val id: Long,
    public val tagName: String,
    public val name: String?,
    public val publishedAt: Instant?,
    public val isPrerelease: Boolean,
    public val htmlUrl: String,
)

public data class RepositoryContributor(
    public val id: Long,
    public val login: String,
    public val avatarUrl: String,
    public val contributions: Int,
    public val htmlUrl: String,
)

public data class RepositoryDetail(
    public val summary: RepositorySummary,
    public val defaultBranch: String,
    public val licenseName: String?,
    public val homepageUrl: String?,
    public val isArchived: Boolean,
    public val watchersCount: Int,
    public val releases: List<RepositoryRelease>,
    public val contributors: List<RepositoryContributor>,
    public val fetchedAt: Instant,
    public val partialIssue: ExplorerIssue? = null,
)

public data class RateLimitInfo(
    public val limit: Int,
    public val remaining: Int,
    public val resetAt: Instant?,
    public val authenticated: Boolean,
) {
    init {
        require(limit >= 0 && remaining >= 0)
    }
}

public data class ExplorerPage(
    public val items: List<RepositorySummary>,
    public val page: Int,
    public val hasNextPage: Boolean,
    public val totalCount: Int,
    public val fetchedAt: Instant,
    public val fromCache: Boolean = false,
)

public data class ExplorerFilter(
    public val topic: ExplorerTopic? = null,
    public val sort: ExplorerSort = ExplorerSort.Stars,
    public val searchQuery: String = "",
)

public data class TokenStatus(
    public val configured: Boolean,
    public val persistenceMode: TokenPersistenceMode,
    public val storageAvailable: Boolean,
)

public sealed interface ExplorerIssue {
    public data object Network : ExplorerIssue
    public data object Timeout : ExplorerIssue
    public data object Unauthorized : ExplorerIssue
    public data class RateLimited(public val resetAt: Instant?) : ExplorerIssue
    public data object AccessDenied : ExplorerIssue
    public data object NotFound : ExplorerIssue
    public data object InvalidResponse : ExplorerIssue
    public data class Upstream(public val statusCode: Int) : ExplorerIssue
}

public sealed interface ExplorerResult<out T> {
    public data class Ok<T>(public val value: T) : ExplorerResult<T>
    public data class Failed(public val issue: ExplorerIssue) : ExplorerResult<Nothing>
}
