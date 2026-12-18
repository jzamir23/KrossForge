package io.github.jiangwz.krossforge.workbench.data

import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.core.preferences.InMemoryAppPreferences
import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.core.security.InMemorySecureStorage
import io.github.jiangwz.krossforge.workbench.domain.StorageIssue
import io.github.jiangwz.krossforge.workbench.domain.StorageMode
import io.github.jiangwz.krossforge.workbench.domain.WorkbenchRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsException

private const val SnapshotKey = "snapshot"
internal const val WorkbenchLock = "krossforge.workbench"

public fun createWorkbenchRepository(): WorkbenchRepository =
    WorkbenchData(browserLedger()) { InMemorySecureStorage() }

internal fun browserLedger(): BrowserLedger {
    val prefs = if (locksSupported()) createAppPreferences(WorkbenchLock) else InMemoryAppPreferences()
    return BrowserLedger(prefs)
}

internal class BrowserLedger(private val prefs: AppPreferences) : LedgerStore {
    private val local = Mutex()
    override val mode = if (prefs is InMemoryAppPreferences) StorageMode.MemoryOnly else StorageMode.SharedBrowser

    override suspend fun <T> slot(id: String, action: suspend () -> T): T = local.withLock { action() }

    override suspend fun <T> access(change: (Ledger) -> T): T {
        currentCoroutineContext().ensureActive()
        return storageBoundary {
            if (mode == StorageMode.MemoryOnly) commit(change) else underLock { commit(change) }
        }
    }

    @OptIn(ExperimentalWasmJsInterop::class)
    private fun <T> commit(change: (Ledger) -> T): T = try {
        val before = prefs.getString(SnapshotKey)?.let {
            checkStored(it.fitsSnapshot())
            decodeStored<Ledger>(it).validate()
        } ?: Ledger()
        checkStored(before.providers.values.none { it.config.device || it.pending != null })
        val after = before.edit()
        val result = change(after)
        if (after != before) {
            val serialized = Json.encodeToString(after.validate())
            if (!serialized.fitsSnapshot()) fail(StorageIssue.Capacity)
            prefs.putString(SnapshotKey, serialized)
        }
        result
    } catch (_: JsException) {
        fail(StorageIssue.Unavailable)
    }
}

private fun String.fitsSnapshot(): Boolean = length <= 524288 && encodeToByteArray().size <= 524288

/** 只在浏览器的同步回调内执行读改写。等锁已释放再恢复协程，避免嵌套请求同一把锁。 */
@OptIn(ExperimentalWasmJsInterop::class)
private suspend fun <T> underLock(action: () -> T): T = suspendCancellableCoroutine { continuation ->
    var outcome: Result<T>? = null
    val controller = requestLock(
        WorkbenchLock,
        acquired = {
            if (continuation.isActive) outcome = runCatching(action)
        },
        finished = { timedOut ->
            if (continuation.isActive) {
                val issue = if (timedOut) StorageIssue.Busy else StorageIssue.Unavailable
                continuation.resumeWith(outcome ?: Result.failure(io.github.jiangwz.krossforge.workbench.domain.StorageFailure(issue)))
            }
        },
    )
    if (controller != null) continuation.invokeOnCancellation { abort(controller) }
}

@OptIn(ExperimentalWasmJsInterop::class)
private fun locksSupported(): Boolean = js(
    """(() => {
        try { return !!(globalThis.isSecureContext && navigator.locks && navigator.locks.request && globalThis.AbortController); }
        catch (_) { return false; }
    })()""",
)

@OptIn(ExperimentalWasmJsInterop::class)
private fun requestLock(name: String, acquired: () -> Unit, finished: (Boolean) -> Unit): JsAny? = js(
    """{
        let timer;
        try {
            const controller = new AbortController();
            timer = setTimeout(() => controller.abort(), 400);
            navigator.locks.request(name, {signal: controller.signal}, () => {
                clearTimeout(timer);
                acquired();
            }).then(() => finished(false), () => {
                clearTimeout(timer);
                finished(controller.signal.aborted);
            });
            return controller;
        } catch (_) {
            clearTimeout(timer);
            finished(false);
            return null;
        }
    }""",
)

@OptIn(ExperimentalWasmJsInterop::class)
private fun abort(controller: JsAny): Unit = js("controller.abort()")
