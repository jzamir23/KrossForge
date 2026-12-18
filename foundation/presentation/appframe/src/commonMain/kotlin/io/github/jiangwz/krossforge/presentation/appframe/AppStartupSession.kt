package io.github.jiangwz.krossforge.presentation.appframe

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import io.github.jiangwz.krossforge.core.logging.AppLogger
import io.github.jiangwz.krossforge.core.logging.info

/** 一个宿主启动会话；只在 UI 线程使用，不随界面状态存档。 */
public class AppStartupSession(
    public val logger: AppLogger,
    private val appDisplayName: String,
    private val logTag: String,
    private val publishHostReady: () -> Boolean = { true },
) {
    /** 使用默认应用名称与日志标签的便捷构造，同时兼容 `(logger) { ... }` 尾随 Lambda 与函数引用调用。 */
    public constructor(
        logger: AppLogger,
        publishHostReady: () -> Boolean = { true },
    ) : this(
        logger = logger,
        appDisplayName = DefaultAppFrameLogTag,
        logTag = DefaultAppFrameLogTag,
        publishHostReady = publishHostReady,
    )

    private var reported = false

    /** 在确认宿主持有有效视图并接收 Ready 后，记录一次进程启动首帧日志。 */
    public fun reportFirstFrame(platformName: String) {
        if (reported || !publishHostReady()) return
        reported = true
        logger.info(logTag) { "我是 $platformName 平台，$appDisplayName 已启动，UI 首帧绘制完成。" }
    }
}

/** 监测组件非零尺寸首次绘制完成信号，在副作用阶段向 [startup] 汇报首帧就绪。 */
@Composable
public fun Modifier.reportFirstDraw(
    startup: AppStartupSession,
    platformName: String,
): Modifier {
    var drawn by remember(startup) { mutableStateOf(false) }
    if (drawn) {
        // 绘制只发信号；回调与日志在绘制阶段之外执行，由启动会话去重。
        LaunchedEffect(startup) { startup.reportFirstFrame(platformName) }
        return this
    }
    return drawWithContent {
        drawContent()
        if (!drawn && size.width > 0f && size.height > 0f) drawn = true
    }
}
