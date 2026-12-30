package com.dhakaflix.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dhakaflix.app.data.MediaRepository
import com.dhakaflix.app.data.model.IndexProgress
import com.dhakaflix.app.data.model.MediaItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val selectedCategoryId: String? = null,
    val results: List<MediaItem> = emptyList(),
    val isSearchingLocal: Boolean = false,
    val isSearchingServer: Boolean = false
)

class SearchViewModel(private val repository: MediaRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val indexProgress: StateFlow<IndexProgress> = repository.indexProgress
    val activeCategories = repository.activeCategories
    val activeFtpServer = repository.activeFtpServer

    val indexedCount: StateFlow<Int> = repository.observeCatalogCount().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    private var searchJob: Job? = null
    private var serverSearchJob: Job? = null
    private var enrichJob: Job? = null

    init {
        // Kick off background full-library indexing (skips automatically if cache is fresh)
        viewModelScope.launch {
            repository.ensureCatalogIndexed(force = false)
        }

        // Re-run active search automatically as new items stream into the catalog index
        viewModelScope.launch {
            repository.observeCatalogCount()
                .distinctUntilChanged()
                .collect {
                    val waitMs = if (_uiState.value.results.isEmpty()) 0L else 300L
                    runLocalSearch(
                        query = _uiState.value.query,
                        categoryId = _uiState.value.selectedCategoryId,
                        debounceMs = waitMs
                    )
                }
        }
    }

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        triggerSearch(newQuery, _uiState.value.selectedCategoryId, debounceMs = 180L)
    }

    fun onCategorySelected(categoryId: String?) {
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
        triggerSearch(_uiState.value.query, categoryId, debounceMs = 0L)
    }

    fun onServerSwitched() {
        _uiState.update { it.copy(selectedCategoryId = null, results = emptyList()) }
        triggerSearch(_uiState.value.query, null, debounceMs = 0L)
    }

    fun reindexCatalog() {
        viewModelScope.launch {
            repository.ensureCatalogIndexed(force = true)
        }
    }

    fun refreshMetadataForCurrentResults() {
        enrichTopResults(_uiState.value.results)
    }

    private fun triggerSearch(query: String, categoryId: String?, debounceMs: Long) {
        runLocalSearch(query, categoryId, debounceMs)
        runLiveServerSearch(query, categoryId, debounceMs)
    }

    private fun runLocalSearch(query: String, categoryId: String?, debounceMs: Long) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            _uiState.update { it.copy(isSearchingLocal = true) }
            val localMatches = runCatching {
                repository.searchCatalogLocal(query = query, categoryId = categoryId, limit = 100)
            }.getOrDefault(emptyList())

            // Only apply if query & category haven't changed while running
            val current = _uiState.value
            if (current.query == query && current.selectedCategoryId == categoryId) {
                _uiState.update {
                    it.copy(
                        results = localMatches,
                        isSearchingLocal = false
                    )
                }
                enrichTopResults(localMatches)
            }
        }
    }

    private fun runLiveServerSearch(query: String, categoryId: String?, debounceMs: Long) {
        serverSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 3) {
            _uiState.update { it.copy(isSearchingServer = false) }
            return
        }

        serverSearchJob = viewModelScope.launch {
            delay(debounceMs + 220L)
            _uiState.update { it.copy(isSearchingServer = true) }
            val liveMatches = runCatching {
                repository.searchServerLive(query = trimmed, categoryId = categoryId, limit = 60)
            }.getOrDefault(emptyList())

            val current = _uiState.value
            if (current.query == query && current.selectedCategoryId == categoryId) {
                val merged = if (liveMatches.isNotEmpty()) {
                    repository.mergeAndRankResults(
                        query = trimmed,
                        localResults = current.results,
                        liveResults = liveMatches,
                        limit = 120
                    )
                } else {
                    current.results
                }
                _uiState.update {
                    it.copy(
                        results = merged,
                        isSearchingServer = false
                    )
                }
                if (liveMatches.isNotEmpty()) {
                    enrichTopResults(merged)
                }
            }
        }
    }

    private fun enrichTopResults(items: List<MediaItem>) {
        if (repository.settings.tmdbApiKey.isBlank()) return
        val candidates = items.take(12).filter { it.posterUrl.isNullOrBlank() }
        if (candidates.isEmpty()) return

        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            for (candidate in candidates) {
                val enriched = runCatching { repository.enrichWithTmdb(candidate) }.getOrNull()
                    ?: continue
                if (enriched.posterUrl != candidate.posterUrl || enriched.overview != candidate.overview) {
                    _uiState.update { state ->
                        state.copy(
                            results = state.results.map { existing ->
                                if (existing.id == enriched.id) enriched else existing
                            }
                        )
                    }
                }
            }
        }
    }

    class Factory(private val repository: MediaRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SearchViewModel(repository) as T
    }
}
