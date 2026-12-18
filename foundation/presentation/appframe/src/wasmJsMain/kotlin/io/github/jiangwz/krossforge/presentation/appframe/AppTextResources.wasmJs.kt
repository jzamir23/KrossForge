package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.warn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.jetbrains.compose.resources.StringResource

@Composable
public actual fun rememberPreparedTextResources(
    allResources: Map<String, StringResource>,
    language: AppLanguage,
    logger: AppLogger?,
    logTag: String,
): PreparedTextResources {
    val currentLogger by rememberUpdatedState(logger)
    var snapshot by remember { mutableStateOf(TextResourceSnapshot()) }
    var attempt by remember { mutableStateOf(0) }
    val request = remember(allResources, language, attempt) { TextResourceRequest(language) }
    val retry: () -> Unit = remember { { attempt += 1 } }
    LaunchedEffect(request) {
        if (snapshot.phase(request) != TextResourcePhase.Ready) {
            runCatching {
                loadTextResources(allResources, language)
            }.onSuccess {
                currentCoroutineContext().ensureActive()
                snapshot = snapshot.loaded(request)
            }.onFailure { failure ->
                if (failure is CancellationException) throw failure
                if (failure is Error) throw failure
                currentCoroutineContext().ensureActive()
                snapshot = snapshot.failed(request)
                // 异常消息可能包含请求地址；只记录已知语言和异常类型。
                currentLogger?.warn(logTag) {
                    "Web 共享文案加载失败（${language.tag}，${failure::class.simpleName ?: "Exception"}），可重试。"
                }
            }
        }
    }
    return PreparedTextResources(
        displayedLanguage = snapshot.displayedLanguage,
        hostState = AppTextResourceState(
            requestedLanguageTag = language.tag,
            displayedLanguageTag = snapshot.displayedLanguage?.tag,
            phase = snapshot.phase(request),
            retry = retry,
        ),
    )
}
