package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resumeWithException
import kotlin.js.ExperimentalWasmJsInterop

internal const val TerminalWriteLockName = "krossforge.terminal.targets.v1"

/** 同源标签共享一个独占锁。隔离的内存偏好仅在当前 JS 实例同步访问。 */
@OptIn(ExperimentalWasmJsInterop::class)
internal suspend fun <T> AppPreferences.withTerminalWriteLock(action: () -> T): T {
    currentCoroutineContext().ensureActive()
    if (this is InMemoryAppPreferences) return action()
    return suspendCancellableCoroutine { continuation ->
        val controller = requestWriteLock(
            TerminalWriteLockName,
            acquired = {
                if (continuation.isActive) continuation.resumeWith(runCatching(action))
            },
            unavailable = {
                if (continuation.isActive) {
                    continuation.resumeWithException(IllegalStateException("浏览器无法锁定共享巡检存储，已保留原数据"))
                }
            },
        )
        if (controller != null) continuation.invokeOnCancellation { abortWriteLock(controller) }
    }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun requestWriteLock(name: String, acquired: () -> Unit, unavailable: () -> Unit): JsAny? = js(
    """{
        try {
            const controller = new AbortController();
            navigator.locks.request(name, { signal: controller.signal }, acquired).catch(unavailable);
            return controller;
        } catch (error) {
            unavailable();
            return null;
        }
    }""",
)

@OptIn(ExperimentalWasmJsInterop::class)
private fun abortWriteLock(controller: JsAny): Unit = js("controller.abort()")
