package io.github.jiangwz.krossforge.buildlogic.quality

import kotlin.test.Test
import kotlin.test.assertFailsWith

class LocalizedStringsTest {
    private val base = "%1\$s %2\$d %%"

    @Test
    fun acceptsReorderedArgumentsAndEscapedPercent() {
        checkTranslations(mapOf("label" to base, "zh_label" to "%2\$d %1\$s", "ja_label" to base))
    }

    @Test
    fun rejectsMissingOrExtraKeys() {
        assertFailsWith<IllegalArgumentException> { checkTranslations(mapOf("label" to base, "zh_label" to base)) }
        assertFailsWith<IllegalArgumentException> { checkTranslations(mapOf("ja_extra" to base)) }
    }

    @Test
    fun rejectsChangedTypeIndexCountOrMissingArgument() {
        listOf("%1\$s %2\$s", "%1\$s %3\$d", "%1\$s %2\$d %2\$d", "%1\$s", "%1\$s %%2\$d").forEach { changed ->
            assertFailsWith<IllegalArgumentException>(changed) {
                checkTranslations(mapOf("label" to base, "zh_label" to base, "ja_label" to changed))
            }
        }
    }
}
