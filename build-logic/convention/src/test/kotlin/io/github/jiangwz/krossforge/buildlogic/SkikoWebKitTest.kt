package io.github.jiangwz.krossforge.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SkikoWebKitTest {
    private val wrapper = """export let draw = (...a) => (draw = loadedWasm._["draw"])(...a)"""

    @Test
    fun keepsLazyBindingAndLeavesUnrelatedFunctionsAlone() {
        val other = "export let helper = (...a) => other(...a)"
        val source = listOf(wrapper, other, wrapper.replace("draw", "scale_1")).joinToString("\n")
        val protected = """export let draw = (...a) => { try { return (draw = loadedWasm._["draw"])(...a) } catch (error) { throw error } }"""
        assertEquals(
            listOf(protected, other, protected.replace("draw", "scale_1")),
            protectSkikoWasmCalls(source).lines(),
        )
    }

    @Test
    fun rejectsMissingOrPartiallyRecognizedRuntime() {
        assertFailsWith<IllegalStateException> { protectSkikoWasmCalls("export const ready = true") }
        val changed = wrapper.replace("...a", "...args")
        assertFailsWith<IllegalStateException> { protectSkikoWasmCalls("$wrapper\n$changed") }
    }
}
