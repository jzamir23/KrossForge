package io.github.jiangwz.krossforge.presentation.appframe

import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppFrameTest {
    private val english = TextResourceRequest(AppLanguage.English)
    private val chinese = TextResourceRequest(AppLanguage.Chinese)

    @Test
    fun systemResolvesCurrentLanguageAndManualSelectionOverridesHostLocale() {
        listOf("zh", "zh-CN", "zh-Hans-CN", "zh-TW", "ZH_cn").forEach { tag ->
            assertEquals(AppLanguage.Chinese, resolveAppLanguage(LanguageMode.System, tag))
        }
        listOf("ja", "ja-JP", "ja-Jpan-JP", "JA_jp").forEach { tag ->
            assertEquals(AppLanguage.Japanese, resolveAppLanguage(LanguageMode.System, tag))
        }
        listOf("en", "en-US", "fr-FR", "", "zho", "jpn").forEach { tag ->
            assertEquals(AppLanguage.English, resolveAppLanguage(LanguageMode.System, tag))
        }
        listOf("en-US", "zh-CN", "ja-JP").forEach { tag ->
            assertEquals(AppLanguage.English, resolveAppLanguage(LanguageMode.English, tag))
            assertEquals(AppLanguage.Chinese, resolveAppLanguage(LanguageMode.Chinese, tag))
            assertEquals(AppLanguage.Japanese, resolveAppLanguage(LanguageMode.Japanese, tag))
        }
    }

    @Test
    fun textResourceSnapshotSupportsRetryAndKeepsUsableLanguageOnSwitchFailure() {
        val initial = TextResourceSnapshot()
        assertEquals(TextResourcePhase.Loading, initial.phase(english))
        val initialFailure = initial.failed(english)
        assertNull(initialFailure.displayedLanguage)
        assertEquals(TextResourcePhase.Failed, initialFailure.phase(english))

        val englishRetry = TextResourceRequest(AppLanguage.English)
        assertEquals(TextResourcePhase.Loading, initialFailure.phase(englishRetry))
        val readyEnglish = initialFailure.loaded(englishRetry)
        assertEquals(AppLanguage.English, readyEnglish.displayedLanguage)

        val switchFailed = readyEnglish.failed(chinese)
        assertEquals(AppLanguage.English, switchFailed.displayedLanguage)
        assertEquals(TextResourcePhase.Failed, switchFailed.phase(chinese))
        assertEquals(TextResourcePhase.Loading, switchFailed.phase(TextResourceRequest(AppLanguage.Chinese)))

        val chineseRetry = TextResourceRequest(AppLanguage.Chinese)
        val readyChinese = switchFailed.loaded(chineseRetry)
        assertEquals(AppLanguage.Chinese, readyChinese.displayedLanguage)
        assertEquals(TextResourcePhase.Ready, readyChinese.phase(chineseRetry))
        assertNull(readyChinese.failedRequest)

        AppLanguage.entries.forEach { language ->
            val nativeReady = immediateTextResources(language)
            assertEquals(language, nativeReady.displayedLanguage)
            assertEquals(language.tag, nativeReady.hostState.displayedLanguageTag)
            assertEquals(TextResourcePhase.Ready, nativeReady.hostState.phase)
        }
    }

    @Test
    fun startupSessionLogsOncePerAcceptedLaunchAndSupportsCustomIdentity() {
        val events = mutableListOf<String>()
        val logger = AppLogger { level, tag, message -> events += "$level/$tag: ${message()}" }
        var acceptReady = false
        val session = AppStartupSession(
            logger = logger,
            publishHostReady = {
                if (acceptReady) events += "Ready"
                acceptReady
            },
            appDisplayName = "Terminal",
            logTag = "TerminalApp",
        )

        session.reportFirstFrame("Linux")
        assertTrue(events.isEmpty())

        acceptReady = true
        repeat(3) { session.reportFirstFrame("Linux") }
        assertEquals(
            listOf("Ready", "${LogLevel.Info}/TerminalApp: 我是 Linux 平台，Terminal 已启动，UI 首帧绘制完成。"),
            events,
        )
    }
}
