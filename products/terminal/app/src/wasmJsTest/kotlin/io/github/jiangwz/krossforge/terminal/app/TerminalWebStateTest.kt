package io.github.jiangwz.krossforge.terminal.app

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNull

class TerminalWebStateTest {
    @Test
    fun jsExceptionInAttemptIsConvertedToNullInsteadOfEscaping() = runTest {
        assertNull(attempt<Unit> { throwJsError() })
    }
}

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun throwJsError(): Unit = js("(() => { throw new Error('denied'); })()")
