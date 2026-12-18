package io.github.jiangwz.krossforge.terminal.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkObserver
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkState
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.dsl.onClose
import kotlin.reflect.KClass
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TerminalScopeViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun patrolRestartWaitsForPreviousCancellationWithoutLockCollision() = runTest(testDispatcher) {
        val repo = FakeScopeRepository()
        val (store, model) = createModel(repo)
        try {
            model.patrol = true
            val first = launch { model.runPatrol() }
            repo.firstStarted.await()
            assertEquals(1, repo.patrolStarts)

            first.cancel()
            val second = launch { model.runPatrol() }
            runCurrent()
            repo.secondStarted.await()
            assertEquals(2, repo.patrolStarts)
            assertNull(model.notices.current)
            assertTrue(model.patrol)

            second.cancel()
            advanceUntilIdle()
        } finally {
            store.clear()
        }
    }

    @Test
    fun staleNoticeDoesNotSuppressSubsequentLockedNoticeOrGetDismissedEarly() = runTest(testDispatcher) {
        val repo = FakeScopeRepository()
        val staleDraft = repo.initial.copy(name = "stale")
        val (store, model) = createModel(repo)
        try {
            assertFalse(model.save(staleDraft, staleDraft, ""))
            val staleEvent = model.notices.current
            assertEquals(Notice.Stale, staleEvent?.notice)

            assertFalse(model.delete(repo.initial.id))
            val lockedAfterDelete = model.notices.current
            assertEquals(Notice.Locked, lockedAfterDelete?.notice)

            // 过期 Snackbar 的收尾回调不得误清后续产生的 Locked 通知。
            model.notices.dismiss(staleEvent!!.id)
            assertEquals(lockedAfterDelete, model.notices.current)

            assertFalse(model.clearToken(repo.initial.id))
            val lockedAfterClear = model.notices.current
            assertEquals(Notice.Locked, lockedAfterClear?.notice)
            assertTrue(lockedAfterClear!!.id > lockedAfterDelete!!.id)

            model.notices.dismiss(lockedAfterClear.id)
            assertNull(model.notices.current)
        } finally {
            store.clear()
        }
    }

    @Test
    fun dashboardRetainsReadyStateAcrossResubscriptionAndClearClosesKoin() = runTest(testDispatcher) {
        val repo = FakeScopeRepository()
        val (store, model) = createModel(repo)
        try {
            val collector = launch { model.dashboard.collect {} }
            advanceUntilIdle()
            assertTrue(model.dashboard.value is Dashboard.Ready)

            collector.cancel()
            advanceUntilIdle()
            assertTrue(model.dashboard.value is Dashboard.Ready)
            assertFalse(repo.closed)
        } finally {
            store.clear()
        }
        assertTrue(repo.closed)
    }

    private fun createModel(repo: FakeScopeRepository): Pair<ViewModelStore, TerminalScopeViewModel> {
        val store = ViewModelStore()
        val koin = koinApplication {
            modules(
                module {
                    single<TerminalRepository> { repo } onClose { it?.close() }
                    single<HostNetworkObserver> {
                        object : HostNetworkObserver {
                            override val states =
                                MutableStateFlow(HostNetworkState(HostNetworkStatus.Online, NetworkTransport.Wifi, 1L))
                        }
                    }
                },
            )
        }
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
                TerminalScopeViewModel(koin) as T
        }
        val provider = ViewModelProvider.create(store, factory)
        return store to provider[TerminalScopeViewModel::class]
    }
}

private class FakeScopeRepository : TerminalRepository {
    val initial = Endpoint(name = "svc", url = "https://svc.example")
    private val items = MutableStateFlow(listOf(initial))
    private var patrolRunning = false
    var patrolStarts = 0
    var closed = false
    val firstStarted = CompletableDeferred<Unit>()
    val secondStarted = CompletableDeferred<Unit>()

    override fun endpoints() = items

    override fun history(id: String) = flowOf(emptyList<ProbeRecord>())

    override suspend fun save(endpoint: Endpoint) = Unit

    override suspend fun delete(id: String): Boolean = false

    override suspend fun clearHistory(id: String) = Unit

    override suspend fun probe(id: String): ProbeRecord = error("未调用")

    override suspend fun credentialState(id: String): CredentialState = CredentialState.Unavailable

    override suspend fun setToken(endpoint: Endpoint, token: String): CredentialState = CredentialState.Unavailable

    override suspend fun clearToken(id: String): Boolean = false

    override suspend fun runPatrol() {
        check(!patrolRunning) { "巡检已经运行" }
        patrolRunning = true
        patrolStarts++
        if (patrolStarts == 1) firstStarted.complete(Unit) else secondStarted.complete(Unit)
        try {
            awaitCancellation()
        } finally {
            // 让出一次调度以模拟异步关闭窗口，验证 ViewModel 串行锁能等待上次巡检完全解锁。
            withContext(NonCancellable) {
                yield()
                patrolRunning = false
            }
        }
    }

    override fun close() {
        closed = true
    }
}
