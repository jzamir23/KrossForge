package io.github.jiangwz.krossforge.showcase.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSort
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTopic
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RelativeAge
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.TokenPersistenceMode
import io.github.jiangwz.krossforge.explorer.domain.TokenStatus
import io.github.jiangwz.krossforge.explorer.domain.formatCompactCount
import io.github.jiangwz.krossforge.explorer.domain.formatRelativeAge
import io.github.jiangwz.krossforge.explorer.domain.formatUtcTime
import io.github.jiangwz.krossforge.explorer.domain.isValidGitHubToken
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.showcase.appStringResource
import io.github.jiangwz.krossforge.showcase.resources.*
import kotlin.time.Clock

@Composable
internal fun RepoAvatar(
    avatarUrl: String,
    ownerLogin: String,
    size: Dp = 44.dp,
) {
    var hasLoaded by remember(avatarUrl) { mutableStateOf(false) }
    val initial = ownerLogin.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (!hasLoaded) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        AsyncImage(
            model = avatarUrl,
            contentDescription = ownerLogin,
            contentScale = ContentScale.Crop,
            onState = { state -> hasLoaded = state is AsyncImagePainter.State.Success },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExplorerPullHint(
    pullState: PullToRefreshState,
    refreshing: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
) {
    val hint by remember(pullState, refreshing) {
        derivedStateOf {
            when {
                refreshing -> Res.string.explorer_pull_hint_refreshing
                pullState.distanceFraction >= 1f -> Res.string.explorer_pull_hint_release
                pullState.distanceFraction > 0.05f -> Res.string.explorer_pull_hint_pull
                else -> null
            }
        }
    }
    val textRes = hint ?: return
    Text(
        text = appStringResource(textRes),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
            .padding(vertical = KrossForgeSpacing.small)
            .testTag(tag),
    )
}

@Composable
internal fun IssueBanner(
    issue: ExplorerIssue,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(KrossForgeSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = issueMessage(issue),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text(appStringResource(Res.string.explorer_retry))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RepositoryListItem(
    repo: RepositorySummary,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("repo-item-${repo.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KrossForgeSpacing.medium),
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
            verticalAlignment = Alignment.Top,
        ) {
            RepoAvatar(avatarUrl = repo.ownerInfo.avatarUrl, ownerLogin = repo.owner)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = repo.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onToggleBookmark,
                        modifier = Modifier.testTag("repo-bookmark-${repo.id}"),
                    ) {
                        Text(
                            appStringResource(
                                if (repo.isBookmarked) Res.string.explorer_bookmark_remove
                                else Res.string.explorer_bookmark_add,
                            ),
                        )
                    }
                }
                if (!repo.description.isNullOrBlank()) {
                    Text(
                        text = repo.description.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
                    verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall),
                ) {
                    repo.language?.let { MetaTag(it) }
                    MetaTag("★ ${formatCompactCount(repo.stars)}")
                    MetaTag("⑂ ${formatCompactCount(repo.forks)}")
                    MetaTag(relativeUpdatedText(repo))
                }
            }
        }
    }
}

@Composable
internal fun MetaTag(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = KrossForgeSpacing.small, vertical = 2.dp),
        )
    }
}

@Composable
internal fun TokenDialog(
    tokenStatus: TokenStatus,
    rateLimit: RateLimitInfo?,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val valid = isValidGitHubToken(draft.trim())

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("explorer-token-dialog"),
        title = { Text(appStringResource(Res.string.explorer_token_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
                Text(
                    appStringResource(Res.string.explorer_token_dialog_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = appStringResource(tokenStorageTextRes(tokenStatus)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rateLimit != null) {
                    Text(
                        text = appStringResource(
                            Res.string.explorer_rate_limit_format,
                            rateLimit.remaining,
                            rateLimit.limit,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (tokenStatus.configured) {
                    Text(
                        text = appStringResource(Res.string.explorer_token_configured),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(appStringResource(Res.string.explorer_token_input_label)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    isError = draft.isNotEmpty() && !valid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("explorer-token-input"),
                )
                if (draft.isNotEmpty() && !valid) {
                    Text(
                        text = appStringResource(Res.string.explorer_token_validation_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft.trim()) },
                enabled = valid,
                modifier = Modifier.testTag("explorer-token-save"),
            ) {
                Text(appStringResource(Res.string.explorer_token_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
                if (tokenStatus.configured) {
                    OutlinedButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("explorer-token-clear"),
                    ) {
                        Text(appStringResource(Res.string.explorer_token_clear))
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("explorer-token-close"),
                ) {
                    Text(appStringResource(Res.string.explorer_dialog_close))
                }
            }
        },
    )
}

@Composable
internal fun issueMessage(issue: ExplorerIssue): String = when (issue) {
    ExplorerIssue.Network -> appStringResource(Res.string.explorer_issue_network)
    ExplorerIssue.Timeout -> appStringResource(Res.string.explorer_issue_timeout)
    ExplorerIssue.Unauthorized -> appStringResource(Res.string.explorer_issue_unauthorized)
    is ExplorerIssue.RateLimited -> {
        val reset = issue.resetAt
        if (reset != null) {
            appStringResource(Res.string.explorer_issue_rate_limited_reset, formatUtcTime(reset))
        } else {
            appStringResource(Res.string.explorer_issue_rate_limited)
        }
    }

    ExplorerIssue.AccessDenied -> appStringResource(Res.string.explorer_issue_access_denied)
    ExplorerIssue.NotFound -> appStringResource(Res.string.explorer_issue_not_found)
    ExplorerIssue.InvalidResponse -> appStringResource(Res.string.explorer_issue_invalid_response)
    is ExplorerIssue.Upstream -> appStringResource(Res.string.explorer_issue_upstream, issue.statusCode)
}

@Composable
internal fun relativeUpdatedText(repo: RepositorySummary): String =
    when (val age = formatRelativeAge(repo.updatedAt, Clock.System.now())) {
        RelativeAge.JustNow -> appStringResource(Res.string.explorer_updated_just_now)
        is RelativeAge.MinutesAgo -> appStringResource(Res.string.explorer_updated_minutes_ago, age.minutes)
        is RelativeAge.HoursAgo -> appStringResource(Res.string.explorer_updated_hours_ago, age.hours)
        is RelativeAge.DaysAgo -> appStringResource(Res.string.explorer_updated_days_ago, age.days)
        is RelativeAge.DateLabel -> appStringResource(Res.string.explorer_updated_on_date, age.yyyyMmDd)
    }

internal fun topicLabelRes(topic: ExplorerTopic) = when (topic) {
    ExplorerTopic.KotlinMultiplatform -> Res.string.explorer_topic_kmp
    ExplorerTopic.ComposeMultiplatform -> Res.string.explorer_topic_compose
    ExplorerTopic.Android -> Res.string.explorer_topic_android
    ExplorerTopic.Kotlin -> Res.string.explorer_topic_kotlin
}

internal fun sortLabelRes(sort: ExplorerSort) = when (sort) {
    ExplorerSort.Stars -> Res.string.explorer_sort_stars
    ExplorerSort.Updated -> Res.string.explorer_sort_updated
    ExplorerSort.Forks -> Res.string.explorer_sort_forks
}

private fun tokenStorageTextRes(status: TokenStatus) = when {
    status.persistenceMode == TokenPersistenceMode.SessionMemory && !status.storageAvailable ->
        Res.string.explorer_token_storage_unavailable
    status.persistenceMode == TokenPersistenceMode.DeviceKeystore ->
        Res.string.explorer_token_storage_device
    else -> Res.string.explorer_token_storage_memory
}
