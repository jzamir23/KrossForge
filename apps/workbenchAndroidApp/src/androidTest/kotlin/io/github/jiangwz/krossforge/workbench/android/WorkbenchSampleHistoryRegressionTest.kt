package io.github.jiangwz.krossforge.workbench.android

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkbenchSampleHistoryRegressionTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun historySwitchBetweenSamplesLandsAtTargetEndAndAllowsPlayback() {
        // 初始位于调试页样例 A 末尾（600 ms / index=5）
        visibleTag("sample-model-model-a").assertIsSelected()
        visibleTag("sample-model-model-b").assertIsNotSelected()
        assertSelectedEvent(selected = 5, total = 6)
        visibleTag("sample-response").assertTextEquals("你好")
        visibleTag("sample-playback-play")
        compose.onNodeWithTag("sample-playback-resume").assertDoesNotExist()

        // A（600 ms 末尾）→ 历史 → B 查看事件：应落在 B 末尾（450 ms / index=3）且可直接回放
        visibleTag("page-history").performClick()
        visibleTag("sample-history-inspect-model-b").performClick()

        waitForSelectedTag("sample-model-model-b")
        visibleTag("sample-model-model-a").assertIsNotSelected()
        assertSelectedEvent(selected = 3, total = 4)
        visibleTag("sample-response").assertTextEquals("你")
        visibleTag("sample-playback-play")
        compose.onNodeWithTag("sample-playback-resume").assertDoesNotExist()

        // 在 B 上点击事件 1（100 ms 心跳）再点继续，验证回放推进链路正常而非空操作
        visibleTag("sample-event-1").performClick()
        assertSelectedEvent(selected = 1, total = 4)
        val waitingText = textOfTag("sample-response")
        assertTrue(waitingText.isNotEmpty())
        assertNotEquals("你", waitingText)
        visibleTag("sample-playback-resume").performClick()
        waitForTag("sample-playback-play", timeoutMillis = 10_000)
        assertSelectedEvent(selected = 3, total = 4)
        visibleTag("sample-response").assertTextEquals("你")

        // 反向切换：B（index=3）→ 历史 → A 查看事件：应落在 A 末尾（index=5），不误用 index=3
        visibleTag("page-history").performClick()
        visibleTag("sample-history-inspect-model-a").performClick()

        waitForSelectedTag("sample-model-model-a")
        visibleTag("sample-model-model-b").assertIsNotSelected()
        assertSelectedEvent(selected = 5, total = 6)
        visibleTag("sample-response").assertTextEquals("你好")
        visibleTag("sample-playback-play")
        compose.onNodeWithTag("sample-playback-resume").assertDoesNotExist()
    }

    @Test
    fun sameSamplePreservesPausedPositionAcrossHistoryAndRecreation() {
        visibleTag("sample-model-model-a").assertIsSelected()

        // 在样例 A 上停到事件 2（300 ms 正文 · 你）
        visibleTag("sample-event-2").performClick()
        assertSelectedEvent(selected = 2, total = 6)
        visibleTag("sample-response").assertTextEquals("你")
        visibleTag("sample-playback-resume")
        compose.onNodeWithTag("sample-playback-play").assertDoesNotExist()

        // 经历史返回同一条样例 A：应保留事件 2 与继续状态
        visibleTag("page-history").performClick()
        visibleTag("sample-history-inspect-model-a").performClick()

        waitForSelectedTag("sample-model-model-a")
        assertSelectedEvent(selected = 2, total = 6)
        visibleTag("sample-response").assertTextEquals("你")
        visibleTag("sample-playback-resume")

        // Activity 重建后仍应保留样例 A 与事件 2，点击继续可推进至末尾
        compose.activityRule.scenario.recreate()

        waitForSelectedTag("sample-model-model-a")
        assertSelectedEvent(selected = 2, total = 6)
        visibleTag("sample-response").assertTextEquals("你")
        visibleTag("sample-playback-resume").performClick()

        waitForTag("sample-playback-play", timeoutMillis = 10_000)
        assertSelectedEvent(selected = 5, total = 6)
        visibleTag("sample-response").assertTextEquals("你好")
    }

    private fun assertSelectedEvent(selected: Int, total: Int) {
        waitForTag("sample-event-$selected")
        for (position in 0 until total) {
            val node = visibleTag("sample-event-$position")
            if (position == selected) {
                node.assertIsSelected()
            } else {
                node.assertIsNotSelected()
            }
        }
    }

    private fun waitForTag(tag: String, timeoutMillis: Long = 5_000) {
        compose.waitUntil(timeoutMillis = timeoutMillis) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun waitForSelectedTag(tag: String, timeoutMillis: Long = 5_000) {
        compose.waitUntil(timeoutMillis = timeoutMillis) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().any {
                it.config.getOrNull(SemanticsProperties.Selected) == true
            }
        }
        compose.waitForIdle()
    }

    private fun visibleTag(tag: String): SemanticsNodeInteraction {
        waitForTag(tag)
        val node = compose.onNodeWithTag(tag)
        return runCatching { node.performScrollTo() }.getOrDefault(node).assertIsDisplayed()
    }

    private fun textOfTag(tag: String): String {
        waitForTag(tag)
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config.getOrNull(SemanticsProperties.Text)
            ?.joinToString(separator = "") { it.text }
            .orEmpty()
    }
}
