package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import io.github.jiangwz.krossforge.presentation.appframe.AppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.LocalAppLanguage
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
import io.github.jiangwz.krossforge.workbench.domain.ChatResult
import io.github.jiangwz.krossforge.workbench.domain.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SendBarRegressionTest {
    @Test
    fun wideMouseClicks() = checkLayout(1280, 800, 1f, PointerType.Mouse)

    @Test
    fun phoneTaps() = checkLayout(360, 800, 1f, PointerType.Touch)

    @Test
    fun largeFontTaps() = checkLayout(360, 800, 1.5f, PointerType.Touch)

    @Test
    fun doubleFontTaps() = checkLayout(360, 800, 2f, PointerType.Touch)

    @Test
    fun compactPhoneTaps() = checkLayout(320, 640, 1f, PointerType.Touch)

    // 预留宿主顶部栏或键盘后，操作栏仍需给可滚动正文留下空间。
    @Test
    fun shortWindowsKeepContentReachable() {
        checkLayout(640, 250, 2f, PointerType.Touch)
        checkLayout(360, 310, 2f, PointerType.Touch)
        checkLayout(320, 228, 1.5f, PointerType.Touch)
    }

    private fun checkLayout(width: Int, height: Int, fontScale: Float, pointerType: PointerType) = runOnEdt {
        for (language in AppLanguage.entries) {
            verifyRepeatedOriginClicks(width, height, fontScale, language, pointerType)
        }
    }

    @Test
    fun nullTargetShowsReachableServicesActionWithoutSendOrStopButtons() = runOnEdt {
        val store = ControlledStore().apply { services = emptyList() }
        val harness = LiveHarness(
            store = store,
            width = 360,
            height = 800,
            fontScale = 1.5f,
            language = AppLanguage.Chinese,
        )
        try {
            harness.mount()
            assertFalse(harness.hasTag("live-send"))
            assertFalse(harness.hasTag("live-stop"))
            val servicesButton = harness.bottomAction("服务")
            val bounds = servicesButton.boundsInRoot
            assertInViewport(bounds, 360, 800, "服务")
            harness.tapAt(bounds.center, PointerType.Touch)
            assertEquals(1, harness.servicesOpened)
        } finally {
            harness.close()
        }
    }

    private fun verifyRepeatedOriginClicks(
        width: Int,
        height: Int,
        fontScale: Float,
        language: AppLanguage,
        pointerType: PointerType,
    ) {
        val store = ControlledStore()
        val harness = LiveHarness(
            store = store,
            width = width,
            height = height,
            fontScale = fontScale,
            language = language,
        )
        try {
            harness.mount()
            harness.preparePrompt("合成测试输入")

            val sendBounds = harness.requireTag("live-send").boundsInRoot
            harness.assertContentVisible()
            val sendOrigin = sendBounds.center
            assertInViewport(sendBounds, width, height, "live-send ($language ${width}x$height fs=$fontScale)")

            // 第 1 击：真实坐标点击发送，启动唯一请求。
            harness.tapAt(sendOrigin, pointerType)
            assertEquals(1, store.calls.size, "首击后应只发起 1 次请求")
            assertEquals(0, store.stops, "首击后不应触发停止")
            assertTrue(harness.model.state.value.running, "首击后应保持运行态")
            assertFalse(harness.hasTag("live-send"), "运行态不应显示 live-send")

            harness.assertContentVisible()
            val stopNode = harness.requireTag("live-stop")
            val stopBounds = stopNode.boundsInRoot
            assertInViewport(stopBounds, width, height, "live-stop ($language ${width}x$height fs=$fontScale)")
            assertFalse(
                stopNode.config.getOrNull(SemanticsProperties.Focused) == true,
                "指针发送后停止按钮不应自动获焦",
            )

            // 每次都等布局更新，再点原位置。实际时间间隔由浏览器验收覆盖。
            repeat(2) { index ->
                harness.tapAt(sendOrigin, pointerType)
                assertTrue(harness.model.state.value.running, "固定原发送坐标第 ${index + 2} 击不得误停 ($language ${width}x$height fs=$fontScale)")
                assertEquals(1, store.calls.size)
                assertEquals(0, store.stops)
            }

            // 验证视觉区域与 48dp 最小触摸热区均与原发送按钮互不重叠。
            val sendTouch = sendBounds.expandToMinTouch(48f)
            val stopTouch = stopBounds.expandToMinTouch(48f)
            assertFalse(
                sendBounds.overlaps(stopBounds),
                "send($sendBounds) 与 stop($stopBounds) 视觉区域重叠 ($language ${width}x$height fs=$fontScale)",
            )
            assertFalse(
                sendTouch.overlaps(stopTouch),
                "send($sendTouch) 与 stop($stopTouch) 48dp 触摸热区重叠 ($language ${width}x$height fs=$fontScale)",
            )

            // 显式点击停止一次：立即可达并中止当前请求。
            val stopOrigin = harness.requireTag("live-stop").boundsInRoot.center
            harness.tapAt(stopOrigin, pointerType)
            assertEquals(1, store.stops, "显式点击 live-stop 应精确停止 1 次")
            assertEquals(1, store.calls.size, "停止后总请求数仍应为 1")
            assertFalse(harness.model.state.value.running, "显式停止后应退出运行态")
            val attempt = harness.model.state.value.run?.result as? ChatResult.Attempt
            assertEquals(Outcome.Stopped, attempt?.diagnostics?.outcome)
            assertTrue(harness.hasTag("live-send"), "停止完成后应恢复 live-send")

            // 对称保护：停止后在旧停止坐标误点一次，不得误触发二次发送。
            harness.tapAt(stopOrigin, pointerType)
            assertEquals(1, store.calls.size, "旧停止坐标误点不得误重发")
            assertFalse(harness.model.state.value.running, "旧停止坐标误点不得重新进入运行态")

            // 用户主动再次发送时，无需等待即可发起并完成下一次请求。
            harness.tapAt(harness.requireTag("live-send").boundsInRoot.center, pointerType)
            assertEquals(2, store.calls.size)
            assertTrue(harness.model.state.value.running)
            store.complete()
            harness.settle()
            assertFalse(harness.model.state.value.running)
            val next = harness.model.state.value.run?.result as? ChatResult.Attempt
            assertEquals(Outcome.Completed, next?.diagnostics?.outcome)
        } finally {
            harness.close()
        }
    }

    private fun assertInViewport(bounds: Rect, width: Int, height: Int, label: String) {
        assertTrue(bounds.width >= 40f && bounds.height >= 40f, "$label 按钮尺寸过小: $bounds")
        assertTrue(
            bounds.left >= 0f && bounds.top >= 0f && bounds.right <= width.toFloat() && bounds.bottom <= height.toFloat(),
            "$label 超出视口 (${width}x$height): $bounds",
        )
    }

    private fun Rect.expandToMinTouch(minSize: Float): Rect {
        val halfW = maxOf(width, minSize) / 2f
        val halfH = maxOf(height, minSize) / 2f
        return Rect(center.x - halfW, center.y - halfH, center.x + halfW, center.y + halfH)
    }

    private fun runOnEdt(block: () -> Unit) {
        var failure: Throwable? = null
        SwingUtilities.invokeAndWait {
            try {
                block()
            } catch (error: Throwable) {
                failure = error
            }
        }
        failure?.let { throw it }
    }

    private class LiveHarness(
        store: ControlledStore,
        private val width: Int,
        private val height: Int,
        private val fontScale: Float,
        private val language: AppLanguage,
    ) {
        private val scheduler = TestCoroutineScheduler()
        private val dispatcher = StandardTestDispatcher(scheduler)
        private val modelScope = CoroutineScope(SupervisorJob() + dispatcher)
        val model = WorkbenchModel(modelScope) { store }
        var servicesOpened = 0
            private set
        private var frameNs = 0L
        private var eventMs = 1_000L
        private val scene = ImageComposeScene(
            width = width,
            height = height,
            density = Density(density = 1f, fontScale = fontScale),
            coroutineContext = dispatcher,
        )

        fun mount() {
            model.refresh()
            model.showInspector(true)
            scheduler.runCurrent()
            scene.setContent {
                val state by model.state.collectAsState()
                CompositionLocalProvider(LocalAppLanguage provides language) {
                    KrossForgeTheme(darkTheme = false) {
                        LiveInspector(model, state, openServices = { servicesOpened++ }, openHistory = {})
                    }
                }
            }
            settle()
        }

        fun preparePrompt(prompt: String) {
            model.edit(model.state.value.draft.copy(user = prompt))
            settle()
        }

        fun tapAt(position: Offset, pointerType: PointerType) {
            eventMs += 100L
            scene.sendPointerEvent(
                eventType = PointerEventType.Press,
                position = position,
                timeMillis = eventMs,
                type = pointerType,
                buttons = PointerButtons(isPrimaryPressed = true),
            )
            eventMs += 16L
            scene.sendPointerEvent(
                eventType = PointerEventType.Release,
                position = position,
                timeMillis = eventMs,
                type = pointerType,
                buttons = PointerButtons(isPrimaryPressed = false),
            )
            settle()
        }

        fun settle() {
            repeat(8) {
                scheduler.runCurrent()
                frameNs += 16_000_000L
                scene.render(frameNs).close()
            }
            scheduler.runCurrent()
        }

        fun assertContentVisible() {
            val viewport = allNodes().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            // 至少容纳约两行缩放后的正文，避免短窗口只剩操作栏。
            val visible = viewport.boundsInRoot.height
            assertTrue(visible >= 40f * fontScale, "正文区高度不足: $visible ($language ${width}x$height fs=$fontScale)")
        }

        fun hasTag(tag: String): Boolean = findByTag(tag) != null

        fun requireTag(tag: String): SemanticsNode =
            findByTag(tag) ?: error("未找到 testTag='$tag'，当前标签: ${allTags()}")

        // 编辑区也有同名入口，必须命中窗口下半部的操作栏。
        fun bottomAction(text: String): SemanticsNode =
            allNodes().single { node ->
                val nodeText = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                nodeText == text && node.boundsInRoot.center.y > height / 2f &&
                    node.config.getOrNull(SemanticsActions.OnClick) != null
            }

        private fun findByTag(tag: String): SemanticsNode? =
            allNodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

        private fun allTags(): List<String> =
            allNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

        private fun allNodes(): List<SemanticsNode> {
            val result = mutableListOf<SemanticsNode>()
            fun visit(node: SemanticsNode) {
                result.add(node)
                node.children.forEach(::visit)
            }
            scene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
            return result
        }

        fun close() {
            scene.close()
            model.close()
            modelScope.cancel()
        }
    }
}
