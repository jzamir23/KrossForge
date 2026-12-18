package io.github.jiangwz.krossforge.showcase.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerSort
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTab
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTopic
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.formatCompactCount
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.showcase.SectionCard
import io.github.jiangwz.krossforge.showcase.appStringResource
import io.github.jiangwz.krossforge.showcase.resources.*
import io.github.jiangwz.krossforge.showcase.showcaseLayout
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt

private const val ExplorerFiltersItemIndex = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExplorerListScreen(
    onBack: () -> Unit,
    onOpenDetail: (owner: String, repo: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExplorerListViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showTokenDialog by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()
    val threshold = PullToRefreshDefaults.PositionalThreshold
    val canRefresh = state.tab == ExplorerTab.Explore && !state.isInitialLoading && !state.isRefreshing
    val nonImeSafeDrawing = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val imeExtraBottom = WindowInsets.ime.exclude(nonImeSafeDrawing).asPaddingValues().calculateBottomPadding()

    AutoLoadNextPageEffect(state = state, listState = listState, onLoadMore = viewModel::loadNextPage)
    KeepSearchFieldAboveImeEffect(
        enabled = state.tab == ExplorerTab.Explore && searchFocused,
        imeVisible = imeExtraBottom > 0.dp,
        listState = listState,
    )
    ExplorerTokenDialogHost(
        visible = showTokenDialog,
        state = state,
        onSaveToken = { token -> viewModel.saveToken(token) { saved -> if (saved) showTokenDialog = false } },
        onClearToken = {
            viewModel.clearToken()
            showTokenDialog = false
        },
        onDismiss = { showTokenDialog = false },
    )

    Surface(
        modifier = modifier.fillMaxSize().testTag("explorer-list-screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(
            // 软键盘内边距只加在列表底部，避免横屏或短屏弹出键盘时裁剪并卸载获焦的搜索框项。
            Modifier.fillMaxSize().windowInsetsPadding(nonImeSafeDrawing).clipToBounds()
                .pullToRefresh(
                    isRefreshing = state.isRefreshing,
                    state = pullState,
                    enabled = canRefresh || state.isRefreshing,
                    threshold = threshold,
                    onRefresh = { if (canRefresh) viewModel.refresh(asPullRefresh = true) },
                ),
        ) {
            val layout = showcaseLayout(maxWidth, LocalDensity.current.fontScale)
            val page = Modifier.align(Alignment.TopCenter).widthIn(max = layout.contentWidth)
            ExplorerPullHint(
                pullState = pullState,
                refreshing = state.isRefreshing,
                tag = "explorer-pull-hint",
                modifier = page.fillMaxWidth().padding(horizontal = layout.horizontalPadding),
            )
            Column(
                page.fillMaxSize()
                    .offset {
                        IntOffset(0, (threshold.roundToPx() * pullState.distanceFraction).roundToInt().coerceAtLeast(0))
                    }
                    .background(MaterialTheme.colorScheme.background),
            ) {
                ExplorerTopBar(
                    tokenConfigured = state.tokenStatus.configured,
                    refreshEnabled = state.tab == ExplorerTab.Explore && !state.isRefreshing,
                    onBack = onBack,
                    onOpenToken = { showTokenDialog = true },
                    onRefresh = { viewModel.refresh(asPullRefresh = false) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = layout.horizontalPadding),
                )
                if (state.isInitialLoading || state.isRefreshing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.matchParentSize().testTag("explorer-list"),
                        contentPadding = PaddingValues(
                            start = layout.horizontalPadding,
                            top = KrossForgeSpacing.medium,
                            end = layout.horizontalPadding,
                            bottom = KrossForgeSpacing.medium + imeExtraBottom,
                        ),
                        verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
                    ) {
                        explorerHeaderAndTabs(
                            state = state,
                            onSelectTab = { tab ->
                                if (tab != ExplorerTab.Explore) searchFocused = false
                                viewModel.selectTab(tab)
                            },
                        )
                        if (state.tab == ExplorerTab.Explore) {
                            item("filters") {
                                ExplorerFilterCard(
                                    state = state,
                                    onSearchDraftChange = viewModel::updateSearchDraft,
                                    onApplyFilter = viewModel::applyFilter,
                                    onSubmitSearch = viewModel::submitSearch,
                                    onSearchFocusChanged = { searchFocused = it },
                                )
                            }
                            explorerStatusBanners(
                                state = state,
                                onRetry = { viewModel.refresh(asPullRefresh = false) },
                            )
                        }
                        explorerListEntries(
                            state = state,
                            onOpenDetail = onOpenDetail,
                            onToggleBookmark = viewModel::toggleBookmark,
                            onLoadMore = viewModel::loadNextPage,
                        )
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
private fun AutoLoadNextPageEffect(
    state: ExplorerListUiState,
    listState: LazyListState,
    onLoadMore: () -> Unit,
) {
    val autoLoadEnabled = state.canAutoLoadNextPage()
    LaunchedEffect(autoLoadEnabled, listState) {
        if (!autoLoadEnabled) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd) onLoadMore()
        }
    }
}

private fun ExplorerListUiState.canAutoLoadNextPage(): Boolean {
    if (tab != ExplorerTab.Explore || !hasNextPage) return false
    return !isLoadingMore && issue == null
}

@Composable
private fun KeepSearchFieldAboveImeEffect(
    enabled: Boolean,
    imeVisible: Boolean,
    listState: LazyListState,
) {
    LaunchedEffect(enabled, imeVisible, listState) {
        if (enabled && imeVisible && listState.firstVisibleItemIndex < ExplorerFiltersItemIndex) {
            listState.animateScrollToItem(ExplorerFiltersItemIndex)
        }
    }
}

@Composable
private fun ExplorerTokenDialogHost(
    visible: Boolean,
    state: ExplorerListUiState,
    onSaveToken: (String) -> Unit,
    onClearToken: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    TokenDialog(
        tokenStatus = state.tokenStatus,
        rateLimit = state.rateLimit,
        onSave = onSaveToken,
        onClear = onClearToken,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ExplorerTopBar(
    tokenConfigured: Boolean,
    refreshEnabled: Boolean,
    onBack: () -> Unit,
    onOpenToken: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(top = KrossForgeSpacing.extraSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack, modifier = Modifier.testTag("explorer-back")) {
            Text(appStringResource(Res.string.explorer_back))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
            OutlinedButton(onClick = onOpenToken, modifier = Modifier.testTag("explorer-token-button")) {
                val label = appStringResource(Res.string.explorer_token_action)
                Text(if (tokenConfigured) "$label ✓" else label)
            }
            TextButton(
                onClick = onRefresh,
                enabled = refreshEnabled,
                modifier = Modifier.testTag("explorer-refresh"),
            ) {
                Text(appStringResource(Res.string.explorer_refresh))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.explorerHeaderAndTabs(
    state: ExplorerListUiState,
    onSelectTab: (ExplorerTab) -> Unit,
) {
    item("header") {
        ExplorerListHeader(state.rateLimit, state.tab, state.totalCount)
    }
    item("tabs") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
            FilterChip(
                selected = state.tab == ExplorerTab.Explore,
                onClick = { onSelectTab(ExplorerTab.Explore) },
                label = { Text(appStringResource(Res.string.explorer_tab_explore)) },
                modifier = Modifier.testTag("explorer-tab-explore"),
            )
            FilterChip(
                selected = state.tab == ExplorerTab.Bookmarks,
                onClick = { onSelectTab(ExplorerTab.Bookmarks) },
                label = { Text("${appStringResource(Res.string.explorer_tab_bookmarks)} (${state.bookmarks.size})") },
                modifier = Modifier.testTag("explorer-tab-bookmarks"),
            )
        }
    }
}

private fun LazyListScope.explorerStatusBanners(
    state: ExplorerListUiState,
    onRetry: () -> Unit,
) {
    if (state.showingCachedData) {
        item("cache-banner") {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("explorer-cache-banner"),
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
    }
    state.issue?.let { issue ->
        item("issue") {
            IssueBanner(issue = issue, onRetry = onRetry)
        }
    }
}

@Composable
private fun ExplorerListHeader(
    rateLimit: RateLimitInfo?,
    tab: ExplorerTab,
    totalCount: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall)) {
        Text(
            text = appStringResource(Res.string.explorer_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val quotaText = if (rateLimit != null) {
                appStringResource(Res.string.explorer_rate_limit_format, rateLimit.remaining, rateLimit.limit)
            } else {
                appStringResource(Res.string.explorer_rate_limit_unknown)
            }
            Text(
                text = quotaText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            if (tab == ExplorerTab.Explore && totalCount > 0) {
                Text(
                    text = appStringResource(Res.string.explorer_total_results_format, formatCompactCount(totalCount)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExplorerFilterCard(
    state: ExplorerListUiState,
    onSearchDraftChange: (String) -> Unit,
    onApplyFilter: (ExplorerFilter) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit,
) {
    val filter = state.filter
    val searchDraft = state.searchDraft
    val focusManager = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = searchDraft,
                onValueChange = onSearchDraftChange,
                label = { Text(appStringResource(Res.string.explorer_search_label)) },
                trailingIcon = {
                    SearchHistoryDropdown(state.searchHistory) { query ->
                        focusManager.clearFocus()
                        onSubmitSearch(query)
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        onSubmitSearch(searchDraft)
                    },
                ),
                modifier = Modifier
                    .weight(1f)
                    .onFocusChanged { focusState -> onSearchFocusChanged(focusState.isFocused) }
                    .testTag("explorer-search-input"),
            )
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onSubmitSearch(searchDraft)
                },
                modifier = Modifier.testTag("explorer-search-submit"),
            ) {
                Text(appStringResource(Res.string.explorer_search_submit))
            }
            if (searchDraft.isNotEmpty() || filter.searchQuery.isNotEmpty()) {
                TextButton(
                    onClick = {
                        focusManager.clearFocus()
                        onApplyFilter(filter.copy(searchQuery = ""))
                    },
                    modifier = Modifier.testTag("explorer-search-clear"),
                ) {
                    Text(appStringResource(Res.string.explorer_search_clear))
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall),
        ) {
            ExplorerTopic.entries.forEach { topic ->
                FilterChip(
                    selected = filter.topic == topic,
                    onClick = {
                        val selectedTopic = if (topic == filter.topic) null else topic
                        onApplyFilter(filter.copy(topic = selectedTopic, searchQuery = searchDraft))
                    },
                    label = { Text(appStringResource(topicLabelRes(topic))) },
                    modifier = Modifier.testTag("explorer-topic-${topic.name.lowercase()}"),
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(KrossForgeSpacing.small),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.extraSmall),
        ) {
            ExplorerSort.entries.forEach { sort ->
                FilterChip(
                    selected = filter.sort == sort,
                    onClick = { onApplyFilter(filter.copy(sort = sort, searchQuery = searchDraft)) },
                    label = { Text(appStringResource(sortLabelRes(sort))) },
                    modifier = Modifier.testTag("explorer-sort-${sort.name.lowercase()}"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchHistoryDropdown(history: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = appStringResource(Res.string.explorer_search_history)
    Box {
        IconButton(
            onClick = { expanded = !expanded },
            enabled = history.isNotEmpty(),
            modifier = Modifier.testTag("explorer-search-history").semantics { contentDescription = label },
        ) {
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            history.forEach { query ->
                DropdownMenuItem(
                    text = { Text(query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        expanded = false
                        onSelect(query)
                    },
                )
            }
        }
    }
}

private fun LazyListScope.explorerListEntries(
    state: ExplorerListUiState,
    onOpenDetail: (owner: String, repo: String) -> Unit,
    onToggleBookmark: (RepositorySummary) -> Unit,
    onLoadMore: () -> Unit,
) {
    val activeItems = if (state.tab == ExplorerTab.Explore) state.items else state.bookmarks
    if (activeItems.isEmpty()) {
        item("empty") {
            val emptyTitleRes = if (state.tab == ExplorerTab.Bookmarks) {
                Res.string.explorer_tab_bookmarks
            } else {
                Res.string.explorer_tab_explore
            }
            val emptyDescRes = when {
                state.tab == ExplorerTab.Bookmarks -> Res.string.explorer_empty_bookmarks
                state.isInitialLoading -> Res.string.explorer_loading
                else -> Res.string.explorer_empty_explore
            }
            SectionCard(appStringResource(emptyTitleRes)) {
                Text(appStringResource(emptyDescRes), style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    items(activeItems, key = { "${state.tab.name}-${it.id}" }) { repo ->
        RepositoryListItem(
            repo = repo,
            onClick = { onOpenDetail(repo.owner, repo.name) },
            onToggleBookmark = { onToggleBookmark(repo) },
        )
    }
    if (state.tab == ExplorerTab.Explore && (state.hasNextPage || state.isLoadingMore)) {
        item("load-more") {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = KrossForgeSpacing.small),
                contentAlignment = Alignment.Center,
            ) {
                OutlinedButton(
                    onClick = onLoadMore,
                    enabled = !state.isLoadingMore,
                    modifier = Modifier.testTag("explorer-load-more"),
                ) {
                    Text(
                        appStringResource(
                            if (state.isLoadingMore) Res.string.explorer_loading_more
                            else Res.string.explorer_load_more,
                        ),
                    )
                }
            }
        }
    }
}
