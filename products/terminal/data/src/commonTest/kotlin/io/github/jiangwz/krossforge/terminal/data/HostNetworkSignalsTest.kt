package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.HostNetworkState
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HostNetworkSignalsTest {
    @Test
    fun subscribersShareOnePlatformListenerAndRepeatedSignalsKeepTheirTimestamp() = runTest {
        val updates = MutableSharedFlow<HostNetworkSignal>(extraBufferCapacity = 8)
        var registrations = 0
        var removals = 0
        val observer = PlatformHostNetworkObserver(
            updates.onStart { registrations++ }.onCompletion { removals++ },
            backgroundScope,
        )
        val first = mutableListOf<HostNetworkState>()
        val second = mutableListOf<HostNetworkState>()
        val firstJob = backgroundScope.launch { observer.states.toList(first) }
        runCurrent()
        val wifi = HostNetworkSignal(HostNetworkStatus.Online, NetworkTransport.Wifi)
        assertTrue(updates.tryEmit(wifi))
        runCurrent()
        val secondJob = backgroundScope.launch { observer.states.toList(second) }
        runCurrent()
        assertTrue(updates.tryEmit(wifi))
        assertTrue(updates.tryEmit(HostNetworkSignal(HostNetworkStatus.Offline)))
        runCurrent()
        assertEquals(1, registrations)
        assertEquals(listOf(HostNetworkStatus.Online, HostNetworkStatus.Offline), first.map { it.status })
        assertEquals(first, second)
        firstJob.cancel()
        runCurrent()
        assertEquals(0, removals)
        secondJob.cancel()
        runCurrent()
        assertEquals(1, removals)
    }
}
