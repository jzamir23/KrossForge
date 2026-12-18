package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import kotlin.test.Test
import kotlin.test.assertEquals

class DefaultNetworkTrackerTest {
    private val updates = mutableListOf<DefaultNetwork<Int>?>()
    private val tracker = DefaultNetworkTracker<Int>(waitForCapabilities = true) { updates += it }

    @Test
    fun lostDefaultStaysOfflineDespiteStaleSnapshotAndCapabilities() {
        tracker.available(1)
        tracker.capabilities(1, NetworkTransport.Cellular)
        tracker.lost(1)
        tracker.initialize(1)
        tracker.capabilities(1, NetworkTransport.Cellular)
        tracker.available(2)
        tracker.capabilities(2, NetworkTransport.Wifi)

        assertEquals(
            listOf(DefaultNetwork(1, NetworkTransport.Cellular), null, DefaultNetwork(2, NetworkTransport.Wifi)),
            updates,
        )
    }

    @Test
    fun oldNetworkCannotOverrideReplacementDuringHandover() {
        tracker.initialize(1)
        tracker.available(2)
        tracker.lost(1)
        tracker.capabilities(1, NetworkTransport.Wifi)
        tracker.capabilities(2, NetworkTransport.Cellular)
        tracker.lost(1)

        assertEquals(listOf<DefaultNetwork<Int>?>(DefaultNetwork(1), DefaultNetwork(2, NetworkTransport.Cellular)), updates)
    }

    @Test
    fun initialOfflineAndLegacyAvailabilityDoNotRequireCapabilitiesCallback() {
        val legacy = DefaultNetworkTracker<Int>(waitForCapabilities = false) { updates += it }
        legacy.initialize(null)
        legacy.available(1)
        legacy.capabilities(1, NetworkTransport.Ethernet)
        legacy.lost(1)

        assertEquals(listOf(null, DefaultNetwork(1), DefaultNetwork(1, NetworkTransport.Ethernet), null), updates)
    }
}
