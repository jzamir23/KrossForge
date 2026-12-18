package io.github.jiangwz.krossforge.presentation.designsystem

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WindowWidthClassTest {
    @Test
    fun breakpointsUseInclusiveLowerBounds() {
        val cases = listOf(
            0.dp to WindowWidthClass.Compact,
            320.dp to WindowWidthClass.Compact,
            599.999f.dp to WindowWidthClass.Compact,
            600.dp to WindowWidthClass.Medium,
            600.001f.dp to WindowWidthClass.Medium,
            839.999f.dp to WindowWidthClass.Medium,
            840.dp to WindowWidthClass.Expanded,
            840.001f.dp to WindowWidthClass.Expanded,
            Float.MAX_VALUE.dp to WindowWidthClass.Expanded,
        )
        cases.forEach { (width, expected) ->
            assertEquals(expected, windowWidthClass(width), "Width: " + width)
        }
    }

    @Test
    fun invalidWidthsAreRejectedRatherThanClassified() {
        val invalidWidths = listOf(
            (-0.001f).dp,
            (-600).dp,
            Float.NEGATIVE_INFINITY.dp,
            Float.POSITIVE_INFINITY.dp,
            Float.NaN.dp,
            Dp.Unspecified,
        )
        invalidWidths.forEach { width ->
            assertFailsWith<IllegalArgumentException>("Width: " + width) {
                windowWidthClass(width)
            }
        }
    }
}
