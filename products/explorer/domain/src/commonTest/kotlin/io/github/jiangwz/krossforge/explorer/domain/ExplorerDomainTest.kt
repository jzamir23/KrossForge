package io.github.jiangwz.krossforge.explorer.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class ExplorerDomainTest {
    @Test
    fun buildQueryAndCacheKeyRespectTopicSortAndSearch() {
        val base = ExplorerFilter(ExplorerTopic.KotlinMultiplatform, ExplorerSort.Stars, "")
        assertEquals("kotlin multiplatform", buildGitHubSearchQuery(base))
        assertEquals("KotlinMultiplatform|Stars|", buildFilterCacheKey(base))

        val unrestricted = ExplorerFilter(searchQuery = "  torvalds/linux  ")
        assertEquals("torvalds/linux", buildGitHubSearchQuery(unrestricted))
        assertEquals("|Stars|torvalds/linux", buildFilterCacheKey(unrestricted))
        assertEquals("stars:>=0", buildGitHubSearchQuery(ExplorerFilter()))

        val filtered = ExplorerFilter(ExplorerTopic.Android, ExplorerSort.Updated, "  Compose  ")
        assertEquals("Compose language:kotlin topic:android", buildGitHubSearchQuery(filtered))
        assertEquals("Android|Updated|compose", buildFilterCacheKey(filtered))
    }

    @Test
    fun mergeRepositoryPagesDeduplicatesAndSyncsBookmarkState() {
        val repo1 = sampleSummary(1L, "owner/one")
        val repo2 = sampleSummary(2L, "owner/two")
        val repo3 = sampleSummary(3L, "owner/three")

        val merged = mergeRepositoryPages(
            existing = listOf(repo1, repo2),
            incoming = listOf(repo2.copy(stars = 999), repo3),
            bookmarkedIds = setOf(2L, 3L),
        )
        assertEquals(listOf(1L, 2L, 3L), merged.map { it.id })
        assertEquals(listOf(false, true, true), merged.map { it.isBookmarked })
        assertEquals(100, merged[1].stars)
    }

    @Test
    fun tokenValidationRejectsInvalidPrefixesWhitespaceAndShortValues() {
        assertTrue(isValidGitHubToken("ghp_1234567890abcdef"))
        assertTrue(isValidGitHubToken("github_pat_11ABC_1234567890"))
        assertFalse(isValidGitHubToken("short"))
        assertFalse(isValidGitHubToken("Bearer ghp_1234567890abcdef"))
        assertFalse(isValidGitHubToken("ghp_12345 67890"))
        assertFalse(isValidGitHubToken("ghp_12345\n67890"))
        assertFalse(isValidGitHubToken("a".repeat(257)))
    }

    @Test
    fun countAndDateFormattingAreDeterministicInUtc() {
        assertEquals("0", formatCompactCount(-5))
        assertEquals("999", formatCompactCount(999))
        assertEquals("1k", formatCompactCount(1_000))
        assertEquals("1.2k", formatCompactCount(1_250))
        assertEquals("125k", formatCompactCount(125_400))
        assertEquals("1.5m", formatCompactCount(1_520_000))

        val instant = Instant.parse("2026-12-04T08:05:00Z")
        assertEquals("2026-12-04", formatUtcDate(instant))
        assertEquals("2026-12-04 08:05 UTC", formatUtcTime(instant))

        assertEquals(RelativeAge.JustNow, formatRelativeAge(instant, Instant.parse("2026-12-04T08:05:30Z")))
        assertEquals(RelativeAge.MinutesAgo(5), formatRelativeAge(instant, Instant.parse("2026-12-04T08:10:00Z")))
        assertEquals(RelativeAge.HoursAgo(2), formatRelativeAge(instant, Instant.parse("2026-12-04T10:05:00Z")))
        assertEquals(RelativeAge.DaysAgo(3), formatRelativeAge(instant, Instant.parse("2026-12-07T08:05:00Z")))
        assertEquals(
            RelativeAge.DateLabel("2026-12-04"),
            formatRelativeAge(instant, Instant.parse("2027-02-01T00:00:00Z")),
        )
    }

    @Test
    fun recordSearchHistoryTrimsDeduplicatesCaseInsensitivelyAndCapsLimit() {
        val step1 = recordSearchHistory(emptyList(), "  Kotlin  ")
        val step2 = recordSearchHistory(step1, "   ")
        val step3 = recordSearchHistory(step2, "Compose")
        val step4 = recordSearchHistory(step3, "Android")
        val step5 = recordSearchHistory(step4, "Ktor")
        val step6 = recordSearchHistory(step5, "SQLDelight")
        val step7 = recordSearchHistory(step6, "kmp")
        assertEquals(listOf("kmp", "SQLDelight", "Ktor", "Android", "Compose"), step7)

        val promoted = recordSearchHistory(step7, " ANDROID ")
        assertEquals(listOf("ANDROID", "kmp", "SQLDelight", "Ktor", "Compose"), promoted)
    }

    private fun sampleSummary(id: Long, fullName: String) = RepositorySummary(
        id = id,
        owner = fullName.substringBefore('/'),
        name = fullName.substringAfter('/'),
        fullName = fullName,
        description = "Sample",
        ownerInfo = RepoOwner("owner", "https://example.com/a.png", "https://github.com/owner"),
        stars = 100,
        forks = 10,
        openIssues = 2,
        language = "Kotlin",
        topics = listOf("kmp"),
        updatedAt = Instant.parse("2026-12-01T00:00:00Z"),
        htmlUrl = "https://github.com/$fullName",
    )
}
