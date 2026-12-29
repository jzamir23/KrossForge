package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.appframe.AppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.LocalAppLanguage
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LiveOutputRegressionTest {
    @Test
    fun completionKeepsLastLineVisibleAfterRotatingDuringStream() = withScene {
        repeat(28) { index ->
            append(index + 1)
            if (index == 2) resize(667, 375)
            if (index == 9) resize(375, 667)
        }
        assertOverflowing("收到第 28 段")
        assertLastLineVisible("收到第 28 段")
        complete()
        assertFalse(hasJumpAction())
        assertOverflowing("输出不变，结束后宿主标题加高 26 dp")
        assertLastLineVisible("输出不变，结束后宿主标题加高 26 dp")
    }

    @Test
    fun resizeKeepsLastLineVisibleWithoutMoreText() = withScene {
        resize(667, 375)
        repeat(28) { append(it + 1) }
        assertOverflowing("横屏收到第 28 段")
        assertLastLineVisible("横屏收到第 28 段")
        resize(375, 667)
        assertFalse(hasJumpAction())
        assertOverflowing("输出不变，转至竖屏")
        assertLastLineVisible("输出不变，转至竖屏")
    }

    @Test
    fun scrollingUpPreservesReadingPositionUntilJumpToLatest() = withScene {
        repeat(25) { append(it + 1) }
        assertOverflowing("收到第 25 段")
        assertLastLineVisible("收到第 25 段")
        scrollUp()
        assertTrue(hasJumpAction())
        val readingPosition = outputPosition()
        (26..28).forEach(::append)
        complete()
        assertTrue(hasJumpAction())
        assertEquals(readingPosition, outputPosition(), "追加内容和完成重排后仍在原阅读位置")
        jumpToLatest()
        assertFalse(hasJumpAction())
        assertLastLineVisible("点击回到最新")
    }

    @Test
    fun jumpingToLatestWhileBackwardFlingIsMovingKeepsTheTailVisible() = withScene {
        append("方向变化不应断流。".repeat(240) + "这是本次输出末尾。")
        assertLastLineVisible("开始向前文滑动前")
        startBackwardFling()
        jumpToLatest()
        assertFalse(hasJumpAction())
        assertLastLineVisible("惯性滚动中触发回到最新")
    }

    @Test
    fun appendingAcrossMultipleBlocksFollowsTheActualLastLineThroughReflow() = withScene {
        append("甲".repeat(TextBlockSize - 7))
        assertLastLineVisible("即将写满首块")
        append("旋转第一段：方向变化不应断流。")
        assertLastLineVisible("新增内容跨过首个块边界")
        append("乙".repeat(TextBlockSize + 19) + "这是唯一的最后一行。")
        assertLastLineVisible("继续追加并跨入第三块")
        resize(667, 375)
        assertLastLineVisible("横屏重排后仍显示第三块末行")
        resize(375, 667)
        complete()
        assertFalse(hasJumpAction())
        assertLastLineVisible("多块输出结束并重排")
    }

    @Test
    fun userScrollPreemptionAllowsTheNextAutomaticScroll() = runTest {
        val scroll = ScrollableState { it }
        val mutationStarted = CompletableDeferred<Unit>()
        val nextOutputArrived = CompletableDeferred<Unit>()
        var nextScroll = 0f
        val observer = launch {
            scrollOutputToTail {
                scroll.scroll {
                    mutationStarted.complete(Unit)
                    awaitCancellation()
                }
            }
            nextOutputArrived.await()
            scrollOutputToTail { scroll.scroll { nextScroll = scrollBy(36f) } }
        }
        mutationStarted.await()
        scroll.scroll(MutatePriority.UserInput) { assertEquals(-18f, scrollBy(-18f)) }
        nextOutputArrived.complete(Unit)
        observer.join()
        assertEquals(36f, nextScroll, "用户输入抢占一次定位后，观察协程仍可处理下一次跟随")
    }

    @Test
    fun cancellingTheObserverStopsAutomaticScrolling() = runTest {
        val scroll = ScrollableState { it }
        val mutationStarted = CompletableDeferred<Unit>()
        var continuedAfterCancellation = false
        val observer = launch {
            scrollOutputToTail {
                scroll.scroll {
                    mutationStarted.complete(Unit)
                    awaitCancellation()
                }
            }
            continuedAfterCancellation = true
        }
        mutationStarted.await()
        observer.cancelAndJoin()
        assertFalse(continuedAfterCancellation, "页面取消观察协程时，定位边界必须传播取消")
    }

    private fun withScene(block: OutputScene.() -> Unit) {
        var failure: Throwable? = null
        SwingUtilities.invokeAndWait {
            val harness = OutputScene()
            try {
                harness.mount()
                harness.block()
            } catch (error: Throwable) {
                failure = error
            } finally {
                harness.close()
            }
        }
        failure?.let { throw it }
    }

    private class OutputScene {
        private val scheduler = TestCoroutineScheduler()
        private val dispatcher = StandardTestDispatcher(scheduler)
        private val scope = CoroutineScope(dispatcher)
        private val model = WorkbenchModel(scope) { error("离屏布局测试无需仓库") }
        private val request = checkNotNull(samples.first().snapshot.request)
        private var run by mutableStateOf(LiveRun(request, status = 200))
        private var frameNs = 0L
        private val scene = ImageComposeScene(width = 667, height = 667, coroutineContext = dispatcher)

        fun mount() {
            scene.setContent {
                CompositionLocalProvider(LocalAppLanguage provides AppLanguage.Chinese) {
                    KrossForgeTheme(darkTheme = false) {
                        Column(Modifier.fillMaxSize()) {
                            // 模拟手动联验宿主的标题与场景条，终态标题多一枚按钮。
                            Spacer(Modifier.height(if (run.result == null) 72.dp else 98.dp))
                            LiveInspector(model, WorkbenchState(draft = request.asDraft(request.target), run = run), {}, {})
                        }
                    }
                }
            }
            resize(375, 667)
        }

        fun append(index: Int) = append("${if (run.output.isEmpty()) "" else "\n"}旋转$index：方向变化不应断流。")

        fun append(text: String) {
            scheduler.advanceTimeBy(750)
            run = run.copy(output = run.output + text)
            renderUntilIdle()
        }

        fun complete() {
            run = run.copy(result = ChatResult.Attempt(samples.first().metrics))
            renderUntilIdle()
        }

        fun resize(width: Int, height: Int) {
            scene.constraints = Constraints(maxWidth = width, maxHeight = height)
            renderUntilIdle()
        }

        fun scrollUp() {
            val center = outputList().boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, center, timeMillis = 1_000, type = PointerType.Touch)
            scene.sendPointerEvent(PointerEventType.Move, center + Offset(0f, 72f), timeMillis = 1_160, type = PointerType.Touch)
            scene.sendPointerEvent(PointerEventType.Release, center + Offset(0f, 72f), timeMillis = 1_320, type = PointerType.Touch)
            renderUntilIdle()
        }

        fun startBackwardFling() {
            val center = outputList().boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, center, timeMillis = 1_000, type = PointerType.Touch)
            for (step in 1..6) {
                scene.sendPointerEvent(
                    PointerEventType.Move,
                    center + Offset(0f, step * 16f),
                    timeMillis = 1_000L + step * 8,
                    type = PointerType.Touch,
                )
            }
            renderFrame()
            assertTrue(hasJumpAction(), "触摸拖动进入前文后应显示回到最新")
            var before = outputScrollOffset()
            scene.sendPointerEvent(PointerEventType.Release, center + Offset(0f, 96f), timeMillis = 1_052, type = PointerType.Touch)
            // 释放手指后不再输入。观察到滚动位置继续回退才触发操作，确保覆盖惯性阶段。
            repeat(8) {
                renderFrame()
                val after = outputScrollOffset()
                if (after < before) return
                before = after
            }
            error("释放手指后未观察到向前文的惯性滚动")
        }

        fun hasJumpAction() = jumpAction() != null

        fun jumpToLatest() {
            checkNotNull(jumpAction()?.config?.getOrNull(SemanticsActions.OnClick)?.action).invoke()
            renderUntilIdle()
        }

        fun outputPosition(): Float = outputTail().positionInRoot.y - outputList().positionInRoot.y

        fun assertOverflowing(step: String) {
            val position = outputPosition()
            val maxScroll = outputList().config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
            assertTrue(position < 0f, "$step，输出未向上溢出视口：outputPosition=$position")
            assertTrue(maxScroll > 0f, "$step，输出列表无可滚动余量：maxScroll=$maxScroll")
        }

        fun assertLastLineVisible(step: String) {
            val text = outputTail()
            val layouts = mutableListOf<TextLayoutResult>()
            checkNotNull(text.config[SemanticsActions.GetTextLayoutResult].action).invoke(layouts)
            val layout = layouts.single()
            val lastLine = layout.lineCount - 1
            val lastLineTop = text.positionInRoot.y + layout.getLineTop(lastLine)
            val lastLineBottom = text.positionInRoot.y + layout.getLineBottom(lastLine)
            val visible = text.boundsInRoot
            assertTrue(
                lastLineTop >= visible.top && lastLineBottom <= visible.bottom,
                "$step，末行范围 $lastLineTop..$lastLineBottom，文本可见区域 $visible，输出视口 ${outputList().boundsInRoot}",
            )
        }

        private fun outputList() = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "live-output" }

        private fun outputScrollOffset() = outputList().config[SemanticsProperties.VerticalScrollAxisRange].value()

        private fun outputTail(): SemanticsNode {
            val lastBlock = (run.output.length - 1) / TextBlockSize
            val tail = run.output.substring(run.output.textBoundary(lastBlock))
            return assertNotNull(nodes().firstOrNull { it.text() == tail }, "未布局第 ${lastBlock + 1} 块输出末尾")
        }

        private fun jumpAction() = nodes().firstOrNull { it.text() == "回到最新" && SemanticsActions.OnClick in it.config }

        private fun SemanticsNode.text() = config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

        private fun nodes(): Sequence<SemanticsNode> =
            scene.semanticsOwners.asSequence().flatMap { walk(it.rootSemanticsNode) }

        private fun walk(node: SemanticsNode): Sequence<SemanticsNode> =
            sequenceOf(node) + node.children.asSequence().flatMap(::walk)

        private fun renderUntilIdle() {
            repeat(120) {
                renderFrame()
                if (!scene.hasInvalidations()) return
            }
            error("Compose 场景未稳定")
        }

        private fun renderFrame() {
            scheduler.runCurrent()
            frameNs += 16_000_000L
            scene.render(frameNs).close()
            scheduler.runCurrent()
        }

        fun close() {
            scene.close()
            model.close()
            scope.cancel()
        }
    }
}
