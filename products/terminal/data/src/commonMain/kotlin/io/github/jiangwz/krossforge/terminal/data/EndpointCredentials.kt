package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.TerminalCredentialStore

internal class EndpointCredentials(
    private val store: TerminalStore,
    private val session: TerminalAccess,
    private val credentials: TerminalCredentials,
) : TerminalCredentialStore {
    override suspend fun credentialState(id: String): CredentialState = session.withTargetState(id) { current ->
        val (state, staleSlotCleaned) = credentials.state(current)
        if (staleSlotCleaned && current.hasDeviceToken) {
            store.updateDeviceToken(id, current.credentialGeneration, false)
        }
        state
    }

    override suspend fun setToken(endpoint: Endpoint, token: String): CredentialState =
        session.withTargetState(endpoint.id) { current ->
            check(current.endpoint.url == endpoint.url) { "目标地址已更改，请重新确认" }
            val (state, savedToSlot) = credentials.set(current.endpoint, current.credentialGeneration, token)
            if (savedToSlot && !current.hasDeviceToken) {
                store.updateDeviceToken(endpoint.id, current.credentialGeneration, true)
            }
            state
        }

    override suspend fun clearToken(id: String): Boolean = session.withTargetState(id) { current ->
        credentials.clearSessionOnly(id)
        if (!current.hasDeviceToken) return@withTargetState true
        val cleared = credentials.clearDeviceSlot(id)
        if (cleared) store.updateDeviceToken(id, current.credentialGeneration, false)
        cleared
    }
}
