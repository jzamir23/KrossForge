@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.jiangwz.krossforge.workbench.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** 必须用正文所在视口的解析器注册字体，浏览器 CSS 字体不会自动进入 Skia 的回退链。 */
@Composable
internal fun rememberWorkbenchFontReady(): Boolean {
    var ready by remember { mutableStateOf(false) }
    if (!ready) {
        val resolver = LocalFontFamilyResolver.current
        val scope = rememberCoroutineScope()
        DisposableEffect(resolver) {
            val dispose = loadFont { buffer, complete ->
                val job = scope.launch {
                    val registered = resolver.registerFont(buffer)
                    ensureActive()
                    // 宿主可能已超时或终止，只有当前请求的注册结果才可放行正文。
                    if (complete(registered)) ready = true
                }
                return@loadFont { job.cancel() }
            }
            onDispose { dispose() }
        }
    }
    return ready
}

private suspend fun FontFamily.Resolver.registerFont(buffer: FontBytes): Boolean = try {
    val data = ByteArray(buffer.length) { index -> readByte(buffer, index) }
    preload(FontFamily(Font(identity = "Workbench-NotoSansSC-Regular-2.004", data = data)))
    true
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: IllegalStateException) {
    // CMP 将无法解析的字形数据包装为 IllegalStateException，交由宿主显示重试入口。
    false
}

private external interface FontBytes : JsAny {
    val length: Int
}

private fun readByte(buffer: FontBytes, index: Int): Byte = js("buffer[index]")

private fun loadFont(register: (FontBytes, (Boolean) -> Boolean) -> () -> Unit): () -> Unit =
    js("globalThis.krossforgeLoadFont(register)")
