package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.ProbeTransportFailure

internal const val HISTORY_LIMIT = 50

internal data class StoredEndpointState(
    val endpoint: Endpoint,
    val hasDeviceToken: Boolean = false,
    val credentialGeneration: Long = 0L,
)

internal data class TargetSaveOutcome(
    val previous: StoredEndpointState?,
    val current: StoredEndpointState,
) {
    val urlChanged: Boolean
        get() = previous != null && previous.endpoint.url != current.endpoint.url
}

internal fun parseProbeStatus(raw: String): EndpointProbeStatus =
    EndpointProbeStatus.entries.firstOrNull { it.name == raw } ?: EndpointProbeStatus.Unknown

internal fun parseTransportFailure(raw: String?): ProbeTransportFailure? =
    raw?.let { name -> ProbeTransportFailure.entries.firstOrNull { it.name == name } }

internal interface TerminalStore : AutoCloseable {
    suspend fun states(): List<StoredEndpointState>
    suspend fun endpoints(): List<Endpoint> = states().map { it.endpoint }
    suspend fun state(id: String): StoredEndpointState? = states().find { it.endpoint.id == id }
    suspend fun saveTarget(endpoint: Endpoint): TargetSaveOutcome
    suspend fun save(endpoint: Endpoint) {
        saveTarget(endpoint)
    }

    suspend fun updateDeviceToken(id: String, generation: Long, present: Boolean)
    suspend fun delete(id: String)
    suspend fun history(id: String): List<ProbeRecord>

    /** 在同一写事务或同源锁内校验目标地址并追加，目标已变更时返回 false。 */
    suspend fun append(endpoint: Endpoint, record: ProbeRecord): Boolean
    suspend fun clearHistory(id: String)
}
