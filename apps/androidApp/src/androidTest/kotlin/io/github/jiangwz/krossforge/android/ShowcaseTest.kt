package io.github.jiangwz.krossforge.android

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.LogLevel
import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import io.github.jiangwz.krossforge.explorer.domain.ExplorerFilter
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerPage
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.ExplorerTokenStore
import io.github.jiangwz.krossforge.explorer.domain.RateLimitInfo
import io.github.jiangwz.krossforge.explorer.domain.RepoOwner
import io.github.jiangwz.krossforge.explorer.domain.RepositoryContributor
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import io.github.jiangwz.krossforge.explorer.domain.RepositoryRelease
import io.github.jiangwz.krossforge.explorer.domain.RepositorySummary
import io.github.jiangwz.krossforge.explorer.domain.TokenPersistenceMode
import io.github.jiangwz.krossforge.explorer.domain.TokenStatus
import io.github.jiangwz.krossforge.explorer.domain.isValidGitHubToken
import io.github.jiangwz.krossforge.showcase.ShowcaseApp
import io.github.jiangwz.krossforge.showcase.ShowcaseLazyListScrollbar
import io.github.jiangwz.krossforge.showcase.ShowcaseStartup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class ShowcaseTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(
        object : ExternalResource() {
            override fun before() {
                InstrumentationRegistry.getInstrumentation().targetContext
                    .getSharedPreferences("krossforge_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
            }
        },
    ).around(compose)

    @Test
    fun scrollbarAppearsWhenContentPaddingMakesListScrollable() {
        val padding = mutableStateOf(0.dp)
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                val list = rememberLazyListState()
                Box(Modifier.size(100.dp)) {
                    LazyColumn(
                        modifier = Modifier.matchParentSize().testTag("padded-list"),
                        state = list,
                        contentPadding = PaddingValues(vertical = padding.value),
                    ) {
                        item { Spacer(Modifier.size(80.dp)) }
                    }
                    ShowcaseLazyListScrollbar(list, Modifier.matchParentSize())
                }
            }
        }
        val scrollbar = compose.onNodeWithTag("vertical-scrollbar")
        scrollbar.assertDoesNotExist()
        compose.runOnIdle { padding.value = 16.dp }
        scrollbar.assertIsDisplayed()

        fun trackColors() = scrollbar.captureToImage().toPixelMap().let { pixels ->
            val middle = pixels.width / 2
            val inset = pixels.height / 20
            pixels[middle, inset] to pixels[middle, pixels.height - 1 - inset]
        }
        val before = trackColors()
        assertTrue("列表顶部的滑块应与轨道可区分", before.first != before.second)
        compose.onNodeWithTag("padded-list").performTouchInput { swipeUp() }
        val after = trackColors()
        assertEquals("划到底后轨道顶部应可见", before.second, after.first)
        assertEquals("划到底后滑块应覆盖轨道底部", before.first, after.second)
    }

    @Test
    fun sharedScreenSwitchesBetweenThreeLanguagesAndResetsCount() {
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithText("KrossForge Showcase").assertExists()
        compose.onNodeWithText("Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}").assertExists()
        compose.onNodeWithTag("increment").performScrollTo().performClick()
        compose.onNodeWithTag("count").assertTextEquals("Interactions: 1")

        compose.onNodeWithTag("lang-zh").performScrollTo().performClick()
        compose.onNodeWithText("KrossForge 示例").assertExists()
        compose.onNodeWithTag("count").assertTextEquals("交互次数：1")

        compose.onNodeWithTag("lang-ja").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("KrossForge ショーケース").assertExists()
        compose.onNodeWithTag("count").assertTextEquals("操作回数：1")
        compose.onNodeWithTag("reset").performScrollTo().performClick()
        compose.onNodeWithTag("count").assertTextEquals("操作回数：0")
    }

    @Test
    fun explorerListDisplaysItemsBookmarksAndNavigatesToDetail() {
        val fakeRepo = mountExplorerShowcase()
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-open").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-list-screen").assertExists()

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasTestTag("repo-item-101")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("explorer-topic-composemultiplatform"))
        val topic = compose.onNodeWithTag("explorer-topic-composemultiplatform")
        topic.assertIsNotSelected().performClick().assertIsSelected()
        topic.performClick().assertIsNotSelected()
        compose.onNodeWithTag("explorer-sort-updated").performClick().assertIsSelected()
        assertTrue(fakeRepo.fetchListCalls.get() >= 2)

        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("repo-bookmark-101"))
        compose.onNodeWithTag("repo-bookmark-101").performClick()
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("explorer-tab-bookmarks"))
        compose.onNodeWithTag("explorer-tab-bookmarks").performClick().assertIsSelected()
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("repo-item-101"))
        compose.onNodeWithTag("repo-item-101").performClick()

        compose.onNodeWithTag("explorer-detail-screen").assertExists()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasTestTag("detail-title")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("detail-title").assertTextEquals("JetBrains/compose-multiplatform")
        compose.onNodeWithTag("detail-partial-notice").assertExists()
    }

    @Test
    fun searchHistoryOpensFromSearchFieldAndReusesQuery() {
        mountExplorerShowcase()
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-open").performScrollTo().performClick()

        val list = compose.onNodeWithTag("explorer-list")
        val historyMenu = compose.onNodeWithTag("explorer-search-history")
        list.performScrollToNode(hasTestTag("explorer-search-input"))
        historyMenu.assertIsNotEnabled()
        val searchField = compose.onNodeWithTag("explorer-search-input")
        searchField.performTextReplacement("first repo")
        compose.onNodeWithTag("explorer-search-submit").performClick()
        searchField.performTextReplacement("second repo")
        compose.onNodeWithTag("explorer-search-submit").performClick()

        compose.onNodeWithText("first repo").assertDoesNotExist()
        historyMenu.performClick()
        compose.onNodeWithText("first repo").performClick()
        searchField.assertTextContains("first repo")
        compose.onNodeWithText("second repo").assertDoesNotExist()
    }

    @Test
    fun systemBackNavigatesFromDetailToListToHomeAndPreservesCount() {
        mountExplorerShowcase()
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("increment").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-open").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasTestTag("repo-item-101")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("repo-item-101"))
        compose.onNodeWithTag("repo-item-101").performClick()
        compose.onNodeWithTag("explorer-detail-screen").assertExists()

        pressBack()
        compose.onNodeWithTag("explorer-list-screen").assertExists()
        pressBack()
        compose.onNodeWithTag("count").assertTextEquals("Interactions: 1")
    }

    @Test
    fun explorerSurvivesActivityRecreationWithoutClosingPlatformResources() {
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-open").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-list-screen").assertExists()

        val list = compose.onNodeWithTag("explorer-list")
        list.performScrollToNode(hasTestTag("explorer-search-input"))
        compose.onNodeWithTag("explorer-search-input").performTextReplacement("compose")
        compose.onNodeWithTag("explorer-search-submit").performClick()

        compose.activityRule.scenario.recreate()

        compose.onNodeWithTag("explorer-list-screen").assertExists()
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("explorer-topic-kotlinmultiplatform"))
        compose.onNodeWithTag("explorer-topic-kotlinmultiplatform").performClick().assertIsSelected()
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("explorer-search-input"))
        compose.onNodeWithTag("explorer-search-input").performTextReplacement("multiplatform")
        compose.onNodeWithTag("explorer-search-submit").performClick()
        compose.onNodeWithTag("explorer-list").performScrollToNode(hasTestTag("explorer-search-history"))
        compose.onNodeWithTag("explorer-search-history").assertIsEnabled().performClick()
        compose.onNodeWithText("compose").assertExists()
    }

    @Test
    fun tokenDialogValidatesInputAndDiscardsDraftWhenClosed() {
        mountExplorerShowcase()
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-open").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-token-button").performClick()

        compose.onNodeWithTag("explorer-token-dialog").assertExists()
        val input = compose.onNodeWithTag("explorer-token-input")
        val save = compose.onNodeWithTag("explorer-token-save")
        save.assertIsNotEnabled()

        input.performTextReplacement("Bearer ghp_1234567890abcdef")
        save.assertIsNotEnabled()

        input.performTextReplacement("ghp_1234567890abcdef")
        save.assertIsEnabled()

        compose.onNodeWithTag("explorer-token-close").performClick()
        compose.onNodeWithTag("explorer-token-dialog").assertDoesNotExist()

        compose.onNodeWithTag("explorer-token-button").performClick()
        compose.onNodeWithTag("explorer-token-save").assertIsNotEnabled()
    }

    @Test
    fun pullingAtTopMovesExplorerListAndReleaseTriggersRefresh() {
        val fakeRepo = mountExplorerShowcase()
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("explorer-open").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasTestTag("repo-item-101")).fetchSemanticsNodes().isNotEmpty()
        }
        val callsBeforePull = fakeRepo.fetchListCalls.get()

        val screen = compose.onNodeWithTag("explorer-list-screen")
        val list = compose.onNodeWithTag("explorer-list")
        val movingNodes = listOf(compose.onNodeWithTag("explorer-back"), list)
        fun positions() = movingNodes.map { it.fetchSemanticsNode().boundsInRoot.top }

        val rested = positions()
        val listBounds = list.fetchSemanticsNode().boundsInRoot
        val start = Offset(listBounds.center.x, listBounds.top + listBounds.height * 0.15f) -
            screen.fetchSemanticsNode().boundsInRoot.topLeft
        screen.performTouchInput {
            down(start)
            moveTo(start + Offset(0f, 224.dp.toPx()), delayMillis = 120)
        }
        try {
            val shifts = positions().zip(rested) { moved, initial -> moved - initial }
            assertTrue("The back bar should move down with the drag: $shifts", shifts.first() > 0f)
            assertEquals(shifts.first(), shifts[1], 1f)
            compose.onNodeWithTag("explorer-pull-hint").assertTextEquals("Release to refresh")
        } finally {
            screen.performTouchInput { up() }
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            positions() == rested && fakeRepo.fetchListCalls.get() > callsBeforePull
        }
        compose.onNodeWithTag("explorer-pull-hint").assertDoesNotExist()
    }

    @Test
    fun manualThemesUpdateSystemBarsAndSurviveRecreation() {
        listOf(false, true).forEach { darkTheme ->
            selectTheme(if (darkTheme) "dark" else "light")
            assertSystemBars(darkTheme)
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag(if (darkTheme) "theme-dark" else "theme-light")
                .performScrollTo().assertIsSelected()
            assertSystemBars(darkTheme)
        }
    }

    @Test
    fun systemThemeReturnsToHostUiModeAndSurvivesRecreation() {
        var systemDarkTheme = false
        compose.activityRule.scenario.onActivity { activity ->
            systemDarkTheme = activity.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
        // 先选择与宿主相反的主题，确保 System 真正改变图标而非偶然保持原值。
        selectTheme(if (systemDarkTheme) "light" else "dark")
        assertSystemBars(!systemDarkTheme)
        selectTheme("system")
        assertSystemBars(systemDarkTheme)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("theme-system").performScrollTo().assertIsSelected()
        assertSystemBars(systemDarkTheme)
    }

    @Test
    fun configurationListenerUsesLatestManualThemeWithoutAddingDecorChildren() {
        compose.waitForIdle()
        var initialChildCount = 0
        compose.activityRule.scenario.onActivity { activity ->
            initialChildCount = (activity.window.decorView as ViewGroup).childCount
        }
        listOf(false, true, false, true).forEach { darkTheme ->
            selectTheme(if (darkTheme) "dark" else "light")
            assertSystemBars(darkTheme)
            compose.activityRule.scenario.onActivity { activity ->
                val decor = activity.window.decorView as ViewGroup
                assertEquals(initialChildCount, decor.childCount)
                // 不改变设备配置，只触发 Activity 库首次注册的配置监听，检测旧闭包覆盖。
                decor.dispatchConfigurationChanged(Configuration(activity.resources.configuration))
            }
            assertSystemBars(darkTheme)
        }
    }

    @Test
    fun languageSelectionDoesNotChangeProcessLocaleAndSystemUsesHostLanguage() {
        val originalLocale = Locale.getDefault()
        val titles = mapOf("en" to "KrossForge Showcase", "zh" to "KrossForge 示例", "ja" to "KrossForge ショーケース")
        titles.forEach { (language, title) ->
            compose.onNodeWithTag("lang-$language").performScrollTo().performClick()
            compose.onNodeWithText(title).assertExists()
            compose.runOnIdle { assertEquals(originalLocale, Locale.getDefault()) }
        }
        var systemLanguage = ""
        compose.activityRule.scenario.onActivity { activity ->
            systemLanguage = activity.resources.configuration.locales[0].language
        }
        compose.onNodeWithTag("lang-system").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText(titles[systemLanguage] ?: titles.getValue("en")).assertExists()
        compose.runOnIdle { assertEquals(originalLocale, Locale.getDefault()) }
    }

    @Test
    fun systemLanguageTracksLocalConfigurationWhileManualEnglishRemainsSelected() {
        val originalLocale = Locale.getDefault()
        val originalConfiguration = compose.runOnIdle {
            Configuration(compose.activity.resources.configuration)
        }
        val hostConfiguration = mutableStateOf(
            Configuration(originalConfiguration).apply { setLocale(Locale.ENGLISH) },
        )
        val fakeRepo = InstrumentationExplorerRepository()
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                CompositionLocalProvider(LocalConfiguration provides hostConfiguration.value) {
                    ShowcaseApp(
                        platformName = "Android",
                        platformDetails = "LocalConfiguration test",
                        preferencesOverride = InMemoryAppPreferences(),
                        repositoryOverride = fakeRepo,
                        tokenStoreOverride = fakeRepo,
                    )
                }
            }
        }

        fun assertTitle(title: String) {
            compose.onNodeWithText(title).assertExists()
            compose.runOnIdle {
                assertEquals(originalLocale, Locale.getDefault())
                assertEquals(
                    originalConfiguration.locales.toLanguageTags(),
                    compose.activity.resources.configuration.locales.toLanguageTags(),
                )
            }
        }

        fun setHostLocale(locale: Locale) {
            compose.runOnIdle {
                hostConfiguration.value = Configuration(hostConfiguration.value).apply {
                    setLocale(locale)
                }
            }
        }

        compose.onNodeWithTag("lang-system").performScrollTo().assertIsSelected()
        assertTitle("KrossForge Showcase")
        setHostLocale(Locale.SIMPLIFIED_CHINESE)
        compose.onNodeWithTag("lang-system").assertIsSelected()
        assertTitle("KrossForge 示例")
        setHostLocale(Locale.JAPAN)
        compose.onNodeWithTag("lang-system").assertIsSelected()
        assertTitle("KrossForge ショーケース")

        compose.onNodeWithTag("lang-en").performScrollTo().performClick().assertIsSelected()
        assertTitle("KrossForge Showcase")
        setHostLocale(Locale.ENGLISH)
        compose.onNodeWithTag("lang-en").assertIsSelected()
        assertTitle("KrossForge Showcase")
        setHostLocale(Locale.JAPAN)
        compose.onNodeWithTag("lang-en").assertIsSelected()
        assertTitle("KrossForge Showcase")

        compose.onNodeWithTag("lang-system").performScrollTo().performClick().assertIsSelected()
        assertTitle("KrossForge ショーケース")
        setHostLocale(Locale.ENGLISH)
        compose.onNodeWithTag("lang-system").assertIsSelected()
        assertTitle("KrossForge Showcase")
    }

    @Test
    fun languageSwitchDoesNotResetPageScrollToTop() {
        val fakeRepo = InstrumentationExplorerRepository()
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                ShowcaseApp(
                    platformName = "Android",
                    platformDetails = "Scroll regression test",
                    preferencesOverride = InMemoryAppPreferences(),
                    repositoryOverride = fakeRepo,
                    tokenStoreOverride = fakeRepo,
                    // 限制为窄短单列视口，避免高屏设备无需滚动就显示语言选择区。
                    modifier = Modifier.layout { measurable, constraints ->
                        val width = minOf(390.dp.roundToPx(), constraints.maxWidth)
                        val height = minOf(480.dp.roundToPx(), constraints.maxHeight)
                        val placeable = measurable.measure(Constraints.fixed(width, height))
                        layout(width, height) { placeable.placeRelative(0, 0) }
                    },
                )
            }
        }
        compose.onNodeWithTag("lang-en").performScrollTo().performClick()
        compose.onNodeWithTag("lang-ja").performScrollTo()

        fun assertPageIsScrolled() {
            val scrollRange = compose.onNodeWithTag("page-scroll")
                .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            compose.runOnIdle {
                assertTrue("语言选择区的页面滚动位置应大于 0", scrollRange.value() > 0f)
            }
        }

        assertPageIsScrolled()
        compose.onNodeWithTag("lang-ja").performClick().assertIsSelected()
        compose.onNodeWithText("KrossForge ショーケース").assertExists()
        assertPageIsScrolled()
    }

    @Test
    fun startupLogsOnlyAfterDrawingAndNotAgainAfterRecompositionOrRecreation() {
        val events = ConcurrentLinkedQueue<Triple<LogLevel, String, String>>()
        val startup = ShowcaseStartup(AppLogger { level, tag, message ->
            events.add(Triple(level, tag, message()))
        })
        val allowDrawing = mutableStateOf(false)
        val draws = AtomicInteger()
        val prefs = InMemoryAppPreferences()
        val fakeRepo = InstrumentationExplorerRepository()

        fun setShowcaseContent() {
            compose.activityRule.scenario.onActivity { activity ->
                activity.setContent {
                    ShowcaseApp(
                        platformName = "Android",
                        platformDetails = "Startup log test",
                        startup = startup,
                        preferencesOverride = prefs,
                        repositoryOverride = fakeRepo,
                        tokenStoreOverride = fakeRepo,
                        // 保留组合和布局，只暂时阻止正文绘制。
                        modifier = Modifier.drawWithContent {
                            if (allowDrawing.value) {
                                drawContent()
                                draws.incrementAndGet()
                            }
                        },
                    )
                }
            }
        }

        setShowcaseContent()
        compose.onNodeWithText("Startup log test").assertExists()
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            allowDrawing.value = true
        }
        compose.waitUntil(timeoutMillis = 5_000) { events.isNotEmpty() }
        selectTheme("dark")
        val drawsBeforeRecreation = draws.get()
        compose.activityRule.scenario.recreate()
        setShowcaseContent()
        compose.waitUntil(timeoutMillis = 5_000) { draws.get() > drawsBeforeRecreation }
        compose.runOnIdle {
            assertEquals(
                listOf(Triple(LogLevel.Info, "KrossForge", "我是 Android 平台，KrossForge 已启动，UI 首帧绘制完成。")),
                events.toList(),
            )
        }
    }

    @Test
    fun appearanceLanguageAndCountSurviveActivityRecreation() {
        compose.onNodeWithTag("theme-dark").performScrollTo().performClick()
        compose.onNodeWithTag("lang-ja").performScrollTo().performClick()
        compose.onNodeWithTag("increment").performScrollTo().performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("count").assertTextEquals("操作回数：1")
        compose.onNodeWithTag("theme-dark").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("lang-ja").performScrollTo().assertIsSelected()
        assertSystemBars(darkTheme = true)
    }

    private fun mountExplorerShowcase(): InstrumentationExplorerRepository {
        val fakeRepo = InstrumentationExplorerRepository()
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                ShowcaseApp(
                    platformName = "Android",
                    platformDetails = "Explorer UI test",
                    preferencesOverride = InMemoryAppPreferences(),
                    repositoryOverride = fakeRepo,
                    tokenStoreOverride = fakeRepo,
                )
            }
        }
        return fakeRepo
    }

    private fun selectTheme(theme: String) {
        compose.onNodeWithTag("theme-$theme").performScrollTo().performClick().assertIsSelected()
    }

    @Suppress("DEPRECATION")
    private fun assertSystemBars(darkTheme: Boolean) {
        compose.waitForIdle()
        compose.activityRule.scenario.onActivity { activity ->
            val window = activity.window
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            assertEquals(!darkTheme, controller.isAppearanceLightStatusBars)
            assertEquals(
                Build.VERSION.SDK_INT >= 26 && !darkTheme,
                controller.isAppearanceLightNavigationBars,
            )
            assertEquals(Color.TRANSPARENT, window.statusBarColor)
            if (Build.VERSION.SDK_INT >= 29) {
                assertEquals(Color.TRANSPARENT, window.navigationBarColor)
                assertTrue(window.isNavigationBarContrastEnforced)
                if (Build.VERSION.SDK_INT < 35) {
                    assertFalse(window.isStatusBarContrastEnforced)
                }
            } else {
                val expectedScrim = if (Build.VERSION.SDK_INT < 26 || darkTheme) {
                    Color.argb(0x80, 0x1b, 0x1b, 0x1b)
                } else {
                    Color.argb(0xe6, 0xff, 0xff, 0xff)
                }
                assertEquals(expectedScrim, window.navigationBarColor)
            }
        }
    }

    private class InstrumentationExplorerRepository : ExplorerRepository, ExplorerTokenStore {
        val fetchListCalls = AtomicInteger()
        private val fixedNow = Instant.fromEpochSeconds(1_796_360_000)
        private val sample = RepositorySummary(
            id = 101L,
            owner = "JetBrains",
            name = "compose-multiplatform",
            fullName = "JetBrains/compose-multiplatform",
            description = "Compose Multiplatform UI framework",
            ownerInfo = RepoOwner("JetBrains", "", "https://github.com/JetBrains"),
            stars = 18_500,
            forks = 1_300,
            openIssues = 210,
            language = "Kotlin",
            topics = listOf("compose", "kotlin-multiplatform"),
            updatedAt = fixedNow,
            htmlUrl = "https://github.com/JetBrains/compose-multiplatform",
        )
        private var savedFilter = ExplorerFilter()
        private val bookmarks = MutableStateFlow<List<RepositorySummary>>(emptyList())
        private val rateLimit = MutableStateFlow<RateLimitInfo?>(RateLimitInfo(60, 59, fixedNow, false))
        private val tokenStatus = MutableStateFlow(TokenStatus(false, TokenPersistenceMode.DeviceKeystore, true))

        override fun observeBookmarks(): Flow<List<RepositorySummary>> = bookmarks.asStateFlow()

        override fun observeBookmarkedIds(): Flow<Set<Long>> =
            bookmarks.map { list -> list.map { it.id }.toSet() }

        override fun observeRateLimit(): StateFlow<RateLimitInfo?> = rateLimit.asStateFlow()

        override fun observeTokenStatus(): StateFlow<TokenStatus> = tokenStatus.asStateFlow()

        override suspend fun loadFilter(): ExplorerFilter = savedFilter

        override suspend fun saveFilter(filter: ExplorerFilter) {
            savedFilter = filter
        }

        override suspend fun getCachedRepositories(queryKey: String): List<RepositorySummary> = emptyList()

        override suspend fun fetchRepositories(
            filter: ExplorerFilter,
            page: Int,
            forceRefresh: Boolean,
        ): ExplorerResult<ExplorerPage> {
            fetchListCalls.incrementAndGet()
            return ExplorerResult.Ok(
                ExplorerPage(
                    items = listOf(sample.copy(isBookmarked = bookmarks.value.any { it.id == sample.id })),
                    page = page,
                    hasNextPage = false,
                    totalCount = 1,
                    fetchedAt = fixedNow,
                ),
            )
        }

        override suspend fun getCachedRepositoryDetail(fullName: String): RepositoryDetail? = null

        override suspend fun fetchRepositoryDetail(
            owner: String,
            repo: String,
            forceRefresh: Boolean,
        ): ExplorerResult<RepositoryDetail> = ExplorerResult.Ok(
            RepositoryDetail(
                summary = sample.copy(isBookmarked = bookmarks.value.any { it.id == sample.id }),
                defaultBranch = "master",
                licenseName = "Apache-2.0",
                homepageUrl = "https://jetbrains.com/compose-multiplatform",
                isArchived = false,
                watchersCount = 18_500,
                releases = listOf(
                    RepositoryRelease(1L, "v1.12.2", "Compose 1.12.2", fixedNow, false, "https://github.com/JetBrains/compose-multiplatform/releases/tag/v1.12.2"),
                ),
                contributors = listOf(
                    RepositoryContributor(2L, "contributor", "", 42, "https://github.com/contributor"),
                ),
                fetchedAt = fixedNow,
                partialIssue = ExplorerIssue.RateLimited(null),
            ),
        )

        override suspend fun toggleBookmark(summary: RepositorySummary): Boolean {
            val current = bookmarks.value.toMutableList()
            val idx = current.indexOfFirst { it.id == summary.id }
            return if (idx >= 0) {
                current.removeAt(idx)
                bookmarks.value = current
                false
            } else {
                current.add(0, summary.copy(isBookmarked = true))
                bookmarks.value = current
                true
            }
        }

        override suspend fun initialize() = Unit

        override suspend fun saveToken(token: String): ExplorerResult<TokenStatus> {
            if (!isValidGitHubToken(token)) return ExplorerResult.Failed(ExplorerIssue.Unauthorized)
            val updated = TokenStatus(true, TokenPersistenceMode.DeviceKeystore, true)
            tokenStatus.value = updated
            return ExplorerResult.Ok(updated)
        }

        override suspend fun clearToken(): TokenStatus {
            val updated = TokenStatus(false, TokenPersistenceMode.DeviceKeystore, true)
            tokenStatus.value = updated
            return updated
        }
    }
}
