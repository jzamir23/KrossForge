package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.jiangwz.krossforge.presentation.appframe.AppStartupSession
import io.github.jiangwz.krossforge.presentation.appframe.AppTextResourceState
import io.github.jiangwz.krossforge.presentation.appframe.LanguageMode
import io.github.jiangwz.krossforge.presentation.appframe.LocalAppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.rememberPreparedTextResources
import io.github.jiangwz.krossforge.presentation.appframe.reportFirstDraw
import io.github.jiangwz.krossforge.presentation.appframe.resolveAppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.scopedStringResource
import io.github.jiangwz.krossforge.presentation.appframe.systemLanguageTag
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeColumnScrollbar
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLayout
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeSpacing
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
import io.github.jiangwz.krossforge.workbench.app.resources.Res
import io.github.jiangwz.krossforge.workbench.app.resources.allStringResources
import io.github.jiangwz.krossforge.workbench.app.resources.wb_bad
import io.github.jiangwz.krossforge.workbench.app.resources.wb_busy
import io.github.jiangwz.krossforge.workbench.app.resources.wb_capacity
import io.github.jiangwz.krossforge.workbench.app.resources.wb_compare
import io.github.jiangwz.krossforge.workbench.app.resources.wb_dark
import io.github.jiangwz.krossforge.workbench.app.resources.wb_dismiss
import io.github.jiangwz.krossforge.workbench.app.resources.wb_done_edit
import io.github.jiangwz.krossforge.workbench.app.resources.wb_examples
import io.github.jiangwz.krossforge.workbench.app.resources.wb_history
import io.github.jiangwz.krossforge.workbench.app.resources.wb_inspect
import io.github.jiangwz.krossforge.workbench.app.resources.wb_language
import io.github.jiangwz.krossforge.workbench.app.resources.wb_light
import io.github.jiangwz.krossforge.workbench.app.resources.wb_live_stop
import io.github.jiangwz.krossforge.workbench.app.resources.wb_local
import io.github.jiangwz.krossforge.workbench.app.resources.wb_locked
import io.github.jiangwz.krossforge.workbench.app.resources.wb_missing
import io.github.jiangwz.krossforge.workbench.app.resources.wb_offline
import io.github.jiangwz.krossforge.workbench.app.resources.wb_protected
import io.github.jiangwz.krossforge.workbench.app.resources.wb_real
import io.github.jiangwz.krossforge.workbench.app.resources.wb_refresh
import io.github.jiangwz.krossforge.workbench.app.resources.wb_running
import io.github.jiangwz.krossforge.workbench.app.resources.wb_services
import io.github.jiangwz.krossforge.workbench.app.resources.wb_stale
import io.github.jiangwz.krossforge.workbench.app.resources.wb_switch_live
import io.github.jiangwz.krossforge.workbench.app.resources.wb_system
import io.github.jiangwz.krossforge.workbench.app.resources.wb_unavailable
import io.github.jiangwz.krossforge.workbench.app.resources.wb_uncertain
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.koin.compose.KoinIsolatedContext

@Composable
internal fun label(key: StringResource, vararg args: Any): String =
    scopedStringResource(Res.allStringResources, key, *args)

private enum class Page { Inspect, Compare, History, Services }

@Composable
public fun WorkbenchApp(
    platformName: String,
    startup: AppStartupSession,
    onDarkThemeChanged: (Boolean) -> Unit = {},
    onTextResourceStateChanged: (AppTextResourceState) -> Unit = {},
    stopOnBackground: () -> Boolean = { false },
    bindExit: ((() -> Unit) -> (() -> Unit))? = null,
    onNavHostReady: suspend (NavController) -> Unit = {},
) {
    var mode by rememberSaveable { mutableStateOf(LanguageMode.System.name) }
    var night by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val dark = night ?: isSystemInDarkTheme()
    val language = resolveAppLanguage(LanguageMode.valueOf(mode), systemLanguageTag())
    val resources = rememberPreparedTextResources(Res.allStringResources, language, startup.logger, "Workbench")
    SideEffect {
        onDarkThemeChanged(dark)
        onTextResourceStateChanged(resources.hostState)
    }
    val displayed = resources.displayedLanguage ?: return
    val owner = LocalViewModelStoreOwner.current ?: localOwner()
    val factory = repositoryFactory()
    val root = viewModel(viewModelStoreOwner = owner) { WorkbenchOwner(factory) }
    val model = root.model
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(model, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) model.refresh()
            if (event == Lifecycle.Event.ON_STOP && stopOnBackground()) model.background()
        }
        lifecycle.addObserver(observer)
        val unbind = bindExit?.invoke(model::background)
        onDispose {
            unbind?.invoke()
            lifecycle.removeObserver(observer)
        }
    }
    CompositionLocalProvider(LocalAppLanguage provides displayed, LocalViewModelStoreOwner provides owner) {
        KrossForgeTheme(darkTheme = dark) {
            KoinIsolatedContext(context = root.context) {
                Surface(Modifier.fillMaxSize().reportFirstDraw(startup, platformName), color = MaterialTheme.colorScheme.background) {
                    WorkspacePages(model, onNavHostReady) {
                        TextButton(onClick = {
                            val modes = LanguageMode.entries
                            mode = modes[(LanguageMode.valueOf(mode).ordinal + 1) % modes.size].name
                        }) {
                            Text(label(if (mode == LanguageMode.System.name) Res.string.wb_system else Res.string.wb_language))
                        }
                        TextButton(onClick = { night = !dark }) {
                            Text(label(if (dark) Res.string.wb_light else Res.string.wb_dark))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun localOwner(): ViewModelStoreOwner {
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    return owner
}

@Serializable
private data class Screen(val page: String)

@Composable
internal fun WorkspacePages(
    model: WorkbenchModel,
    onReady: suspend (NavController) -> Unit,
    controls: @Composable () -> Unit,
) {
    val nav = rememberNavController()
    var selected by rememberSaveable { mutableStateOf(0) }
    var samples by rememberSaveable { mutableStateOf(true) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigate: (Page) -> Unit = { destination ->
        model.cancelConfirmation()
        nav.navigate(Screen(destination.name)) { launchSingleTop = true }
    }
    NavHost(nav, startDestination = Screen(Page.Inspect.name)) {
        composable<Screen> { entry ->
            val route = entry.toRoute<Screen>()
            val page = Page.entries.firstOrNull { it.name == route.page } ?: Page.History
            val offline = samples && page != Page.Services
            LaunchedEffect(page, offline) {
                model.showInspector(!offline && page == Page.Inspect)
                if (!offline && page != Page.Inspect) model.refresh()
            }
            WorkspaceFrame(
                compactable = !offline && !state.running,
                bar = { WorkspaceBar(page, samples, model, state, navigate, { samples = !samples }, controls) },
            ) {
                key(page, offline) {
                    if (!offline && page == Page.Inspect) {
                        Box(Modifier.widthIn(max = KrossForgeLayout.contentMaxWidth).fillMaxSize()) {
                            LiveInspector(model, state, { navigate(Page.Services) }, { navigate(Page.History) })
                        }
                    } else {
                        ScrollablePage {
                            WorkspaceContent(page, offline, model, state, selected, { selected = it }, navigate)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(nav) { onReady(nav) }
}

@Composable
private fun WorkspaceFrame(compactable: Boolean, bar: @Composable () -> Unit, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val compact = compactable && keyboard && maxHeight < 320.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (compact) {
                val focus = LocalFocusManager.current
                TextButton(onClick = { focus.clearFocus() }) { Text(label(Res.string.wb_done_edit)) }
            } else {
                bar()
            }
            content()
        }
    }
}

@Composable
private fun WorkspaceContent(
    page: Page,
    offline: Boolean,
    model: WorkbenchModel,
    state: WorkbenchState,
    selected: Int,
    select: (Int) -> Unit,
    navigate: (Page) -> Unit,
) {
    when {
        page == Page.Services -> Services(model)
        offline && page == Page.Inspect -> Inspector(selected, { select(it) }) { navigate(Page.Compare) }
        offline && page == Page.Compare -> Comparison()
        offline -> SampleHistory {
            select(it)
            navigate(Page.Inspect)
        }
        page == Page.Compare ->
            LiveComparison(model, state, { navigate(Page.Inspect) }, { navigate(Page.History) })
        else -> LiveHistory(model, state, { navigate(Page.Inspect) }, { navigate(Page.Compare) })
    }
}

@Composable
private fun WorkspaceBar(
    page: Page,
    samples: Boolean,
    model: WorkbenchModel,
    state: WorkbenchState,
    navigate: (Page) -> Unit,
    switch: () -> Unit,
    controls: @Composable () -> Unit,
) {
    val width = Modifier.widthIn(max = KrossForgeLayout.contentMaxWidth).fillMaxWidth().padding(horizontal = 12.dp)
    Row(width, verticalAlignment = Alignment.CenterVertically) {
        val mode = when {
            page == Page.Services -> Res.string.wb_local
            samples -> Res.string.wb_offline
            else -> Res.string.wb_real
        }
        Text(label(mode), color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = {
                    model.cancelConfirmation()
                    switch()
                    if (page == Page.Services) navigate(Page.Inspect)
                },
                modifier = Modifier.testTag("switch-mode"),
                enabled = !state.running && !state.busy,
            ) { Text(label(if (samples) Res.string.wb_switch_live else Res.string.wb_examples)) }
            controls()
        }
    }
    Row(width.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        PageTabs(page, navigate)
    }
    if (state.running && (samples || page != Page.Inspect)) {
        Row(width) {
            TextButton(
                onClick = {
                    if (samples) switch()
                    navigate(Page.Inspect)
                },
                modifier = Modifier.weight(1f),
            ) { Text(label(Res.string.wb_running)) }
            TextButton(onClick = model::stop, enabled = !state.stopping) { Text(label(Res.string.wb_live_stop)) }
        }
    }
    state.issue?.let { issue ->
        Row(width, verticalAlignment = Alignment.CenterVertically) {
            Text(issueText(issue), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = model::refresh, enabled = !state.busy) { Text(label(Res.string.wb_refresh)) }
            TextButton(onClick = { model.update { it.copy(issue = null) } }) { Text(label(Res.string.wb_dismiss)) }
        }
    }
}

@Composable
private fun issueText(issue: StorageIssue) = label(when (issue) {
    StorageIssue.Busy -> Res.string.wb_busy
    StorageIssue.Stale -> Res.string.wb_stale
    StorageIssue.Invalid -> Res.string.wb_bad
    StorageIssue.Unavailable -> Res.string.wb_unavailable
    StorageIssue.ProtectedData -> Res.string.wb_protected
    StorageIssue.CredentialLocked -> Res.string.wb_locked
    StorageIssue.MissingCredential -> Res.string.wb_missing
    StorageIssue.Unconfirmed -> Res.string.wb_uncertain
    StorageIssue.Capacity -> Res.string.wb_capacity
})

@Composable
private fun ScrollablePage(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = KrossForgeLayout.contentMaxWidth).fillMaxWidth().verticalScroll(scroll)
                .padding(horizontal = KrossForgeSpacing.large, vertical = KrossForgeSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(KrossForgeSpacing.medium),
            content = content,
        )
        KrossForgeColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun PageTabs(current: Page, navigate: (Page) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Page.entries.forEach { page ->
            val title = when (page) {
                Page.Inspect -> Res.string.wb_inspect
                Page.Compare -> Res.string.wb_compare
                Page.History -> Res.string.wb_history
                Page.Services -> Res.string.wb_services
            }
            androidx.compose.material3.FilterChip(
                selected = page == current,
                onClick = { if (current != page) navigate(page) },
                label = { Text(label(title)) },
                modifier = Modifier.testTag("page-${page.name.lowercase()}"),
            )
        }
    }
}
