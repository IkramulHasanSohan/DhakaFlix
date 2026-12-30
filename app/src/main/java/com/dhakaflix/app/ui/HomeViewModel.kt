package com.dhakaflix.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.dhakaflix.app.data.MediaRepository
import com.dhakaflix.app.data.local.WatchHistoryEntity
import com.dhakaflix.app.data.model.CategoryConfig
import com.dhakaflix.app.data.model.FtpServerPreset
import com.dhakaflix.app.data.model.MediaItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoryRowState(
    val config: CategoryConfig,
    val items: List<MediaItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

data class HomeUiState(
    val heroItem: MediaItem? = null,
    val rows: List<CategoryRowState> = emptyList(),
    val isRefreshing: Boolean = false,
    val networkWarning: String? = null
)

class HomeViewModel(private val repository: MediaRepository) : ViewModel() {

    val activeFtpServer: StateFlow<FtpServerPreset> = repository.activeFtpServer

    private val _uiState = MutableStateFlow(
        HomeUiState(
            rows = repository.activeCategories.value.take(8).map { CategoryRowState(config = it) },
            isRefreshing = true
        )
    )
    val uiState: StateFlow<HomeUiState> = _uiState

    val continueWatching: StateFlow<List<WatchHistoryEntity>> =
        repository.observeContinueWatching().stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            emptyList()
        )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val server = repository.activeFtpServer.value
            _uiState.value = _uiState.value.copy(isRefreshing = true, networkWarning = null)

            // If switched to a custom ISP FTP server, ensure categories are discovered via h5ai JSON API
            val categories = if (!server.isDefaultDhakaFlix) {
                runCatching { repository.discoverCategoriesForServer(server) }
                    .getOrDefault(repository.activeCategories.value)
            } else {
                repository.activeCategories.value
            }

            val featuredCategories = categories.take(8)
            _uiState.value = _uiState.value.copy(
                rows = featuredCategories.map { CategoryRowState(config = it, isLoading = true) }
            )

            val loadedRows = featuredCategories.map { cat ->
                async {
                    runCatching { repository.loadCategoryPreview(cat, limit = 16) }
                        .fold(
                            onSuccess = { items ->
                                CategoryRowState(config = cat, items = items, isLoading = false)
                            },
                            onFailure = { err ->
                                CategoryRowState(
                                    config = cat,
                                    items = emptyList(),
                                    isLoading = false,
                                    error = err.message ?: "Unreachable"
                                )
                            }
                        )
                }
            }.awaitAll()

            val allItems = loadedRows.flatMap { it.items }
            val hero = allItems.firstOrNull { it.backdropUrl != null } ?: allItems.firstOrNull()
            val warning = if (allItems.isEmpty()) {
                "Could not reach ${server.name} (${server.rootUrl}). Make sure this FTP server is supported by your ISP Wi-Fi and tap Retry."
            } else null

            _uiState.value = HomeUiState(
                heroItem = hero,
                rows = loadedRows,
                isRefreshing = false,
                networkWarning = warning
            )
        }
    }

    class Factory(private val repository: MediaRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(repository) as T
    }
}
