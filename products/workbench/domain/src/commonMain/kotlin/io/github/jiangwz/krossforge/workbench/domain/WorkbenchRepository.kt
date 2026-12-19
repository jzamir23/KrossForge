package io.github.jiangwz.krossforge.workbench.domain

public enum class StorageMode { Database, SharedBrowser, MemoryOnly }
public enum class CredentialState { Missing, Session, Device, Pending }
public enum class StorageIssue {
    Busy, Stale, Invalid, Unavailable, ProtectedData, CredentialLocked, MissingCredential, Unconfirmed, Capacity,
}

public class StorageFailure(public val issue: StorageIssue) : Exception(issue.name)

public class ServiceConfig(
    public val name: String,
    public val endpoint: String,
    public val model: String,
    public val bearer: Boolean,
)

public class Service(
    public val target: ChatTarget,
    public val name: String,
    public val model: String,
    public val credential: CredentialState,
    public val checkCredential: Boolean,
)

public sealed interface KeyUpdate {
    public data object Keep : KeyUpdate
    public data object Clear : KeyUpdate
    public class Replace(public val value: String, public val remember: Boolean = false) : KeyUpdate
}

public class HistoryItem(public val timeMs: Long, public val snapshot: RunSnapshot, public val pinned: Boolean)
public class Workspace(public val services: List<Service>, public val history: List<HistoryItem>, public val epoch: Long)

/** 已发出的请求即使摘要未保存也保留原终态，调用方不得据此重发。 */
public class Execution(public val result: ChatResult, public val storageIssue: StorageIssue? = null)

/** 所有变更用用户看到的目标快照做版本校验。存储操作失败抛出无敏感正文的 StorageFailure。 */
public interface WorkbenchRepository : AutoCloseable, RunHistory {
    public val mode: StorageMode
    public suspend fun refresh(): Workspace
    public suspend fun save(config: ServiceConfig, previous: ChatTarget? = null, key: KeyUpdate = KeyUpdate.Keep): Service
    public suspend fun remove(target: ChatTarget)
    public suspend fun recover(target: ChatTarget): Service?
    public suspend fun send(
        request: ChatRequest,
        reuse: RequestReuse? = null,
        confirmation: RequestReuse.Confirmation? = null,
        emit: (ChatEvent) -> Unit,
    ): Execution

    public fun stop(runId: String)
}

public interface RunHistory {
    public suspend fun clearHistory()
    public suspend fun deleteRun(id: String)
    public suspend fun pin(id: String, selected: Boolean)
    public suspend fun prepareReuse(id: String, draft: ChatRequest): RequestReuse
}
