package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.core.security.SecretRemoval
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.TerminalCredentialStore
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.withLock

internal class DefaultTerminalRepository(
    private val store: TerminalStore,
    private val credentials: TerminalCredentials,
    private val probe: EndpointProbe,
    private val session: TerminalAccess = TerminalAccess(store, probe, credentials),
) : TerminalRepository, TerminalCredentialStore by EndpointCredentials(store, session, credentials) {
    private val revisions = mutableMapOf<String, Any>()
    private val patrol = EndpointPatrol(endpoints()) { id, url ->
        session.lifetime.whileOpen { probeOpenEndpoint(id, url) }
    }

    override fun endpoints(): Flow<List<Endpoint>> = session.observe(session.targetChanges) { store.endpoints() }

    override fun history(id: String): Flow<List<ProbeRecord>> = session.observe(session.recordChanges) { store.history(id) }

    override suspend fun save(endpoint: Endpoint): Unit = session.lifetime.operation {
        session.mutex.withLock {
            val existing = store.state(endpoint.id)
            val changingUrl = existing != null && existing.endpoint.url != endpoint.url
            val oldSlotSnapshot = if (changingUrl && existing.hasDeviceToken) {
                credentials.tryReadSlotSnapshotForCleanup(endpoint.id)
            } else {
                null
            }
            val outcome = store.saveTarget(endpoint)
            if (outcome.urlChanged) {
                revisions[endpoint.id] = Any()
                credentials.clearSessionOnly(endpoint.id)
                if (oldSlotSnapshot != null) {
                    val removal = credentials.reject(endpoint.id, oldSlotSnapshot, waitRemoval = false)
                    if (removal == SecretRemoval.Absent) {
                        store.updateDeviceToken(endpoint.id, outcome.current.credentialGeneration, false)
                    }
                }
            }
            session.targetsChanged()
            session.historyChanged()
        }
    }

    override suspend fun delete(id: String): Boolean = session.lifetime.operation {
        session.mutex.withLock {
            val current = store.state(id) ?: return@withLock true
            if (current.hasDeviceToken) {
                if (!credentials.clearDeviceSlot(id)) return@withLock false
            } else {
                credentials.clearSessionOnly(id)
            }
            store.delete(id)
            revisions.remove(id)
            session.targetsChanged()
            session.historyChanged()
            true
        }
    }

    override suspend fun clearHistory(id: String): Unit = session.withTarget(id) {
        store.clearHistory(id)
        session.historyChanged()
    }

    override suspend fun probe(id: String): ProbeRecord = session.lifetime.operation {
        requireNotNull(probeOpenEndpoint(id, expectedUrl = null)) { "目标不存在" }
    }

    private suspend fun probeOpenEndpoint(id: String, expectedUrl: String?): ProbeRecord? {
        val request = session.mutex.withLock {
            val target = store.state(id) ?: return null
            if (expectedUrl != null && expectedUrl != target.endpoint.url) return null
            val (secret, staleAbsent) = credentials.snapshot(target)
            if (staleAbsent && target.hasDeviceToken) {
                store.updateDeviceToken(id, target.credentialGeneration, false)
            }
            Request(target.endpoint, target.credentialGeneration, secret, revisions.getOrPut(id) { Any() })
        }
        val result = probe.check(request.endpoint, request.secret?.value)
        session.mutex.withLock {
            if (revisions[id] !== request.revision) return@withLock
            // 即使历史写入失败，401 对应的旧凭据也应失效。条件删除保护并发写入的新值。
            if (result.httpStatus == 401 && request.secret != null) {
                val removal = credentials.reject(id, request.secret, waitRemoval = true)
                if (request.secret.fromDeviceSlot && removal == SecretRemoval.Absent) {
                    store.updateDeviceToken(id, request.generation, false)
                }
            }
            if (store.append(request.endpoint, result)) session.historyChanged()
        }
        return result
    }

    override suspend fun runPatrol(): Unit = patrol.run()

    private data class Request(
        val endpoint: Endpoint,
        val generation: Long,
        val secret: TokenSnapshot?,
        val revision: Any,
    )

    override fun close(): Unit = session.lifetime.close()
}
