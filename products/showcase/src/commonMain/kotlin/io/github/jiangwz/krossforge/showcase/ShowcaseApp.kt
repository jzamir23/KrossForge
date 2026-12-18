package io.github.jiangwz.krossforge.showcase

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.explorer.data.explorerDataModule
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import io.github.jiangwz.krossforge.presentation.appframe.LocalAppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.rememberPreparedTextResources
import io.github.jiangwz.krossforge.presentation.appframe.reportFirstDraw
import io.github.jiangwz.krossforge.presentation.appframe.systemLanguageTag
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
import io.github.jiangwz.krossforge.showcase.explorer.ExplorerDetailScreen
import io.github.jiangwz.krossforge.showcase.explorer.ExplorerListScreen
import io.github.jiangwz.krossforge.showcase.explorer.rememberExplorerDataPlatformFactory
import io.github.jiangwz.krossforge.showcase.explorer.showcaseExplorerModule
import io.github.jiangwz.krossforge.showcase.explorer.showcaseOverrideModule
import io.github.jiangwz.krossforge.showcase.navigation.ExplorerDetailRoute
import io.github.jiangwz.krossforge.showcase.navigation.ExplorerListRoute
import io.github.jiangwz.krossforge.showcase.navigation.HomeRoute
import io.github.jiangwz.krossforge.showcase.resources.Res
import io.github.jiangwz.krossforge.showcase.resources.allStringResources
import org.koin.compose.KoinIsolatedContext
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication

private const val PrefThemeKey = "showcase.theme"
private const val PrefLanguageKey = "showcase.language"
private const val ShowcaseScopeKey = "krossforge-showcase-scope"

private val NoOpLogger: AppLogger = AppLogger { _, _, _ -> }

private val ShowcaseStateSaver = listSaver<ShowcaseState, Any>(
    save = { listOf(it.theme.name, it.language.name, it.interactions) },
    restore = {
        ShowcaseState(
            theme = ThemeMode.valueOf(it[0] as String),
            language = LanguageMode.valueOf(it[1] as String),
            interactions = it[2] as Int,
        )
    },
)

@Composable
public fun ShowcaseApp(
    platformName: String,
    platformDetails: String,
    modifier: Modifier = Modifier,
    onDarkThemeChanged: (Boolean) -> Unit = {},
    onTextResourceStateChanged: (ShowcaseTextResourceState) -> Unit = {},
    onNavHostReady: suspend (NavController) -> Unit = {},
    startup: ShowcaseStartup? = null,
    preferencesOverride: AppPreferences? = null,
    repositoryOverride: ExplorerRepository? = null,
    tokenStoreOverride: ExplorerTokenStore? = null,
) {
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components { add(KtorNetworkFetcherFactory()) }
            .crossfade(true)
            .build()
    }

    val scope = rememberShowcaseScope(
        preferencesOverride = preferencesOverride,
        repositoryOverride = repositoryOverride,
        tokenStoreOverride = tokenStoreOverride,
        logger = startup?.logger,
    )
    val initialState = remember(scope.preferences) { readPersistedShowcaseState(scope.preferences) }
    var state by rememberSaveable(stateSaver = ShowcaseStateSaver) { mutableStateOf(initialState) }

    val darkTheme = resolveDarkTheme(state.theme)
    SideEffect { onDarkThemeChanged(darkTheme) }

    val language = resolveLanguage(state.language, systemLanguageTag())
    val textResources = rememberPreparedTextResources(Res.allStringResources, language, startup?.logger)
    SideEffect { onTextResourceStateChanged(textResources.hostState) }

    val displayedLanguage = textResources.displayedLanguage
    if (displayedLanguage != null) {
        val frameModifier = if (startup != null) Modifier.reportFirstDraw(startup, platformName) else Modifier
        ShowcaseContent(
            platformName = platformName,
            platformDetails = platformDetails,
            modifier = modifier.then(frameModifier),
            state = state,
            language = displayedLanguage,
            darkTheme = darkTheme,
            koinApp = scope.koinApp,
            onNavHostReady = onNavHostReady,
            onThemeSelected = { selected ->
                scope.preferences.putString(PrefThemeKey, selected.name)
                state = state.selectTheme(selected)
            },
            onLanguageSelected = { selected ->
                scope.preferences.putString(PrefLanguageKey, selected.name)
                state = state.selectLanguage(selected)
            },
            onIncrement = { state = state.increment() },
            onReset = { state = state.reset() },
        )
    }
}

@Composable
private fun rememberShowcaseScope(
    preferencesOverride: AppPreferences?,
    repositoryOverride: ExplorerRepository?,
    tokenStoreOverride: ExplorerTokenStore?,
    logger: AppLogger?,
): ShowcaseScope {
    val effectiveLogger = logger ?: NoOpLogger
    val hasOverrides = preferencesOverride != null || repositoryOverride != null || tokenStoreOverride != null
    val viewModelStoreOwner = if (!hasOverrides) LocalViewModelStoreOwner.current else null
    if (!hasOverrides && viewModelStoreOwner != null) {
        val platformFactory = rememberExplorerDataPlatformFactory()
        val holder = viewModel(
            viewModelStoreOwner = viewModelStoreOwner,
            key = ShowcaseScopeKey,
        ) {
            ShowcaseScopeViewModel {
                val platform = platformFactory()
                ShowcaseScope(
                    preferences = platform.preferences,
                    koinApp = koinApplication {
                        modules(explorerDataModule(platform, effectiveLogger), showcaseExplorerModule())
                    },
                )
            }
        }
        return holder.scope
    }
    return rememberOverrideShowcaseScope(
        preferencesOverride = preferencesOverride,
        repositoryOverride = repositoryOverride,
        tokenStoreOverride = tokenStoreOverride,
        logger = effectiveLogger,
    )
}

@Composable
private fun rememberOverrideShowcaseScope(
    preferencesOverride: AppPreferences?,
    repositoryOverride: ExplorerRepository?,
    tokenStoreOverride: ExplorerTokenStore?,
    logger: AppLogger,
): ShowcaseScope {
    val needPlatform = preferencesOverride == null || repositoryOverride == null || tokenStoreOverride == null
    val platformFactory = if (needPlatform) rememberExplorerDataPlatformFactory() else null
    val platform = remember(platformFactory) { platformFactory?.invoke() }
    val preferences = preferencesOverride ?: checkNotNull(platform).preferences
    val koinApp = remember(platform, repositoryOverride, tokenStoreOverride, logger) {
        koinApplication {
            if (repositoryOverride != null && tokenStoreOverride != null) {
                modules(showcaseOverrideModule(repositoryOverride, tokenStoreOverride), showcaseExplorerModule())
            } else {
                modules(explorerDataModule(checkNotNull(platform), logger), showcaseExplorerModule())
            }
        }
    }
    DisposableEffect(koinApp) {
        onDispose { koinApp.close() }
    }
    return ShowcaseScope(preferences = preferences, koinApp = koinApp)
}

@Composable
private fun resolveDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

private fun readPersistedShowcaseState(preferences: AppPreferences): ShowcaseState {
    val theme = preferences.getString(PrefThemeKey)
        ?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
        ?: ThemeMode.System
    val language = preferences.getString(PrefLanguageKey)
        ?.let { raw -> LanguageMode.entries.firstOrNull { it.name == raw } }
        ?: LanguageMode.System
    return ShowcaseState(theme = theme, language = language)
}

@Composable
private fun ShowcaseContent(
    platformName: String,
    platformDetails: String,
    modifier: Modifier,
    state: ShowcaseState,
    language: AppLanguage,
    darkTheme: Boolean,
    koinApp: KoinApplication,
    onNavHostReady: suspend (NavController) -> Unit,
    onThemeSelected: (ThemeMode) -> Unit,
    onLanguageSelected: (LanguageMode) -> Unit,
    onIncrement: () -> Unit,
    onReset: () -> Unit,
) {
    CompositionLocalProvider(LocalAppLanguage provides language) {
        KrossForgeTheme(darkTheme = darkTheme) {
            KoinIsolatedContext(context = koinApp) {
                val navController = rememberNavController()
                LaunchedEffect(navController) {
                    onNavHostReady(navController)
                }
                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    modifier = modifier,
                ) {
                    composable<HomeRoute> {
                        ShowcaseScreen(
                            platformName = platformName,
                            platformDetails = platformDetails,
                            state = state,
                            onThemeSelected = onThemeSelected,
                            onLanguageSelected = onLanguageSelected,
                            onIncrement = onIncrement,
                            onReset = onReset,
                            onOpenExplorer = { navController.navigate(ExplorerListRoute) },
                        )
                    }
                    composable<ExplorerListRoute> {
                        ExplorerListScreen(
                            onBack = { navController.popBackStack() },
                            onOpenDetail = { owner, repo ->
                                navController.navigate(ExplorerDetailRoute(owner, repo))
                            },
                        )
                    }
                    composable<ExplorerDetailRoute> { entry ->
                        val route = entry.toRoute<ExplorerDetailRoute>()
                        ExplorerDetailScreen(
                            owner = route.owner,
                            repo = route.repo,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
}
