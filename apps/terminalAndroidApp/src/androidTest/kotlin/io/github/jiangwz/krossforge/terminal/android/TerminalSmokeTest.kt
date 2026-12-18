package io.github.jiangwz.krossforge.terminal.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TerminalSmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitFor(tag: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun click(tag: String) {
        waitFor(tag)
        compose.onNodeWithTag(tag).performScrollTo().performClick()
    }

    @Test
    fun addProbeAndDeleteLoopbackTarget() {
        val name = "Loopback-" + System.nanoTime()
        waitFor("terminal-overview-list")
        compose.onNodeWithTag("terminal-overview-list").assertExists()
        click("add-target")
        waitFor("terminal-editor-scroll")
        compose.onNodeWithTag("terminal-editor-scroll").assertExists()
        compose.onNodeWithTag("vertical-scrollbar").assertIsDisplayed()
        compose.onNodeWithTag("target-name").performTextInput(name)
        compose.onNodeWithTag("target-url").performTextInput("http://127.0.0.1:1")
        click("save-target")
        waitFor("add-target")
        compose.onNodeWithText(name).performScrollTo().performClick()
        waitFor("delete-target")
        compose.onNodeWithTag("terminal-detail-list").assertExists()
        click("probe")
        waitFor("history-record")
        click("delete-target")
        compose.onNodeWithTag("confirm").performClick()
        waitFor("add-target")
        compose.onNodeWithTag("terminal-overview-list").assertExists()
        compose.onNodeWithText(name).assertDoesNotExist()
    }

    @Test
    fun rejectsPublicHttpBeforeSaving() {
        click("add-target")
        compose.onNodeWithTag("target-name").performTextInput("Service")
        compose.onNodeWithTag("target-url").performTextInput("http://example.org")
        click("save-target")
        waitFor("invalid-draft")
        compose.onNodeWithTag("invalid-draft").performScrollTo().assertIsDisplayed()
    }
}
