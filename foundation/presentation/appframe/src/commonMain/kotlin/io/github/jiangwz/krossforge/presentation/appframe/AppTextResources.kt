package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import io.github.jiangwz.krossforge.core.logging.AppLogger
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

internal const val DefaultAppFrameLogTag: String = "KrossForge"

/** 共享多语种文本资源在当前语言请求下的准备阶段。 */
public enum class TextResourcePhase {
    Loading,
    Ready,
    Failed,
}

/** 宿主仅接收加载状态与显式重试入口，不负责解析或修改共享资源。 */
public class AppTextResourceState internal constructor(
    public val requestedLanguageTag: String,
    public val displayedLanguageTag: String?,
    public val phase: TextResourcePhase,
    public val retry: () -> Unit,
)

// 每次语言切换或重试赋予独立请求身份，避免切回旧语言时复用历史失败状态。
internal class TextResourceRequest(val language: AppLanguage)

internal data class TextResourceSnapshot(
    val displayedLanguage: AppLanguage? = null,
    val completedRequest: TextResourceRequest? = null,
    val failedRequest: TextResourceRequest? = null,
) {
    fun phase(request: TextResourceRequest): TextResourcePhase = when (request) {
        completedRequest -> TextResourcePhase.Ready
        failedRequest -> TextResourcePhase.Failed
        else -> TextResourcePhase.Loading
    }

    fun loaded(request: TextResourceRequest): TextResourceSnapshot =
        copy(displayedLanguage = request.language, completedRequest = request, failedRequest = null)

    fun failed(request: TextResourceRequest): TextResourceSnapshot = copy(failedRequest = request)
}

/** 供产品根入口渲染与向宿主汇报的多语种资源准备结果。 */
public data class PreparedTextResources(
    public val displayedLanguage: AppLanguage?,
    public val hostState: AppTextResourceState,
)

private val noTextResourceRetry: () -> Unit = {}

internal fun immediateTextResources(language: AppLanguage): PreparedTextResources = PreparedTextResources(
    displayedLanguage = language,
    hostState = AppTextResourceState(language.tag, language.tag, TextResourcePhase.Ready, noTextResourceRetry),
)

/** 在进入业务 UI 前准备当前语言的共享文案（Web 端显式预读并在失败时保留旧语言，原生端立即就绪）。 */
@Composable
public expect fun rememberPreparedTextResources(
    allResources: Map<String, StringResource>,
    language: AppLanguage,
    logger: AppLogger?,
    logTag: String = DefaultAppFrameLogTag,
): PreparedTextResources

internal suspend fun loadTextResources(
    allResources: Map<String, StringResource>,
    language: AppLanguage,
) {
    // 全量预读当前语言，避免 Web stringResource 在内部捕获下载/解析错误后只留下空字符串。
    baseStringResources(allResources).values.forEach { resource ->
        getString(localizedResource(allResources, resource, language))
    }
}
