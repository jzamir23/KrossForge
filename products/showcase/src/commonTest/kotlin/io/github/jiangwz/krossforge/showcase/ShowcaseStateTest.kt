package io.github.jiangwz.krossforge.showcase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ShowcaseStateTest {
    @Test
    fun appearanceAndLanguageChangesPreserveCountAndResetPreservesPreferences() {
        val initial = ShowcaseState()
        val counted = initial.increment().increment()
        val dark = counted.selectTheme(ThemeMode.Dark)
        val chinese = dark.selectLanguage(LanguageMode.Chinese)
        val reset = chinese.reset()
        val incrementedAgain = reset.increment()

        assertEquals(ShowcaseState(ThemeMode.System, LanguageMode.System, 0), initial)
        assertEquals(ShowcaseState(ThemeMode.System, LanguageMode.System, 2), counted)
        assertEquals(ShowcaseState(ThemeMode.Dark, LanguageMode.System, 2), dark)
        assertEquals(ShowcaseState(ThemeMode.Dark, LanguageMode.Chinese, 2), chinese)
        assertEquals(ShowcaseState(ThemeMode.Dark, LanguageMode.Chinese, 0), reset)
        assertEquals(ShowcaseState(ThemeMode.Dark, LanguageMode.Chinese, 1), incrementedAgain)
    }

    @Test
    fun allAppearanceAndLanguageChoicesCanBeSelectedWithoutLosingOtherState() {
        val counted = ShowcaseState(interactions = 7)
        val light = counted.selectTheme(ThemeMode.Light)
        val dark = light.selectTheme(ThemeMode.Dark)
        val systemTheme = dark.selectTheme(ThemeMode.System)
        val english = systemTheme.selectLanguage(LanguageMode.English)
        val chinese = english.selectLanguage(LanguageMode.Chinese)
        val japanese = chinese.selectLanguage(LanguageMode.Japanese)
        val systemLang = japanese.selectLanguage(LanguageMode.System)

        assertEquals(ShowcaseState(ThemeMode.Light, LanguageMode.System, 7), light)
        assertEquals(ShowcaseState(ThemeMode.Dark, LanguageMode.System, 7), dark)
        assertEquals(ShowcaseState(ThemeMode.System, LanguageMode.English, 7), english)
        assertEquals(ShowcaseState(ThemeMode.System, LanguageMode.Chinese, 7), chinese)
        assertEquals(ShowcaseState(ThemeMode.System, LanguageMode.Japanese, 7), japanese)
        assertEquals(counted, systemLang)
    }

    @Test
    fun resetIsIdempotent() {
        val state = ShowcaseState(ThemeMode.Light, LanguageMode.Chinese, 12)
        assertEquals(ShowcaseState(ThemeMode.Light, LanguageMode.Chinese, 0), state.reset().reset())
    }

    @Test
    fun countSaturatesWithoutOverflowAndCanStillBeReset() {
        val last = ShowcaseState(ThemeMode.Dark, LanguageMode.English, Int.MAX_VALUE - 1).increment()
        assertEquals(Int.MAX_VALUE, last.interactions)
        assertEquals(last, last.increment())
        assertEquals(ShowcaseState(ThemeMode.Dark, LanguageMode.English, 0), last.increment().reset())
    }

    @Test
    fun negativeCountsCannotEnterTheState() {
        assertFailsWith<IllegalArgumentException> { ShowcaseState(interactions = -1) }
        assertFailsWith<IllegalArgumentException> {
            ShowcaseState().copy(interactions = Int.MIN_VALUE)
        }
    }
}
