package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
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
import io.github.jiangwz.krossforge.presentation.appframe.ThemeMode
import io.github.jiangwz.krossforge.presentation.appframe.rememberPreparedTextResources
import io.github.jiangwz.krossforge.presentation.appframe.reportFirstDraw
import io.github.jiangwz.krossforge.presentation.appframe.resolveAppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.scopedStringResource
import io.github.jiangwz.krossforge.presentation.appframe.systemLanguageTag
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
import io.github.jiangwz.krossforge.terminal.app.resources.Res
import io.github.jiangwz.krossforge.terminal.app.resources.allStringResources
import io.github.jiangwz.krossforge.terminal.app.resources.back
import io.github.jiangwz.krossforge.terminal.app.resources.copied
import io.github.jiangwz.krossforge.terminal.app.resources.error
import io.github.jiangwz.krossforge.terminal.app.resources.locked
import io.github.jiangwz.krossforge.terminal.app.resources.network_denied
import io.github.jiangwz.krossforge.terminal.app.resources.not_found
import io.github.jiangwz.krossforge.terminal.app.resources.partial
import io.github.jiangwz.krossforge.terminal.app.resources.retry
import io.github.jiangwz.krossforge.terminal.app.resources.session
import io.github.jiangwz.krossforge.terminal.app.resources.stale
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.koin.compose.KoinIsolatedContext

internal val LocalNetworkAccess = staticCompositionLocalOf<suspend () -> Boolean> { { true } }

@Serializable
internal data object Overview

@Serializable
internal data class Edit(val id: String? = null)

@Serializable
internal data class Detail(val id: String)

@Composable
internal fun label(resource: StringResource): String = scopedStringResource(Res.allStringResources, resource)

@Composable
fun TerminalApp(
    platformName: String,
    platformDetails: String,
    startup: AppStartupSession,
    localNetworkAccess: suspend () -> Boolean = { true },
    onDarkThemeChanged: (Boolean) -> Unit = {},
    onTextResourceStateChanged: (AppTextResourceState) -> Unit = {},
    onNavHostReady: suspend (NavController) -> Unit = {},
) {
    var language by rememberSaveable { mutableStateOf(LanguageMode.System.name) }
    var theme by rememberSaveable { mutableStateOf(ThemeMode.System.name) }
    val dark = when (ThemeMode.entries.firstOrNull { it.name == theme } ?: ThemeMode.System) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val mode = LanguageMode.entries.firstOrNull { it.name == language } ?: LanguageMode.System
    val requested = resolveAppLanguage(mode, systemLanguageTag())
    val resources = rememberPreparedTextResources(Res.allStringResources, requested, startup.logger, "Terminal")
    SideEffect {
        onDarkThemeChanged(dark)
        onTextResourceStateChanged(resources.hostState)
    }
    val displayed = resources.displayedLanguage ?: return
    val owner = LocalViewModelStoreOwner.current ?: localOwner()
    val factory = terminalPlatformFactory()
    val model = viewModel(viewModelStoreOwner = owner) { TerminalScopeViewModel(factory) }
    CompositionLocalProvider(
        LocalAppLanguage provides displayed,
        LocalViewModelStoreOwner provides owner,
        LocalNetworkAccess provides localNetworkAccess,
    ) {
        KrossForgeTheme(darkTheme = dark) {
            KoinIsolatedContext(context = model.context) {
                TerminalNavigation(
                    model, platformDetails, platformName == "Web", onNavHostReady,
                    Modifier.fillMaxSize().reportFirstDraw(startup, platformName),
                ) {
                    Header({ language = it.name }, { theme = it.name })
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
    DisposableEffect(owner) {
        onDispose { owner.viewModelStore.clear() }
    }
    return owner
}

@Composable
private fun TerminalNavigation(
    model: TerminalScopeViewModel,
    platform: String,
    web: Boolean,
    onReady: suspend (NavController) -> Unit,
    modifier: Modifier,
    header: @Composable () -> Unit,
) {
    val nav = rememberNavController()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val host by model.network.collectAsStateWithLifecycle(null)
    val dashboard by model.dashboard.collectAsStateWithLifecycle()
    val targets by rememberUpdatedState((dashboard as? Dashboard.Ready)?.targets.orEmpty())
    // 等待路由图进入组合后再恢复浏览器地址，避免冷启动时深链接早于 NavHost。
    if (dashboard is Dashboard.Ready) LaunchedEffect(nav) { onReady(nav) }
    PatrolEffect(model, lifecycle, dashboard is Dashboard.Ready, targets)
    val snacks = remember { SnackbarHostState() }
    val event = model.notices.current
    val message = event?.notice?.let { label(it.resource()) }
    LaunchedEffect(event?.id) {
        if (event != null && message != null) {
            snacks.showSnackbar(message)
            model.notices.dismiss(event.id)
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snacks,
                modifier = Modifier.safeDrawingPadding().imePadding(),
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (dashboard) {
                Dashboard.Loading -> TerminalPage(Alignment.Center) { CircularProgressIndicator() }
                Dashboard.Failed -> TerminalPage(Alignment.Center) {
                    Message(label(Res.string.error), label(Res.string.retry), model::retry)
                }
                is Dashboard.Ready -> NavHost(
                    navController = nav,
                    startDestination = Overview,
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                ) {
                    composable<Overview> {
                        TerminalPage {
                            Box(Modifier.widthIn(max = 1240.dp).fillMaxSize()) {
                                OverviewScreen(
                                    model,
                                    targets,
                                    host,
                                    platform,
                                    web,
                                    header,
                                    { nav.navigate(Edit()) { launchSingleTop = true } },
                                ) {
                                    nav.navigate(Detail(it)) { launchSingleTop = true }
                                }
                            }
                        }
                    }
                    composable<Edit> { entry ->
                        val id = entry.toRoute<Edit>().id
                        val item = targets.find { it.endpoint.id == id }
                        TerminalPage {
                            if (id != null && item == null) {
                                Missing(nav, entry.id)
                            } else {
                                Editor(model, item, web) { nav.returnToPrevious(entry.id) }
                            }
                        }
                    }
                    composable<Detail> { entry ->
                        val id = entry.toRoute<Detail>().id
                        val item = targets.find { it.endpoint.id == id }
                        TerminalPage {
                            if (item == null) {
                                Missing(nav, entry.id)
                            } else {
                                Details(
                                    model,
                                    item,
                                    host,
                                    web,
                                    { nav.returnToPrevious(entry.id) },
                                    { nav.navigate(Edit(id)) { launchSingleTop = true } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// 每个路由页面独立铺满不透明背景，再在内部处理安全区与键盘内边距，
// 避免 iOS 推拉转场与 Android 预测性返回期间底页透出，或在安全区边缘出现遮罩断层。
@Composable
private fun TerminalPage(
    contentAlignment: Alignment = Alignment.TopCenter,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            contentAlignment = contentAlignment,
        ) {
            content()
        }
    }
}

private fun NavController.returnToPrevious(entryId: String) {
    if (currentBackStackEntry?.id != entryId) return
    if (!popBackStack()) navigate(Overview) { launchSingleTop = true }
}

@Composable
private fun PatrolEffect(
    model: TerminalScopeViewModel,
    lifecycle: Lifecycle,
    ready: Boolean,
    targets: List<Target>,
) {
    val access = LocalNetworkAccess.current
    val needsLan = targets.any { it.endpoint.requiresLanAccess }
    LaunchedEffect(model.patrol, lifecycle, ready, needsLan) {
        if (model.patrol && ready) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (!needsLan || access()) {
                    model.runPatrol()
                } else {
                    model.patrol = false
                    model.notices.post(Notice.Denied)
                }
            }
        }
    }
}

@Composable
private fun Missing(nav: NavController, entryId: String) {
    Message(label(Res.string.not_found), label(Res.string.back)) { nav.returnToPrevious(entryId) }
}

@Composable
internal fun Message(title: String, action: String, onClick: () -> Unit) {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick) { Text(action) }
    }
}

private fun Notice.resource() = when (this) {
    Notice.Error -> Res.string.error
    Notice.Session -> Res.string.session
    Notice.Locked -> Res.string.locked
    Notice.Stale -> Res.string.stale
    Notice.TokenFailed -> Res.string.partial
    Notice.Denied -> Res.string.network_denied
    Notice.Copied -> Res.string.copied
}
