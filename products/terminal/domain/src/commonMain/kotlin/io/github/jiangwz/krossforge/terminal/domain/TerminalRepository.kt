package io.github.jiangwz.krossforge.terminal.domain

import kotlinx.coroutines.flow.Flow

public enum class HostNetworkStatus { Online, Offline, Unknown }

public enum class NetworkTransport { Wifi, Cellular, Ethernet, Other, Unknown }

public data class HostNetworkState(
    public val status: HostNetworkStatus,
    public val transport: NetworkTransport,
    public val changedAtMillis: Long,
)

public interface HostNetworkObserver {
    public val states: Flow<HostNetworkState>
}

/**
 * 监控目标探测状态。
 *
 * [Unknown] 表示已排除可确认网络故障后的未归类结果：非 Web 端对应未纳入分类的 HTTP 状态码（如未跳转的 3xx、403、404），
 * Web 端在 [ProbeRecord.httpStatus] 与 [ProbeRecord.transportFailure] 均为空时表示 Fetch 抛出不透明错误（CORS 拦截、TLS 或不可达）。
 */
public enum class EndpointProbeStatus { Connected, Degraded, Unreachable, ServerError, AuthFailed, Unknown }

/** 未收到 HTTP 响应时可确认的传输失败类型。浏览器不透明错误和旧记录保留空值。 */
public enum class ProbeTransportFailure { Timeout, NetworkError }

public data class ProbeRecord(
    public val status: EndpointProbeStatus,
    public val checkedAtMillis: Long,
    public val latencyMillis: Long,
    public val httpStatus: Int?,
    public val transportFailure: ProbeTransportFailure? = null,
)

/** 以最近一次在前的历史记录计算详情页统计。无法判定的探测不计入可用率。 */
public data class ProbeSummary(
    public val availability: Double?,
    public val averageLatencyMillis: Double?,
    public val consecutiveFailures: Int,
) {
    public companion object {
        public fun from(history: List<ProbeRecord>): ProbeSummary {
            val known = history.filter { it.status !in inconclusive }
            val available = known.count { it.status in healthy }
            val responses = history.filter { it.httpStatus != null }
            return ProbeSummary(
                availability = if (known.isEmpty()) null else available.toDouble() / known.size,
                averageLatencyMillis = if (responses.isEmpty()) null else responses.map { it.latencyMillis }.average(),
                consecutiveFailures = history.takeWhile { it.status !in healthy && it.status !in inconclusive }.size,
            )
        }

        private val healthy = setOf(EndpointProbeStatus.Connected, EndpointProbeStatus.Degraded)
        private val inconclusive = setOf(EndpointProbeStatus.Unknown)
    }
}

public enum class CredentialState { Missing, StoredOnDevice, SessionOnly, Unavailable }

public interface TerminalCredentialStore {
    public suspend fun credentialState(id: String): CredentialState

    /** 传入编辑页确认的目标快照。地址已被其他窗口修改时拒绝保存。 */
    public suspend fun setToken(endpoint: Endpoint, token: String): CredentialState

    public suspend fun clearToken(id: String): Boolean
}

public interface TerminalRepository : TerminalCredentialStore, AutoCloseable {
    public fun endpoints(): Flow<List<Endpoint>>

    public fun history(id: String): Flow<List<ProbeRecord>>

    public suspend fun save(endpoint: Endpoint)

    /** 凭据无法移除时保留目标，允许重试删除。 */
    public suspend fun delete(id: String): Boolean

    public suspend fun clearHistory(id: String)

    public suspend fun probe(id: String): ProbeRecord

    /** 由调用方协程拥有，取消即结束巡检。 */
    public suspend fun runPatrol()
}
