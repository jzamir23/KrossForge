package io.github.jiangwz.krossforge.workbench.android

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        visibleButton("swap-results")
        assertResultCardOrder(first = cardA, second = cardB)

        visibleButton("swap-results").performClick()
        compose.waitForIdle()
        assertResultCardOrder(first = cardB, second = cardA)

        compose.activityRule.scenario.recreate()

        visibleButton("swap-results")
        compose.onNodeWithTag("sample-compare").assertDoesNotExist()
        assertResultCardOrder(first = cardB, second = cardA)
    }

    private fun visibleButton(tag: String): SemanticsNodeInteraction {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
        return compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
    }

    private fun assertResultCardOrder(first: CardSpec, second: CardSpec) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(first.matcher).fetchSemanticsNodes().size == 1 &&
                compose.onAllNodes(second.matcher).fetchSemanticsNodes().size == 1
        }
        compose.waitForIdle()

        val firstNodes = compose.onAllNodes(first.matcher).fetchSemanticsNodes()
        val secondNodes = compose.onAllNodes(second.matcher).fetchSemanticsNodes()
        assertEquals("应仅存在一张 ${first.label} 结果卡", 1, firstNodes.size)
        assertEquals("应仅存在一张 ${second.label} 结果卡", 1, secondNodes.size)

        val firstNode = firstNodes.single()
        val secondNode = secondNodes.single()
        assertTrue("${first.label} 结果卡未完成布局", firstNode.layoutInfo.isPlaced)
        assertTrue("${second.label} 结果卡未完成布局", secondNode.layoutInfo.isPlaced)

        // 使用未裁剪坐标，保证第二张卡位于滚动视口外时仍能准确比较先后位置。
        val firstBounds = firstNode.unclippedBoundsInRoot()
        val secondBounds = secondNode.unclippedBoundsInRoot()
        assertTrue("${first.label} 结果卡尺寸无效: $firstBounds", firstBounds.width > 0f && firstBounds.height > 0f)
        assertTrue("${second.label} 结果卡尺寸无效: $secondBounds", secondBounds.width > 0f && secondBounds.height > 0f)

        val layoutDirection = firstNode.layoutInfo.layoutDirection
        val stackedInOrder = firstBounds.bottom <= secondBounds.top &&
            firstBounds.left < secondBounds.right &&
            secondBounds.left < firstBounds.right
        val sameRow = firstBounds.top < secondBounds.bottom && secondBounds.top < firstBounds.bottom
        val sideBySideInOrder = sameRow && if (layoutDirection == LayoutDirection.Rtl) {
            secondBounds.right <= firstBounds.left
        } else {
            firstBounds.right <= secondBounds.left
        }
        assertTrue(
            "期望 ${first.label} 排在 ${second.label} 之前，layoutDirection=$layoutDirection，" +
                "first=$firstBounds，second=$secondBounds",
            stackedInOrder || sideBySideInOrder,
        )

        compose.onNode(first.matcher).performScrollTo().assertIsDisplayed()
        compose.onNode(second.matcher).performScrollTo().assertIsDisplayed()
    }

    private fun SemanticsNode.unclippedBoundsInRoot(): Rect =
        Rect(positionInRoot, size.toSize())

    private data class CardSpec(val slot: String, val model: String) {
        val label: String = "$slot / $model"
        val matcher: SemanticsMatcher = SemanticsMatcher("ResultCard header $label") { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)
                ?.joinToString(separator = "") { it.text }
                ?.trim()
                ?: return@SemanticsMatcher false
            val parts = text.split('/').map { it.trim() }
            parts.size == 2 && parts[0] == slot && parts[1] == model
        }
    }

    private companion object {
        val cardA = CardSpec("A", "model-a")
        val cardB = CardSpec("B", "model-b")
    }
}
