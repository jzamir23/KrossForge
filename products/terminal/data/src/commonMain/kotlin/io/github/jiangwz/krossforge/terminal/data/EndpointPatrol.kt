package io.github.jiangwz.krossforge.terminal.data

import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

internal class EndpointPatrol(
    private val endpoints: Flow<List<Endpoint>>,
    private val checkEndpoint: suspend (String, String) -> Unit,
) {
    private val patrol = Mutex()

    suspend fun run() {
        check(patrol.tryLock()) { "巡检已经运行" }
        try {
            coroutineScope {
                val jobs = mutableMapOf<Schedule, Job>()
                try {
                    endpoints.collect { targets ->
                        val schedules = targets.map { Schedule(it.id, it.url, it.intervalSeconds) }.toSet()
                        (jobs.keys - schedules).forEach { jobs.remove(it)?.cancel() }
                        schedules.forEach { schedule -> jobs.getOrPut(schedule) { launch { monitor(schedule) } } }
                    }
                } finally {
                    jobs.values.forEach { it.cancel() }
                }
            }
        } finally {
            patrol.unlock()
        }
    }

    private data class Schedule(val id: String, val url: String, val intervalSeconds: Int)

    private suspend fun monitor(endpoint: Schedule) {
        while (true) {
            // 地址暂时不匹配时跳过该次探测，调度的增删由目标流统一负责。
            checkEndpoint(endpoint.id, endpoint.url)
            delay(endpoint.intervalSeconds * 1_000L)
        }
    }
}
