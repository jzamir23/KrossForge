package io.github.jiangwz.krossforge.showcase

import io.github.jiangwz.krossforge.showcase.resources.Res
import io.github.jiangwz.krossforge.showcase.resources.badge_version
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

class VersionBadgeTest {
    @Test
    fun versionBadgeFormatsTheBuildVersionInEveryLanguage() = runTest {
        for (language in AppLanguage.entries) {
            val badge = localizedResource(Res.string.badge_version, language)
            assertEquals("V$ShowcaseVersion", getString(badge, ShowcaseVersion), language.tag)
        }
    }
}
