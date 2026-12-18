package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.preferences.AppPreferences
import io.github.jiangwz.krossforge.core.preferences.createAppPreferences
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

internal fun createTerminalStore(): TerminalStore =
    BrowserTerminalStore(createAppPreferences(namespace = "krossforge.terminal", legacyKeyGroups = setOf("targets")))

internal class BrowserTerminalStore(private val preferences: AppPreferences) : TerminalStore {
    private val json = Json { ignoreUnknownKeys = true }

    // 单键读取可见完整快照；JSON 顶层或单个损坏条目隔离降级，避免整库无法读写。
    private fun read(): Map<String, StoredEndpoint> {
        val raw = preferences.getString(STORE_KEY) ?: return emptyMap()
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyMap()
        val entries = linkedMapOf<String, StoredEndpoint>()
        for ((id, element) in root) {
            val stored = runCatching { json.decodeFromJsonElement<StoredEndpoint>(element) }.getOrNull() ?: continue
            if (stored.toStateOrNull(id) != null) entries[id] = stored
        }
        return entries
    }

    private fun write(entries: Map<String, StoredEndpoint>) {
        preferences.putString(STORE_KEY, json.encodeToString(entries))
    }

    override suspend fun states(): List<StoredEndpointState> = read()
        .mapNotNull { (id, value) -> value.toStateOrNull(id) }
        .sortedBy { it.endpoint.id }

    override suspend fun state(id: String): StoredEndpointState? = read()[id]?.toStateOrNull(id)

    override suspend fun saveTarget(endpoint: Endpoint): TargetSaveOutcome = preferences.withTerminalWriteLock {
        val entries = read()
        val existing = entries[endpoint.id]
        val previous = existing?.toStateOrNull(endpoint.id)
        val urlChanged = previous != null && previous.endpoint.url != endpoint.url
        val nextGeneration = if (urlChanged) previous.credentialGeneration + 1L else (previous?.credentialGeneration ?: 0L)
        val hasDeviceToken = previous?.hasDeviceToken ?: false
        val value = StoredEndpoint(
            name = endpoint.name,
            url = endpoint.url,
            intervalSeconds = endpoint.intervalSeconds,
            timeoutMillis = endpoint.timeoutMillis,
            slowMillis = endpoint.slowMillis,
            notes = endpoint.notes,
            hasDeviceToken = hasDeviceToken,
            credentialGeneration = nextGeneration,
            history = existing?.history.orEmpty(),
        )
        write(entries + (endpoint.id to value))
        TargetSaveOutcome(
            previous = previous,
            current = StoredEndpointState(endpoint, hasDeviceToken, nextGeneration),
        )
    }

    override suspend fun updateDeviceToken(id: String, generation: Long, present: Boolean) {
        preferences.withTerminalWriteLock {
            val entries = read()
            val current = entries[id] ?: return@withTerminalWriteLock
            if (current.credentialGeneration != generation) return@withTerminalWriteLock
            write(entries + (id to current.copy(hasDeviceToken = present)))
        }
    }

    override suspend fun delete(id: String) = preferences.withTerminalWriteLock { write(read() - id) }

    override suspend fun history(id: String): List<ProbeRecord> = read()[id]?.history.orEmpty().map {
        ProbeRecord(parseProbeStatus(it.status), it.time, it.latency, it.httpStatus, parseTransportFailure(it.transportFailure))
    }

    override suspend fun append(endpoint: Endpoint, record: ProbeRecord): Boolean = preferences.withTerminalWriteLock {
        val entries = read()
        val current = entries[endpoint.id] ?: return@withTerminalWriteLock false
        if (current.url != endpoint.url) return@withTerminalWriteLock false
        val newEntry = StoredProbe(
            status = record.status.name,
            time = record.checkedAtMillis,
            latency = record.latencyMillis,
            httpStatus = record.httpStatus,
            transportFailure = record.transportFailure?.name,
        )
        val history = (listOf(newEntry) + current.history).sortedByDescending { it.time }.take(HISTORY_LIMIT)
        write(entries + (endpoint.id to current.copy(history = history)))
        true
    }

    override suspend fun clearHistory(id: String) = preferences.withTerminalWriteLock {
        val entries = read()
        val endpoint = entries[id] ?: return@withTerminalWriteLock
        write(entries + (id to endpoint.copy(history = emptyList())))
    }

    override fun close() = Unit

    private companion object {
        const val STORE_KEY = "targets.v1"
    }
}

@Serializable
private data class StoredEndpoint(
    val name: String,
    val url: String,
    val intervalSeconds: Int,
    val timeoutMillis: Int,
    val slowMillis: Int,
    val notes: String = "",
    val hasDeviceToken: Boolean = false,
    val credentialGeneration: Long = 0L,
    val history: List<StoredProbe> = emptyList(),
)

private fun StoredEndpoint.toStateOrNull(id: String): StoredEndpointState? = runCatching {
    StoredEndpointState(
        endpoint = Endpoint(id, name, url, intervalSeconds, timeoutMillis, slowMillis, notes),
        hasDeviceToken = hasDeviceToken,
        credentialGeneration = credentialGeneration,
    )
}.getOrNull()

@Serializable
private data class StoredProbe(
    val status: String,
    val time: Long,
    val latency: Long,
    val httpStatus: Int? = null,
    val transportFailure: String? = null,
)
