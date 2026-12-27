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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import io.github.jiangwz.krossforge.presentation.appframe.AppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.LocalAppLanguage
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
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

    // Debian 13 的大字号操作栏可高达 233 px，给独立正文区保留至少 40.dp × fontScale。
    @Test
    fun shortWindowsKeepContentReachable() {
        checkLayout(640, 360, 2f, PointerType.Touch)
        checkLayout(360, 350, 2f, PointerType.Touch)
        checkLayout(320, 260, 1.5f, PointerType.Touch)
    }

    // 保留原短窗口尺寸。字体行高决定底栏是否固定，两种布局都要能输入、发送和停止。
    @Test
    fun shortWindowsNearLayoutThresholdKeepActionsReachable() = runOnEdt {
        val windows = listOf(Triple(640, 250, 2f), Triple(360, 310, 2f), Triple(320, 228, 1.5f))
        for ((width, height, scale) in windows) {
            for (language in AppLanguage.entries) {
                val store = ControlledStore()
                val harness = LiveHarness(store, width, height, scale, language)
                try {
                    harness.mount()
                    harness.preparePrompt("合成测试输入")
                    harness.focusPrompt()
                    val send = harness.reachableAction("live-send")
                    harness.tapAt(send.center, PointerType.Touch)
                    assertTrue(harness.model.state.value.running)
                    val stop = harness.reachableAction("live-stop")
                    assertFalse(stop.expandToMinTouch(48f).overlaps(send.expandToMinTouch(48f)))
                    harness.tapAt(stop.center, PointerType.Touch)
                    assertEquals(1, store.calls.size)
                    assertEquals(1, store.stops)
                    assertFalse(harness.model.state.value.running)
                } finally {
                    harness.close()
                }
            }
        }
    }

    @Test
    fun keyboardHeightSharesScrollWithActions() = runOnEdt {
        for (language in AppLanguage.entries) {
            for (scale in listOf(1f, 2f)) {
                val store = ControlledStore()
                val harness = LiveHarness(store, 640, 68, scale, language)
                try {
                    harness.mount()
                    harness.preparePrompt("合成测试输入")
                    harness.reveal("live-user")
                    harness.tapAt(harness.requireTag("live-user").boundsInRoot.center, PointerType.Touch)
                    assertTrue(harness.requireTag("live-user").config[SemanticsProperties.Focused])
                    val send = harness.checkScrollableBar("live-send")
                    harness.tapAt(send.center, PointerType.Touch)
                    assertTrue(harness.model.state.value.running)
                    assertTrue(harness.hasTag("live-output"))
                    repeat(2) { harness.tapAt(send.center, PointerType.Touch) }
                    assertEquals(1, store.calls.size)
                    assertEquals(0, store.stops)
                    store.emit(ChatEvent.Text("合成输出".repeat(60)))
                    harness.advanceOutput()
                    harness.reveal("live-output")
                    val stop = harness.checkScrollableBar("live-stop")
                    assertTrue(stop.right < send.left)
                    assertFalse(stop.expandToMinTouch(48f).overlaps(send.expandToMinTouch(48f)))
                    harness.tapAt(stop.center, PointerType.Touch)
                    assertEquals(1, store.stops)
                    assertFalse(harness.model.state.value.running)
                    harness.checkScrollableBar("live-send")
                    harness.tapAt(stop.center, PointerType.Touch)
                    assertEquals(1, store.calls.size)
                } finally {
                    harness.close()
                }
            }
        }
    }

    @Test
    fun keyboardResizeKeepsFocusedFieldVisible() = runOnEdt {
        val harness = LiveHarness(ControlledStore(), 900, 184, 1f, AppLanguage.Chinese)
        try {
            harness.mount()
            harness.focusPrompt()
            harness.resize(68)
            val prompt = harness.requireTag("live-user")
            assertTrue(prompt.config[SemanticsProperties.Focused])
            assertTrue(prompt.boundsInRoot.height >= 40f, "切换滚动容器后丢失输入视口")
            harness.resize(184)
            assertInViewport(harness.requireTag("live-send").boundsInRoot, 900, 184, "live-send")
        } finally {
            harness.close()
        }
    }

    @Test
    fun wideResultKeepsBothPanesReachableAcrossKeyboardResize() = runOnEdt {
        val store = ControlledStore()
        val harness = LiveHarness(store, 1088, 184, 1f, AppLanguage.Chinese)
        try {
            harness.mount()
            harness.preparePrompt("双列输入")
            harness.tapAt(harness.requireTag("live-send").boundsInRoot.center, PointerType.Touch)
            store.emit(ChatEvent.Text("双列长输出\n".repeat(80)))
            store.complete()
            harness.advanceOutput()
            assertFalse(harness.model.state.value.running)
            harness.focusPrompt()

            harness.resize(68)
            val prompt = harness.requireTag("live-user")
            assertTrue(prompt.config[SemanticsProperties.Focused])
            assertTrue(prompt.boundsInRoot.height >= 40f)
            harness.reveal("live-output")
            val output = harness.requireTag("live-output")
            assertTrue(prompt.positionInRoot.x + prompt.size.width < output.positionInRoot.x)
            assertTrue(output.size.height <= 120, "极短双列输出过高: ${output.size.height}")
            assertTrue(output.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f)
            val send = harness.checkScrollableBar("live-send")

            // 共享滚动期间切换到表单末尾，收起键盘后独立滚动区不能停留在旧焦点处。
            harness.focusLastField()
            harness.resize(184)
            harness.assertContentVisible()
            val limit = harness.requireTag("live-limit")
            assertTrue(limit.config[SemanticsProperties.Focused])
            assertEquals(limit.size.height.toFloat(), limit.boundsInRoot.height, "收起键盘后焦点字段被遮挡")
            assertInViewport(harness.requireTag("live-send").boundsInRoot, 1088, 184, "live-send")

            harness.resize(68)
            val resend = harness.checkScrollableBar("live-send")
            assertEquals(send, resend)
            harness.tapAt(resend.center, PointerType.Touch)
            assertTrue(harness.model.state.value.running)
            store.emit(ChatEvent.Text("双列长输出\n".repeat(80)))
            harness.advanceOutput()
            harness.reveal("live-output")
            val stop = harness.checkScrollableBar("live-stop")
            assertTrue(stop.right < resend.left)
            assertFalse(stop.expandToMinTouch(48f).overlaps(resend.expandToMinTouch(48f)))
            harness.tapAt(resend.center, PointerType.Touch)
            assertEquals(2, store.calls.size)
            assertEquals(0, store.stops)
            harness.tapAt(stop.center, PointerType.Touch)
            assertEquals(1, store.stops)
        } finally {
            harness.close()
        }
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
        private var height: Int,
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

        fun focusPrompt() {
            val pane = allNodes().first {
                (it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.maxValue?.invoke() ?: 0f) > 0f
            }
            val distance = requireTag("live-user").positionInRoot.y - pane.positionInRoot.y
            checkNotNull(pane.config[SemanticsActions.ScrollBy].action).invoke(0f, distance)
            repeat(5) { settle() }
            tapAt(requireTag("live-user").boundsInRoot.center, PointerType.Touch)
            assertTrue(requireTag("live-user").config[SemanticsProperties.Focused])
        }

        fun focusLastField() {
            // 从底栏逐屏回滚，按实际裁剪后的可见区域点击输入框。
            val field = requireTag("live-limit")
            val viewport = allNodes().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            val range = viewport.config[SemanticsProperties.VerticalScrollAxisRange]
            while (field.boundsInRoot.height < 40f) {
                val before = range.value()
                scrollBy(-height / 2f)
                assertTrue(range.value() < before, "无法回滚至末尾输入框")
            }
            tapAt(field.boundsInRoot.center, PointerType.Touch)
            assertTrue(requireTag("live-limit").config[SemanticsProperties.Focused])
        }

        fun resize(newHeight: Int) {
            height = newHeight
            scene.constraints = Constraints(maxWidth = width, maxHeight = height)
            repeat(5) { settle() }
        }

        fun advanceOutput() {
            scheduler.advanceUntilIdle()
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

        private fun scrollBy(distance: Float) {
            val viewport = allNodes().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            assertEquals(height.toFloat(), viewport.boundsInRoot.height)
            checkNotNull(viewport.config[SemanticsActions.ScrollBy].action).invoke(0f, distance)
            repeat(5) { settle() }
        }

        fun reveal(tag: String) {
            val node = requireTag(tag)
            scrollBy(node.positionInRoot.y + (node.size.height - height) / 2f)
            assertTrue(requireTag(tag).boundsInRoot.height >= 40f, "$tag 不可见 ($language fs=$fontScale)")
        }

        fun reachableAction(tag: String): Rect {
            val viewport = allNodes().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            if (viewport.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f) return checkScrollableBar(tag)
            assertContentVisible()
            val button = requireTag(tag)
            assertEquals(button.size.height.toFloat(), button.boundsInRoot.height)
            return button.boundsInRoot
        }

        fun checkScrollableBar(tag: String): Rect {
            // 大字体时整栏高于视口，逐项滚动检查目标、模型、计费提示及操作按钮。
            val info = requireTag("live-info")
            scrollBy(info.positionInRoot.y + info.size.height)
            assertEquals(3, info.children.size)
            if (fontScale == 1f) assertEquals(info.size.height.toFloat(), info.boundsInRoot.height)
            for (line in info.children) {
                scrollBy(line.positionInRoot.y + (line.size.height - height) / 2f)
                assertTrue(line.size.height > 0)
                val visible = line.boundsInRoot.height
                if (line.size.height < height) {
                    // 行高小于视口时必须完整露出且整体位于视口内。
                    assertEquals(line.size.height.toFloat(), visible, "$tag 信息行被裁切")
                    assertTrue(
                        line.boundsInRoot.top >= 0f && line.boundsInRoot.bottom <= height.toFloat(),
                        "$tag 信息行超出视口: ${line.boundsInRoot}",
                    )
                } else {
                    // 行高不低于视口时，允许整数像素滚动造成 1 px 的取整误差。
                    assertTrue(visible >= height - 1f, "$tag 信息行可见高度不足: $visible / $height")
                }
            }
            reveal(tag)
            val button = requireTag(tag)
            assertEquals(button.size.height.toFloat(), button.boundsInRoot.height)
            return button.boundsInRoot
        }

        fun assertContentVisible() {
            val viewport = allNodes().first { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
            // 常规窗口的外层没有滚动距离，同时检查真正的独立正文视口。
            assertEquals(0f, viewport.config[SemanticsProperties.VerticalScrollAxisRange].maxValue())
            val pane = allNodes().first {
                it != viewport && it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null
            }
            assertTrue(pane.boundsInRoot.height >= 40f * fontScale, "独立正文区高度不足: ${pane.boundsInRoot}")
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
