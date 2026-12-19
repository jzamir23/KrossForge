package io.github.jiangwz.krossforge.workbench.domain

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * 一次复用对应一个不可变草稿。编辑后必须创建新草稿，旧确认不能迁移。
 * 页面展示 source 与 draft 的目标和正文，只有用户明确确认后才传入本次确认。
 */
@OptIn(ExperimentalAtomicApi::class)
public class RequestReuse private constructor(public val source: ChatRequest, public val draft: ChatRequest) {
    private val consumed = AtomicBoolean(false)
    public val requiresConfirmation: Boolean = source.target.let { old ->
        val next = draft.target
        old.providerId != next.providerId || old.endpoint != next.endpoint || old.targetVersion != next.targetVersion ||
            old.bearer != next.bearer || old.credentialGeneration != next.credentialGeneration
    }

    public class Confirmation internal constructor(internal val owner: RequestReuse)

    public fun confirm(): Confirmation = Confirmation(this)

    public fun cancel() {
        consumed.store(true)
    }

    /** 发送前仍由 Data 核对当前配置与凭据代际。 */
    public suspend fun execute(
        executor: ChatExecutor,
        current: ChatRequest,
        confirmation: Confirmation? = null,
        emit: (ChatEvent) -> Unit,
    ): ChatResult {
        if (current !== draft || (requiresConfirmation && confirmation?.owner !== this)) {
            return ChatResult.Rejected(NotSent.ConfirmationRequired)
        }
        if (!consumed.compareAndSet(false, true)) return ChatResult.Rejected(NotSent.Stopped)
        return executor.execute(draft, emit)
    }

    public companion object {
        public fun prepare(original: RunSnapshot, draft: ChatRequest): RequestReuse? {
            val source = original.request ?: return null
            if (source.runId == draft.runId || !source.isReusable() || !draft.isReusable()) return null
            if (!draft.bindSource(source.runId)) return null
            return RequestReuse(source, draft)
        }
    }
}

private fun ChatRequest.isReusable(): Boolean = validInput() && canonicalChatEndpoint(target.endpoint) == target.endpoint
