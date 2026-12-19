package io.github.jiangwz.krossforge.workbench.domain

/** 由确认页面冻结，发送前必须与当前服务及凭据版本完全一致。 */
public data class ChatTarget(
    val providerId: String,
    val revision: Long,
    val targetVersion: Long,
    val credentialGeneration: Long,
    val endpoint: String,
    val bearer: Boolean,
) {
    override fun toString(): String = "ChatTarget(已隐藏)"
}

public class ChatOptions(
    public val streaming: Boolean,
    temperature: Double? = null,
    public val maxCompletionTokens: Int? = null,
    public val includeUsage: Boolean = false,
) {
    public val temperature: Double? = if (temperature == 0.0) 0.0 else temperature
}

@OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
public class ChatRequest(
    public val runId: String,
    public val target: ChatTarget,
    public val model: String,
    public val user: String,
    public val options: ChatOptions,
    public val system: String? = null,
) {
    // 派生后只能带着来源发送，防止调用方漏传确认对象而走独立发送路径。
    private val source = kotlin.concurrent.atomics.AtomicReference<String?>(null)
    public val derived: Boolean get() = source.load() != null

    internal fun bindSource(id: String): Boolean = source.compareAndSet(null, id) || source.load() == id

    public fun validInput(): Boolean {
        val validModel = model.isNotBlank() && model.none { it.isISOControl() } && model.fits(256)
        val validText = user.isNotBlank() && user.fits(65536) && system.orEmpty().fits(65536 - user.encodeToByteArray().size)
        val validOptions = (options.temperature == null || options.temperature in 0.0..2.0) &&
            (options.maxCompletionTokens ?: 1) > 0 && (!options.includeUsage || options.streaming)
        return runId.isNotBlank() && target.providerId.isNotBlank() && validModel && validText && validOptions
    }
}

private fun String.fits(bytes: Int): Boolean = length <= bytes && try {
    encodeToByteArray(throwOnInvalidSequence = true).size <= bytes
} catch (_: CharacterCodingException) {
    false
}

public enum class NotSent { Busy, Closed, InvalidInput, InvalidAddress, StaleTarget, InvalidCredential, ConfirmationRequired, Stopped }

public enum class RejectedParameter { Temperature, MaxCompletionTokens, IncludeUsage }

public sealed interface ChatEvent {
    public data class Headers(val status: Int) : ChatEvent
    public class Text(public val value: String) : ChatEvent
    public data class Metadata(val finish: FinishReason?, val usage: TokenUsage?) : ChatEvent
}

public sealed interface ChatResult {
    public data class Rejected(val reason: NotSent) : ChatResult

    public data class Attempt(
        val diagnostics: Diagnostics,
        val rejectedParameter: RejectedParameter? = null,
        val retryAfterSeconds: Int? = null,
    ) : ChatResult
}

/** 一个产品实例持有一个执行器。回调按序执行，调用方只需追加增量。 */
public interface ChatExecutor : AutoCloseable {
    public suspend fun execute(request: ChatRequest, emit: (ChatEvent) -> Unit): ChatResult

    public fun stop(runId: String)
}
