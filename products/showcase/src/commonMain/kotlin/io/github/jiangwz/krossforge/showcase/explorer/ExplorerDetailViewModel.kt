package io.github.jiangwz.krossforge.showcase.explorer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.jiangwz.krossforge.explorer.domain.ExplorerIssue
import io.github.jiangwz.krossforge.explorer.domain.ExplorerRepository
import io.github.jiangwz.krossforge.explorer.domain.ExplorerResult
import io.github.jiangwz.krossforge.explorer.domain.RepositoryDetail
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class ExplorerDetailUiState(
    val owner: String,
    val repo: String,
    val detail: RepositoryDetail? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val showingCachedData: Boolean = false,
    val issue: ExplorerIssue? = null,
)

internal class ExplorerDetailViewModel(
    private val owner: String,
    private val repo: String,
    private val repository: ExplorerRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ExplorerDetailUiState(owner = owner, repo = repo))
    val state: StateFlow<ExplorerDetailUiState> = _state.asStateFlow()

    private var activeLoadJob: Job? = null

    init {
        observeBookmarks()
        loadInitial()
    }

    fun refresh() {
        fetchRemote(forceRefresh = true)
    }

    fun toggleBookmark() {
        val summary = _state.value.detail?.summary ?: return
        viewModelScope.launch {
            repository.toggleBookmark(summary)
        }
    }

    private fun loadInitial() {
        viewModelScope.launch {
            val cached = repository.getCachedRepositoryDetail("$owner/$repo")
            if (cached != null) {
                _state.update {
                    it.copy(
                        detail = cached,
                        isLoading = false,
                        showingCachedData = true,
                    )
                }
            }
            fetchRemote(forceRefresh = false)
        }
    }

    private fun fetchRemote(forceRefresh: Boolean) {
        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            _state.update { current ->
                current.copy(
                    isLoading = current.detail == null,
                    isRefreshing = current.detail != null,
                    issue = null,
                )
            }
            when (val result = repository.fetchRepositoryDetail(owner, repo, forceRefresh = forceRefresh)) {
                is ExplorerResult.Ok -> {
                    _state.update {
                        it.copy(
                            detail = result.value,
                            isLoading = false,
                            isRefreshing = false,
                            showingCachedData = false,
                            issue = null,
                        )
                    }
                }

                is ExplorerResult.Failed -> {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            issue = result.issue,
                        )
                    }
                }
            }
        }
    }

    private fun observeBookmarks() {
        viewModelScope.launch {
            repository.observeBookmarkedIds().collect { ids ->
                _state.update { current ->
                    val existing = current.detail ?: return@update current
                    val bookmarked = existing.summary.id in ids
                    if (existing.summary.isBookmarked == bookmarked) {
                        current
                    } else {
                        current.copy(detail = existing.copy(summary = existing.summary.copy(isBookmarked = bookmarked)))
                    }
                }
            }
        }
    }
}
