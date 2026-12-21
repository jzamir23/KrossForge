package io.github.jiangwz.krossforge.workbench.android

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkbenchSmokeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun sampleComparisonSurvivesActivityRecreation() {
        visibleButton("sample-compare").performClick()
        visibleButton("swap-results").performClick()
        compose.waitForIdle()

        compose.activityRule.scenario.recreate()

        visibleButton("swap-results")
        compose.onNodeWithTag("sample-compare").assertDoesNotExist()
    }

    private fun visibleButton(tag: String): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        return compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
    }
}
