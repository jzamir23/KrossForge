package io.github.jiangwz.krossforge.showcase

import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.designsystem.WindowWidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShowcaseLayoutTest {
    @Test
    fun compactWindowsUseOneColumnEvenWhenSpaceIsVeryLimited() {
        listOf(0.dp, 320.dp, 390.dp, 599.999f.dp).forEach { width ->
            val layout = showcaseLayout(width, fontScale = 1f)
            assertEquals(WindowWidthClass.Compact, layout.widthClass)
            assertFalse(layout.useTwoColumns, "Width: $width")
        }
    }

    @Test
    fun mediumClassificationAloneDoesNotForceTwoNarrowPanes() {
        val narrow = showcaseLayout(600.dp, fontScale = 1f)
        val roomy = showcaseLayout(720.dp, fontScale = 1f)
        assertEquals(WindowWidthClass.Medium, narrow.widthClass)
        assertEquals(WindowWidthClass.Medium, roomy.widthClass)
        assertFalse(narrow.useTwoColumns)
        assertTrue(roomy.useTwoColumns)
    }

    @Test
    fun largerFontsCanUseOneColumnWithoutChangingWindowClassification() {
        val normal = showcaseLayout(840.dp, fontScale = 1f)
        val large = showcaseLayout(840.dp, fontScale = 1.5f)
        assertEquals(WindowWidthClass.Expanded, normal.widthClass)
        assertEquals(normal.widthClass, large.widthClass)
        assertTrue(normal.useTwoColumns)
        assertFalse(large.useTwoColumns)
        assertFalse(showcaseLayout(1100.dp, fontScale = 2f).useTwoColumns)
    }

    @Test
    fun minimumPaneWidthBoundaryIsInclusive() {
        // 两个 420 dp 面板、24 dp 间距，以及两侧各 32 dp 的限幅页面边距。
        assertFalse(showcaseLayout(927.999f.dp, fontScale = 1.5f).useTwoColumns)
        assertTrue(showcaseLayout(928.dp, fontScale = 1.5f).useTwoColumns)
        assertTrue(showcaseLayout(928.001f.dp, fontScale = 1.5f).useTwoColumns)
    }

    @Test
    fun smallerFontsDoNotReduceTheBaselinePaneMinimum() {
        assertFalse(showcaseLayout(600.dp, fontScale = 0.5f).useTwoColumns)
        assertTrue(showcaseLayout(720.dp, fontScale = 0.5f).useTwoColumns)
    }

    @Test
    fun relativeGuttersAreClampedAndContentDoesNotGrowIndefinitely() {
        val compact = showcaseLayout(320.dp, fontScale = 1f)
        val medium = showcaseLayout(600.dp, fontScale = 1f)
        val wide = showcaseLayout(800.dp, fontScale = 1f)
        val ultraWide = showcaseLayout(2560.dp, fontScale = 1f)
        assertEquals(320.dp, compact.contentWidth)
        assertEquals(16.dp, compact.horizontalPadding)
        assertEquals(600.dp, medium.contentWidth)
        assertEquals(24.dp, medium.horizontalPadding)
        assertEquals(32.dp, wide.horizontalPadding)
        assertEquals(1200.dp, ultraWide.contentWidth)
        assertEquals(32.dp, ultraWide.horizontalPadding)
        assertTrue(ultraWide.useTwoColumns)
    }

    @Test
    fun invalidFontScalesAreRejected() {
        listOf(0f, -1f, Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY).forEach { scale ->
            assertFailsWith<IllegalArgumentException>("Font scale: $scale") {
                showcaseLayout(840.dp, fontScale = scale)
            }
        }
    }
}
