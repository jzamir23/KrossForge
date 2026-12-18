package io.github.jiangwz.krossforge.explorer.domain

import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

public const val ExplorerPageSize: Int = 20
public const val ExplorerSearchHistoryLimit: Int = 5

public sealed interface RelativeAge {
    public data object JustNow : RelativeAge
    public data class MinutesAgo(public val minutes: Int) : RelativeAge
    public data class HoursAgo(public val hours: Int) : RelativeAge
    public data class DaysAgo(public val days: Int) : RelativeAge
    public data class DateLabel(public val yyyyMmDd: String) : RelativeAge
}

public fun buildGitHubSearchQuery(filter: ExplorerFilter): String {
    val trimmed = filter.searchQuery.trim()
    val qualifier = filter.topic?.queryQualifier ?: return trimmed.ifEmpty {
        // GitHub 要求 q 非空；无关键词时按当前排序浏览所有星数的仓库。
        "stars:>=0"
    }
    return if (trimmed.isEmpty()) qualifier else "$trimmed $qualifier"
}

public fun buildFilterCacheKey(filter: ExplorerFilter): String =
    "${filter.topic?.name.orEmpty()}|${filter.sort.name}|${filter.searchQuery.trim().lowercase()}"

/** 规范化并记录最近搜索关键词，按大小写无关去重且最多保留 [limit] 条。 */
public fun recordSearchHistory(
    existing: List<String>,
    rawQuery: String,
    limit: Int = ExplorerSearchHistoryLimit,
): List<String> {
    if (limit <= 0) return emptyList()
    val query = rawQuery.trim()
    if (query.isEmpty()) return existing.take(limit)
    val deduplicated = existing.asSequence()
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.equals(query, ignoreCase = true) }
        .toList()
    return (listOf(query) + deduplicated).take(limit)
}

/** 合并前后两页列表，按仓库 ID 去重并同步最新收藏状态。 */
public fun mergeRepositoryPages(
    existing: List<RepositorySummary>,
    incoming: List<RepositorySummary>,
    bookmarkedIds: Set<Long>,
): List<RepositorySummary> {
    val seen = HashSet<Long>(existing.size + incoming.size)
    val merged = ArrayList<RepositorySummary>(existing.size + incoming.size)
    for (item in existing) {
        if (seen.add(item.id)) {
            merged.add(item.copy(isBookmarked = item.id in bookmarkedIds))
        }
    }
    for (item in incoming) {
        if (seen.add(item.id)) {
            merged.add(item.copy(isBookmarked = item.id in bookmarkedIds))
        }
    }
    return merged
}

public fun applyBookmarkState(
    items: List<RepositorySummary>,
    bookmarkedIds: Set<Long>,
): List<RepositorySummary> = items.map { item ->
    val bookmarked = item.id in bookmarkedIds
    if (item.isBookmarked == bookmarked) item else item.copy(isBookmarked = bookmarked)
}

/** 校验纯 GitHub Personal Access Token，拒绝 Bearer 前缀、空白及控制字符。 */
public fun isValidGitHubToken(rawToken: String): Boolean {
    if (rawToken.length !in 10..256) return false
    if (rawToken.startsWith("Bearer ", ignoreCase = true)) return false
    return rawToken.all { ch -> ch in '!'..'~' }
}

public fun formatCompactCount(count: Int): String = when {
    count < 0 -> "0"
    count < 1_000 -> count.toString()
    count < 1_000_000 -> formatScaled(count, 1_000, "k")
    else -> formatScaled(count, 1_000_000, "m")
}

private fun formatScaled(value: Int, unit: Int, suffix: String): String {
    val tenths = (value * 10L) / unit
    val whole = tenths / 10
    val frac = tenths % 10
    return if (frac == 0L || whole >= 100) "$whole$suffix" else "$whole.$frac$suffix"
}

public fun formatUtcDate(instant: Instant): String {
    val date = instant.toLocalDateTime(TimeZone.UTC).date
    val month = date.month.number.toString().padStart(2, '0')
    val day = date.day.toString().padStart(2, '0')
    return "${date.year}-$month-$day"
}

public fun formatUtcTime(instant: Instant): String {
    val dt = instant.toLocalDateTime(TimeZone.UTC)
    val month = dt.month.number.toString().padStart(2, '0')
    val day = dt.day.toString().padStart(2, '0')
    val hour = dt.hour.toString().padStart(2, '0')
    val minute = dt.minute.toString().padStart(2, '0')
    return "${dt.year}-$month-$day $hour:$minute UTC"
}

public fun formatRelativeAge(updatedAt: Instant, now: Instant): RelativeAge {
    val seconds = (now - updatedAt).inWholeSeconds
    return when {
        seconds < 60 -> RelativeAge.JustNow
        seconds < 3_600 -> RelativeAge.MinutesAgo((seconds / 60).toInt())
        seconds < 86_400 -> RelativeAge.HoursAgo((seconds / 3_600).toInt())
        seconds < 30 * 86_400L -> RelativeAge.DaysAgo((seconds / 86_400).toInt())
        else -> RelativeAge.DateLabel(formatUtcDate(updatedAt))
    }
}
