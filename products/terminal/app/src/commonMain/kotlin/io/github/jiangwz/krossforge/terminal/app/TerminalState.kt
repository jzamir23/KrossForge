package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import io.github.jiangwz.krossforge.terminal.domain.ProbeSummary
import io.github.jiangwz.krossforge.terminal.domain.ProbeTransportFailure
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import io.github.jiangwz.krossforge.terminal.domain.isValidTerminalToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt
import kotlin.time.Instant

internal val Endpoint.requiresLanAccess: Boolean
    get() {
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?').removeSuffixPort()
        return isLocalTarget && !isLoopbackHost(host.lowercase())
    }

private fun String.removeSuffixPort(): String =
    if (startsWith('[')) substringBefore(']') + "]" else substringBefore(':')

private fun isLoopbackHost(host: String): Boolean =
    host == "localhost" || host.startsWith("127.") || isLoopbackIpv6(host)

private fun isLoopbackIpv6(host: String): Boolean {
    val address = host.takeIf { it.startsWith('[') && it.endsWith(']') }?.removeSurrounding("[", "]") ?: return false
    val halves = address.split("::").takeIf { it.size <= 2 }
    val left = halves?.firstOrNull()?.let(::parseHexWords)
    val right = halves?.getOrElse(1) { "" }?.let(::parseHexWords)
    val missing = if (left != null && right != null) 8 - left.size - right.size else -1
    val valid = halves != null && if (halves.size == 1) missing == 0 else missing > 0
    return valid && left != null && right != null && (left + List(missing) { 0 } + right).let { groups ->
        groups.take(7).all { it == 0 } && groups.last() == 1
    }
}

private fun parseHexWords(part: String): List<Int>? = if (part.isEmpty()) {
    emptyList()
} else {
    val raw = part.split(':')
    raw.mapNotNull { segment -> segment.takeIf { it.length in 1..4 }?.toIntOrNull(16) }
        .takeIf { it.size == raw.size }
}

internal data class Target(val endpoint: Endpoint, val history: List<ProbeRecord>) {
    val latest = history.firstOrNull()
    val summary = ProbeSummary.from(history)
    val status = latest?.status ?: EndpointProbeStatus.Unknown
    val error = history.firstOrNull {
        it.status != EndpointProbeStatus.Connected && it.status != EndpointProbeStatus.Degraded
    }

    // 复制内容只允许来自状态、时间和统计值，排除 URL、名称、备注及凭据。
    fun diagnostic(): String = buildString {
        appendLine("KrossForge Terminal")
        appendLine("Samples: ${history.size}")
        appendLine("Availability: ${summary.availabilityText()}")
        appendLine("Mean latency: ${summary.latencyText()}")
        appendLine("Consecutive failures: ${summary.consecutiveFailures}")
        latest?.let { appendLine("${Instant.fromEpochMilliseconds(it.checkedAtMillis)} · ${it.status} · ${it.latencyMillis} ms") }
        error?.let { append("Last error: ${it.transportFailure ?: it.status} · HTTP ${it.httpStatus ?: "—"}") }
    }
}

internal fun ProbeSummary.availabilityText() = availability?.let { "${(it * 100).roundToInt()}%" } ?: "—"

internal fun ProbeSummary.latencyText() = averageLatencyMillis?.let { "${it.roundToInt()} ms" } ?: "—"

internal enum class Failure { Timeout, Network, Authentication, Server, Offline, Opaque, Other }

internal fun ProbeRecord.failure(host: HostNetworkStatus, web: Boolean): Failure = when {
    transportFailure == ProbeTransportFailure.Timeout -> Failure.Timeout
    transportFailure == ProbeTransportFailure.NetworkError -> Failure.Network
    status == EndpointProbeStatus.AuthFailed -> Failure.Authentication
    status == EndpointProbeStatus.ServerError -> Failure.Server
    web && status == EndpointProbeStatus.Unknown && httpStatus == null ->
        if (host == HostNetworkStatus.Offline) Failure.Offline else Failure.Opaque
    else -> Failure.Other
}

internal data class Draft(
    val name: String = "",
    val url: String = "",
    val interval: Int = 30,
    val timeout: String = "5000",
    val slow: String = "1000",
    val notes: String = "",
) {
    constructor(item: Endpoint) : this(
        item.name, item.url, item.intervalSeconds, item.timeoutMillis.toString(), item.slowMillis.toString(), item.notes,
    )

    fun validate(original: Endpoint?, token: String): Endpoint? = try {
        require(token.isEmpty() || isValidTerminalToken(token))
        val item = Endpoint(
            name = name.trim(), url = url.trim(), notes = notes, intervalSeconds = interval,
            timeoutMillis = timeout.toInt(), slowMillis = slow.toInt(),
        )
        if (original == null) item else item.copy(id = original.id)
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal enum class Notice { Error, Locked, Stale, Session, TokenFailed, Copied, Denied }

internal data class NoticeEvent(val id: Long, val notice: Notice)

internal class NoticeState {
    private var nextId = 0L
    var current by mutableStateOf<NoticeEvent?>(null)
        private set

    fun post(notice: Notice) {
        current = NoticeEvent(++nextId, notice)
    }

    fun dismiss(id: Long) {
        if (current?.id == id) current = null
    }
}

internal suspend fun TerminalRepository.saveDraft(original: Endpoint?, item: Endpoint, token: String): Notice? {
    if (endpoints().first().find { it.id == item.id } != original) return Notice.Stale
    save(item)
    if (token.isEmpty()) return null
    // 目标和密钥库无法跨介质原子提交。密钥写入失败时明确报告已保存的目标，避免重试新增重复目标。
    return when (attempt { setToken(item, token) }) {
        CredentialState.StoredOnDevice -> null
        CredentialState.SessionOnly -> Notice.Session
        else -> Notice.TokenFailed
    }
}

// 平台存储与浏览器互操作异常（含 Wasm JsException）不携带正文进入 UI；取消与致命 Error 继续上抛。
internal suspend fun <T : Any> attempt(action: suspend () -> T): T? = runCatching { action() }.getOrElse {
    if (it is CancellationException || it is Error) throw it
    null
}
