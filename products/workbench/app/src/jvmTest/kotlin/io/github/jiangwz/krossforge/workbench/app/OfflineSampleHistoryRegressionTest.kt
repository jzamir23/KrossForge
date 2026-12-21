package io.github.jiangwz.krossforge.workbench.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import io.github.jiangwz.krossforge.presentation.appframe.AppLanguage
import io.github.jiangwz.krossforge.presentation.appframe.LocalAppLanguage
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeTheme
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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineSampleHistoryRegressionTest {
    @Test
    fun historyJumpFromAToBLandsAtBEndAndPlaybackWorks() = runOnEdt {
        val harness = WorkspaceHarness()
        try {
            harness.mount()
            assertTrue(harness.isTagSelected("sample-model-model-a"))
            assertTrue(harness.isTagSelected("sample-event-5"))
            assertEquals("你好", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))

            // A（600 ms 末尾）→ 历史 → B 查看事件
            harness.clickTag("page-history")
            harness.clickTag("sample-history-inspect-model-b")

            assertTrue(harness.isTagSelected("sample-model-model-b"))
            assertTrue(harness.isTagSelected("sample-event-3"))
            for (position in 0..2) {
                assertFalse(harness.isTagSelected("sample-event-$position"))
            }
            assertEquals("你", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))
            assertFalse(harness.hasTag("sample-playback-resume"))

            // 切到 B 后点击回放应从头推进至 B 末尾
            harness.clickTag("sample-playback-play")
            assertTrue(harness.hasTag("sample-playback-pause"))
            assertFalse(harness.isTagSelected("sample-event-3"))

            // 80ms * 4 = 320ms 到达事件 0（响应头，无正文）
            harness.advanceMs(320)
            assertTrue(harness.isTagSelected("sample-event-0"))
            assertNotEquals("你", harness.textOfTag("sample-response"))

            // 200ms * 4 = 800ms 累计到达事件 2（正文 · 你）
            harness.advanceMs(480)
            assertTrue(harness.isTagSelected("sample-event-2"))
            assertEquals("你", harness.textOfTag("sample-response"))

            // 450ms * 4 = 1800ms 累计到达事件 3（流中断），回放结束
            harness.advanceMs(1_000)
            assertTrue(harness.isTagSelected("sample-event-3"))
            assertEquals("你", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun historyJumpFromBToALandsAtAEndInsteadOfReusingBIndex() = runOnEdt {
        val harness = WorkspaceHarness()
        try {
            harness.mount()
            // 先在 A 上停到中间事件 2，再切到 B，验证之后从历史跳回 A 仍落在末尾（对齐 chip 行为）
            harness.clickTag("sample-event-2")
            assertTrue(harness.isTagSelected("sample-event-2"))
            assertTrue(harness.hasTag("sample-playback-resume"))

            harness.clickTag("page-history")
            harness.clickTag("sample-history-inspect-model-b")
            assertTrue(harness.isTagSelected("sample-model-model-b"))
            assertTrue(harness.isTagSelected("sample-event-3"))
            assertTrue(harness.hasTag("sample-playback-play"))

            // B（index=3）→ 历史 → A 查看事件：不应误用 B 的 index=3，也不应回退到更早的 index=2
            harness.clickTag("page-history")
            harness.clickTag("sample-history-inspect-model-a")

            assertTrue(harness.isTagSelected("sample-model-model-a"))
            assertTrue(harness.isTagSelected("sample-event-5"))
            for (position in 0..4) {
                assertFalse(harness.isTagSelected("sample-event-$position"))
            }
            assertEquals("你好", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))
            assertFalse(harness.hasTag("sample-playback-resume"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun sameSamplePreservesPausedPositionAcrossHistoryAndRecreation() = runOnEdt {
        val harness = WorkspaceHarness()
        try {
            harness.mount()
            // 启动回放并在事件 1（150 ms 仅角色）暂停
            harness.clickTag("sample-playback-play")
            harness.advanceMs(600)
            assertTrue(harness.isTagSelected("sample-event-1"))
            harness.clickTag("sample-playback-pause")
            assertTrue(harness.hasTag("sample-playback-resume"))
            assertNotEquals("你", harness.textOfTag("sample-response"))
            assertNotEquals("你好", harness.textOfTag("sample-response"))

            // 切到历史再回到同一条样例 A：应保留事件 1 与「继续」状态
            harness.clickTag("page-history")
            harness.clickTag("sample-history-inspect-model-a")
            assertTrue(harness.isTagSelected("sample-model-model-a"))
            assertTrue(harness.isTagSelected("sample-event-1"))
            assertTrue(harness.hasTag("sample-playback-resume"))

            // 模拟宿主重建（SaveableStateRegistry 保存并恢复）：应保留样例 A 与事件 1
            harness.recreate()
            assertTrue(harness.isTagSelected("sample-model-model-a"))
            assertTrue(harness.isTagSelected("sample-event-1"))
            assertTrue(harness.hasTag("sample-playback-resume"))

            // 点击继续应从事件 1 推进到事件 2（300 ms「你」）直至末尾（600 ms「你好」）
            harness.clickTag("sample-playback-resume")
            assertTrue(harness.hasTag("sample-playback-pause"))
            harness.advanceMs(600)
            assertTrue(harness.isTagSelected("sample-event-2"))
            assertEquals("你", harness.textOfTag("sample-response"))

            harness.advanceMs(1_200)
            assertTrue(harness.isTagSelected("sample-event-5"))
            assertEquals("你好", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun pauseBeforeFirstEventPreservesStartPositionAcrossRecreation() = runOnEdt {
        val harness = WorkspaceHarness()
        try {
            harness.mount()
            // 点击回放后在首个事件（400 ms）到来前立刻暂停，此时 index = -1
            harness.clickTag("sample-playback-play")
            harness.clickTag("sample-playback-pause")
            for (position in 0..5) {
                assertFalse(harness.isTagSelected("sample-event-$position"))
            }
            assertTrue(harness.hasTag("sample-playback-resume"))

            // 重建后仍应保留 index = -1，点击继续能正常从事件 0 推进至末尾
            harness.recreate()
            for (position in 0..5) {
                assertFalse(harness.isTagSelected("sample-event-$position"))
            }
            assertTrue(harness.hasTag("sample-playback-resume"))

            harness.clickTag("sample-playback-resume")
            harness.advanceMs(400)
            assertTrue(harness.isTagSelected("sample-event-0"))
            harness.advanceMs(2_000)
            assertTrue(harness.isTagSelected("sample-event-5"))
            assertEquals("你好", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun chipSwitchStopsActivePlaybackAndLandsAtTargetEnd() = runOnEdt {
        val harness = WorkspaceHarness()
        try {
            harness.mount()
            harness.clickTag("sample-playback-play")
            harness.advanceMs(600)
            assertTrue(harness.hasTag("sample-playback-pause"))
            assertTrue(harness.isTagSelected("sample-event-1"))

            // 回放中直接点击 model-b chip：应停止回放并落到 B 的末尾
            harness.clickTag("sample-model-model-b")
            assertTrue(harness.isTagSelected("sample-model-model-b"))
            assertTrue(harness.isTagSelected("sample-event-3"))
            assertEquals("你", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))

            // 推进虚拟时间不应再被旧协程改写状态
            harness.advanceMs(2_400)
            assertTrue(harness.isTagSelected("sample-event-3"))
            assertTrue(harness.hasTag("sample-playback-play"))

            // 切回 model-a chip：应落到 A 的末尾
            harness.clickTag("sample-model-model-a")
            assertTrue(harness.isTagSelected("sample-model-model-a"))
            assertTrue(harness.isTagSelected("sample-event-5"))
            assertEquals("你好", harness.textOfTag("sample-response"))
            assertTrue(harness.hasTag("sample-playback-play"))
        } finally {
            harness.close()
        }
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

    private class WorkspaceHarness {
        private val scheduler = TestCoroutineScheduler()
        private val dispatcher = StandardTestDispatcher(scheduler)
        private val modelScope = CoroutineScope(SupervisorJob() + dispatcher)
        private val model = WorkbenchModel(modelScope) { error("离线样例回归测试不得访问真实仓库") }
        private var registry = SaveableStateRegistry(restoredValues = null) { true }
        private var frameNs = 0L
        private var lifecycleOwner: TestLifecycleOwner? = null
        private var viewModelStoreOwner: TestViewModelStoreOwner? = null
        private var scene: ImageComposeScene? = null

        fun mount(restored: Map<String, List<Any?>>? = null) {
            disposeScene()
            registry = SaveableStateRegistry(restoredValues = restored) { true }
            val currentLifecycle = TestLifecycleOwner()
            val currentStore = TestViewModelStoreOwner()
            val currentScene = ImageComposeScene(
                width = 900,
                height = 1800,
                density = Density(1f),
                coroutineContext = dispatcher,
            )
            lifecycleOwner = currentLifecycle
            viewModelStoreOwner = currentStore
            scene = currentScene
            currentScene.setContent {
                CompositionLocalProvider(
                    LocalAppLanguage provides AppLanguage.Chinese,
                    LocalLifecycleOwner provides currentLifecycle,
                    LocalViewModelStoreOwner provides currentStore,
                    LocalSaveableStateRegistry provides registry,
                ) {
                    KrossForgeTheme(darkTheme = false) {
                        WorkspacePages(model, onReady = {}, controls = {})
                    }
                }
            }
            settle()
        }

        fun recreate() {
            // 模拟 Android Bundle 序列化快照，避免后续清理旧场景的 ViewModelStore 时改写已保存的共享可变 Map。
            val saved = snapshotSavedState(registry.performSave())
            mount(restored = saved)
        }

        private fun snapshotSavedState(source: Map<String, List<Any?>>): Map<String, List<Any?>> =
            source.mapValues { (_, values) -> values.map(::copySavedValue) }

        private fun copySavedValue(value: Any?): Any? = when (value) {
            is Map<*, *> -> LinkedHashMap<Any?, Any?>().apply {
                value.forEach { (k, v) -> put(copySavedValue(k), copySavedValue(v)) }
            }
            is List<*> -> ArrayList<Any?>(value.size).apply {
                value.forEach { add(copySavedValue(it)) }
            }
            else -> value
        }

        fun advanceMs(millis: Long) {
            scheduler.advanceTimeBy(millis)
            settle()
        }

        fun settle() {
            val activeScene = requireNotNull(scene)
            repeat(8) {
                scheduler.runCurrent()
                frameNs += 16_000_000L
                activeScene.render(frameNs)
            }
            scheduler.runCurrent()
        }

        fun hasTag(tag: String): Boolean = findByTag(tag) != null

        fun isTagSelected(tag: String): Boolean =
            requireTag(tag).config.getOrNull(SemanticsProperties.Selected) == true

        fun textOfTag(tag: String): String =
            requireTag(tag).config.getOrNull(SemanticsProperties.Text)
                ?.joinToString("") { it.text }
                .orEmpty()

        fun clickTag(tag: String) {
            val node = requireTag(tag)
            val action = findClickable(node)?.config?.getOrNull(SemanticsActions.OnClick)
                ?: error("节点不可点击: $tag")
            assertTrue(action.action?.invoke() == true, "点击节点失败: $tag")
            settle()
        }

        private fun requireTag(tag: String): SemanticsNode =
            findByTag(tag) ?: error("未找到 testTag='$tag'，当前标签: ${allTags()}")

        private fun findByTag(tag: String): SemanticsNode? =
            allNodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

        private fun allTags(): List<String> =
            allNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }

        private fun allNodes(): List<SemanticsNode> {
            val activeScene = requireNotNull(scene)
            val result = mutableListOf<SemanticsNode>()
            fun visit(node: SemanticsNode) {
                result.add(node)
                node.children.forEach(::visit)
            }
            activeScene.semanticsOwners.forEach { visit(it.rootSemanticsNode) }
            return result
        }

        private fun findClickable(node: SemanticsNode): SemanticsNode? {
            var current: SemanticsNode? = node
            while (current != null) {
                if (current.config.getOrNull(SemanticsActions.OnClick) != null) return current
                current = current.parent
            }
            return null
        }

        private fun disposeScene() {
            scene?.close()
            scene = null
            lifecycleOwner?.destroy()
            lifecycleOwner = null
            viewModelStoreOwner?.viewModelStore?.clear()
            viewModelStoreOwner = null
        }

        fun close() {
            disposeScene()
            model.close()
            modelScope.cancel()
        }
    }

    private class TestLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.RESUMED
        }
        override val lifecycle: Lifecycle get() = registry

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private class TestViewModelStoreOwner : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }
}
