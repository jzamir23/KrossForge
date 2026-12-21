package io.github.jiangwz.krossforge.workbench.app

import io.github.jiangwz.krossforge.workbench.domain.ChatEvent
import io.github.jiangwz.krossforge.workbench.domain.ChatRequest
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

// 首段直接交付。后续分片由传输线程入队，主线程每批只生成一份正文快照，静默时也能显示末段。
internal class RunEvents(private val model: WorkbenchModel, private val request: ChatRequest) {
    private val chunks = Channel<String>(Channel.UNLIMITED)
    private val scheduled = MutableStateFlow(false)
    private val output = StringBuilder()

    fun accept(event: ChatEvent) {
        val state = model.state.value
        if (state.stopping || state.run?.request !== request || !state.running) return
        when (event) {
            is ChatEvent.Headers -> publish { it.copy(status = event.status) }
            is ChatEvent.Metadata -> publish { it.copy(usage = event.usage ?: it.usage, finish = event.finish ?: it.finish) }
            is ChatEvent.Text -> {
                chunks.trySend(event.value)
                if (state.run.output.isEmpty()) publish { it.copy(output = event.value) }
                if (scheduled.compareAndSet(false, true)) {
                    model.scope.launch {
                        delay(16)
                        flush()
                    }
                }
            }
        }
    }

    fun flush() {
        scheduled.value = false
        while (true) output.append(chunks.tryReceive().getOrNull() ?: break)
        val text = output.toString()
        publish { it.copy(output = text) }
    }

    private fun publish(transform: (LiveRun) -> LiveRun) {
        model.update {
            val run = it.run
            if (run?.request === request && run.result == null) it.copy(run = transform(run)) else it
        }
    }
}
