package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jiangwz.krossforge.terminal.data.TerminalDataPlatform
import io.github.jiangwz.krossforge.terminal.data.terminalDataModule
import io.github.jiangwz.krossforge.terminal.domain.CredentialState
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkObserver
import io.github.jiangwz.krossforge.terminal.domain.TerminalRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication

@Composable
internal expect fun terminalPlatformFactory(): () -> TerminalDataPlatform

internal sealed interface Dashboard {
    data object Loading : Dashboard
    data object Failed : Dashboard
    data class Ready(val targets: List<Target>) : Dashboard
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun TerminalRepository.dashboard() = endpoints().flatMapLatest { endpoints ->
    if (endpoints.isEmpty()) {
        flowOf(Dashboard.Ready(emptyList()))
    } else {
        combine(endpoints.map { endpoint -> history(endpoint.id).map { Target(endpoint, it) } }) { targets ->
            Dashboard.Ready(targets.toList())
        }
    }
}

internal class TerminalScopeViewModel(val context: KoinApplication) : ViewModel() {
    constructor(factory: () -> TerminalDataPlatform) : this(koinApplication { modules(terminalDataModule(factory())) })

    private val repository = context.koin.get<TerminalRepository>()
    val network = context.koin.get<HostNetworkObserver>().states
    private val refresh = MutableStateFlow(0)
    private val patrolGate = Mutex()

    @OptIn(ExperimentalCoroutinesApi::class)
    val dashboard: StateFlow<Dashboard> = refresh.flatMapLatest {
        repository.dashboard().map<Dashboard.Ready, Dashboard> { it }.catch { emit(Dashboard.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), Dashboard.Loading)
    var patrol by mutableStateOf(false)
    val notices = NoticeState()
    var busy by mutableStateOf(false)
        private set
    var probing by mutableStateOf(emptySet<String>())
        private set

    fun retry() {
        refresh.value++
    }

    suspend fun runPatrol() {
        patrolGate.withLock {
            handleFailure { repository.runPatrol() }
            patrol = false
        }
    }

    fun probe(id: String) {
        if (id in probing) return
        probing += id
        viewModelScope.launch {
            try {
                handleFailure { repository.probe(id) }
            } finally {
                probing -= id
            }
        }
    }

    suspend fun credential(id: String): CredentialState =
        attempt { repository.credentialState(id) } ?: CredentialState.Unavailable

    suspend fun save(original: Endpoint?, item: Endpoint, token: String): Boolean = change {
        val result = repository.saveDraft(original, item, token)
        if (result != null) notices.post(result)
        result != Notice.Stale
    }

    suspend fun delete(id: String): Boolean = change {
        repository.delete(id).also { removed ->
            if (!removed) notices.post(Notice.Locked)
        }
    }

    suspend fun clearToken(id: String): Boolean = change {
        repository.clearToken(id).also { cleared ->
            if (!cleared) notices.post(Notice.Locked)
        }
    }

    suspend fun clearHistory(id: String) = change {
        repository.clearHistory(id)
        true
    }

    private suspend fun change(action: suspend () -> Boolean): Boolean {
        if (busy) return false
        busy = true
        var success = false
        try {
            handleFailure { success = action() }
        } finally {
            busy = false
        }
        return success
    }

    private suspend fun handleFailure(action: suspend () -> Unit) {
        if (attempt { action() } == null) notices.post(Notice.Error)
    }

    override fun onCleared() {
        context.close()
    }
}
