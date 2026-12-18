package io.github.jiangwz.krossforge.showcase.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import io.github.jiangwz.krossforge.explorer.domain.formatCompactCount
import io.github.jiangwz.krossforge.explorer.domain.formatUtcDate
import io.github.jiangwz.krossforge.explorer.domain.formatUtcTime
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.showcase.SectionCard
import io.github.jiangwz.krossforge.showcase.appStringResource
import io.github.jiangwz.krossforge.showcase.resources.*
import io.github.jiangwz.krossforge.showcase.showcaseLayout
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExplorerDetailScreen(
    owner: String,
    repo: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExplorerDetailViewModel = koinViewModel(key = "$owner/$repo") { parametersOf(owner, repo) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pullState = rememberPullToRefreshState()
    val threshold = PullToRefreshDefaults.PositionalThreshold
    val canRefresh = !state.isLoading && !state.isRefreshing

    Surface(
        modifier = modifier.fillMaxSize().testTag("explorer-detail-screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().clipToBounds()
                .pullToRefresh(
                    isRefreshing = state.isRefreshing,
                    state = pullState,
                    enabled = canRefresh || state.isRefreshing,
                    threshold = threshold,
                    onRefresh = { if (canRefresh) viewModel.refresh() },
                ),
        ) {
            val layout = showcaseLayout(maxWidth, LocalDensity.current.fontScale)
            val page = Modifier.align(Alignment.TopCenter).widthIn(max = layout.contentWidth)
            ExplorerPullHint(
                pullState = pullState,
                refreshing = state.isRefreshing,
                tag = "detail-pull-hint",
                modifier = page.fillMaxWidth().padding(horizontal = layout.horizontalPadding),
            )
            Column(
                page.fillMaxSize()
                    .offset {
                        IntOffset(0, (threshold.roundToPx() * pullState.distanceFraction).roundToInt().coerceAtLeast(0))
                    }
                    .background(MaterialTheme.colorScheme.background),
            ) {
                DetailTopBar(
                    isBookmarked = state.detail?.summary?.isBookmarked == true,
                    hasDetail = state.detail != null,
                    refreshEnabled = canRefresh,
                    onBack = onBack,
                    onToggleBookmark = viewModel::toggleBookmark,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = layout.horizontalPadding),
                )
                if (state.isLoading || state.isRefreshing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.matchParentSize().testTag("detail-list"),
                        contentPadding = PaddingValues(
                            horizontal = layout.horizontalPadding,
                            vertical = KrossForgeSpacing.medium,
                        ),
                        verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
                    ) {
                        item("detail-body") {
                            DetailBodyContent(
                                state = state,
                                useTwoColumns = layout.useTwoColumns,
                                onRetry = viewModel::refresh,
                            )
                        }
                    }
                    io.github.jiangwz.krossforge.showcase.ShowcaseLazyListScrollbar(
                        listState = listState,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailTopBar(
    isBookmarked: Boolean,
    hasDetail: Boolean,
    refreshEnabled: Boolean,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(top = KrossForgeSpacing.extraSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack, modifier = Modifier.testTag("detail-back")) {
            Text(appStringResource(Res.string.explorer_back))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
            if (hasDetail) {
                OutlinedButton(onClick = onToggleBookmark, modifier = Modifier.testTag("detail-bookmark")) {
                    Text(
                        appStringResource(
                            if (isBookmarked) Res.string.explorer_bookmark_remove
                            else Res.string.explorer_bookmark_add,
                        ),
                    )
                }
            }
            TextButton(
                onClick = onRefresh,
                enabled = refreshEnabled,
                modifier = Modifier.testTag("detail-refresh"),
            ) {
                Text(appStringResource(Res.string.explorer_refresh))
            }
        }
    }
}

@Composable
private fun DetailBodyContent(
    state: ExplorerDetailUiState,
    useTwoColumns: Boolean,
    onRetry: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium)) {
        if (state.showingCachedData) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Text(
                    text = appStringResource(Res.string.explorer_cache_banner),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(KrossForgeSpacing.medium),
                )
            }
        }
        state.issue?.let { issue ->
            IssueBanner(issue = issue, onRetry = onRetry)
        }
        val detail = state.detail
        if (detail == null) {
            if (state.isLoading) {
                SectionCard("${state.owner}/${state.repo}") {
                    Text(appStringResource(Res.string.explorer_detail_loading))
                }
            } else if (state.issue == null) {
                Button(onClick = onRetry) { Text(appStringResource(Res.string.explorer_retry)) }
            }
            return@Column
        }
        detail.partialIssue?.let { partial ->
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("detail-partial-notice"),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ) {
                Text(
                    text = appStringResource(Res.string.explorer_detail_partial_notice, issueMessage(partial)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(KrossForgeSpacing.medium),
                )
            }
        }
        DetailHeadingCard(detail)
        if (!useTwoColumns) {
            DetailOverviewCard(detail)
            DetailReleasesCard(detail.releases)
            DetailContributorsCard(detail.contributors)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.large),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
                ) {
                    DetailOverviewCard(detail)
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
                ) {
                    DetailReleasesCard(detail.releases)
                    DetailContributorsCard(detail.contributors)
                }
            }
        }
    }
}

@Composable
private fun DetailHeadingCard(detail: RepositoryDetail) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RepoAvatar(
            avatarUrl = detail.summary.ownerInfo.avatarUrl,
            ownerLogin = detail.summary.owner,
            size = 56.dp,
        )
        Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall)) {
            Text(
                text = detail.summary.fullName,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag("detail-title"),
            )
            Text(
                text = appStringResource(Res.string.explorer_detail_fetched_at, formatUtcTime(detail.fetchedAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailOverviewCard(detail: RepositoryDetail) {
    SectionCard(appStringResource(Res.string.explorer_detail_overview)) {
        if (!detail.summary.description.isNullOrBlank()) {
            Text(detail.summary.description.orEmpty(), style = MaterialTheme.typography.bodyLarge)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
        ) {
            MetaTag("${appStringResource(Res.string.explorer_detail_stats_stars)}: ${formatCompactCount(detail.summary.stars)}")
            MetaTag("${appStringResource(Res.string.explorer_detail_stats_forks)}: ${formatCompactCount(detail.summary.forks)}")
            MetaTag(
                "${appStringResource(Res.string.explorer_detail_stats_issues)}: ${formatCompactCount(detail.summary.openIssues)}",
            )
            MetaTag(
                "${appStringResource(Res.string.explorer_detail_stats_watchers)}: ${formatCompactCount(detail.watchersCount)}",
            )
        }
        Text(
            text = appStringResource(Res.string.explorer_detail_branch, detail.defaultBranch),
            style = MaterialTheme.typography.bodyMedium,
        )
        val licenseLabel = detail.licenseName ?: appStringResource(Res.string.explorer_detail_license_none)
        Text(
            text = appStringResource(Res.string.explorer_detail_license, licenseLabel),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (detail.isArchived) {
            Text(
                text = appStringResource(Res.string.explorer_detail_archived),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (detail.summary.topics.isNotEmpty()) {
            Text(appStringResource(Res.string.explorer_detail_topics), style = MaterialTheme.typography.titleSmall)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
                verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall),
            ) {
                detail.summary.topics.forEach { topic -> MetaTag(topic) }
            }
        }
    }
}

@Composable
private fun DetailReleasesCard(releases: List<RepositoryRelease>) {
    SectionCard(appStringResource(Res.string.explorer_detail_releases)) {
        if (releases.isEmpty()) {
            Text(
                text = appStringResource(Res.string.explorer_detail_releases_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        releases.forEach { release ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = release.name ?: release.tagName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = listOfNotNull(
                        release.tagName,
                        release.publishedAt?.let(::formatUtcDate),
                    ).joinToString(" · ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (release.isPrerelease) {
                    MetaTag(appStringResource(Res.string.explorer_detail_prerelease))
                }
            }
        }
    }
}

@Composable
private fun DetailContributorsCard(contributors: List<RepositoryContributor>) {
    SectionCard(appStringResource(Res.string.explorer_detail_contributors)) {
        if (contributors.isEmpty()) {
            Text(
                text = appStringResource(Res.string.explorer_detail_contributors_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        contributors.forEach { contributor ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RepoAvatar(avatarUrl = contributor.avatarUrl, ownerLogin = contributor.login, size = 36.dp)
                Text(
                    text = contributor.login,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = appStringResource(
                        Res.string.explorer_detail_contributions_format,
                        contributor.contributions,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
