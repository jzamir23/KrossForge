package io.github.jiangwz.krossforge.presentation.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 验证多端纵向滚动条滑块位置与长度比例计算逻辑。 */
class KrossForgeScrollbarsTest {
    @Test
    fun thumbTracksVisibleFractionAndBothEnds() {
        val top = assertNotNull(scrollbarThumbMetrics(0, 112, 100))
        assertEquals(0f, top.topFraction)
        assertEquals(100f / 112f, top.heightFraction, 0.001f)

        val middle = assertNotNull(scrollbarThumbMetrics(600, 2_000, 800))
        assertEquals(0.4f, middle.heightFraction, 0.001f)
        assertEquals(0.3f, middle.topFraction, 0.001f)

        val end = assertNotNull(scrollbarThumbMetrics(12, 112, 100))
        assertEquals(1f, end.topFraction + end.heightFraction, 0.001f)
        val longList = assertNotNull(scrollbarThumbMetrics(10_000, 10_000, 100))
        assertEquals(0.08f, longList.heightFraction, 0.001f)
        assertEquals(1f, longList.topFraction + longList.heightFraction, 0.001f)
    }

    @Test
    fun fittingAndUnmeasuredContentHaveNoThumb() {
        assertNull(scrollbarThumbMetrics(0, 80, 100))
        assertNull(scrollbarThumbMetrics(0, 100, 100))
        assertNull(scrollbarThumbMetrics(0, 100, 0))
        assertNull(scrollbarThumbMetrics(0, Int.MAX_VALUE, 100))
        assertNull(scrollbarThumbMetrics(Int.MAX_VALUE, 112, 100))
    }
}
