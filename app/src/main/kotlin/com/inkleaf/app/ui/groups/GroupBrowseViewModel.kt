package com.inkleaf.app.ui.groups

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.localSeries
import com.inkleaf.app.ui.common.ErrorKind
import com.inkleaf.app.ui.common.holdSpinning
import com.inkleaf.app.ui.common.UiError
import com.inkleaf.app.ui.common.uiErrorOf
import com.inkleaf.domain.model.Series
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.source.SourceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface GroupBrowseUiState {
    data object Loading : GroupBrowseUiState
    data object NoServer : GroupBrowseUiState
    data class Content(
        val shelf: Shelf,
        val series: List<Series>,
        val serverConfig: ServerConfig?,
        /** true = Server not reachable, only local available Works shown. */
        val offline: Boolean = false,
    ) : GroupBrowseUiState
    data class Error(val error: UiError) : GroupBrowseUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupBrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val shelfRepository: ShelfRepository,
    private val serverRepository: ServerRepository,
    private val active: ActiveSource,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    private val shelfId: Long = checkNotNull(savedStateHandle["shelfId"])
    private val refreshTrigger = MutableStateFlow(0)

    /** Series with local Content → Download-Badge instead Cloud. */
    val localSeriesIds: StateFlow<Set<String>> = downloadRepository.downloads
        .map { list -> list.mapTo(mutableSetOf()) { it.seriesRemoteId } as Set<String> }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val state: StateFlow<GroupBrowseUiState> = combine(
        shelfRepository.shelves,
        serverRepository.config,
        refreshTrigger,
    ) { shelves, config, _ -> shelves to config }
        .flatMapLatest { (shelves, config) ->
            flow {
                val shelf = shelves.firstOrNull { it.id == shelfId }
                if (shelf == null) {
                    emit(GroupBrowseUiState.Error(UiError(ErrorKind.NOT_FOUND, "")))
                    return@flow
                }
                emit(GroupBrowseUiState.Loading)
                // Source-agnostic + multi-source: each source referenced in the shelf (Seam A)
                // is resolved via its `sourceId` and browsed with its own containerIds, then
                // merged. Works for a shelf with one source (today) as well as several.
                val resolved = shelf.sources.mapNotNull { ss ->
                    active.get(ss.sourceId)?.let { src -> src to ss.containerIds }
                }
                if (config == null || resolved.isEmpty()) {
                    // Separate: nevertheless local Works show, otherwise "no Server".
                    val local = downloadRepository.downloads.first().localSeries()
                    emit(
                        if (local.isNotEmpty()) GroupBrowseUiState.Content(shelf, local, config, offline = true)
                        else GroupBrowseUiState.NoServer,
                    )
                    return@flow
                }
                val results = resolved.map { (src, containerIds) ->
                    runCatching { src.browse(0, SourceFilter(containerIds = containerIds)).items }
                }
                emit(
                    if (results.any { it.isSuccess }) {
                        GroupBrowseUiState.Content(
                            shelf = shelf,
                            series = results.mapNotNull { it.getOrNull() }.flatten(),
                            serverConfig = config,
                        )
                    } else {
                        // No source reachable → show only existing local works of the shelf sources.
                        val downloads = downloadRepository.downloads.first()
                        val local = shelf.sources.flatMap { downloads.localSeries(it.sourceId) }
                        if (local.isNotEmpty()) {
                            GroupBrowseUiState.Content(shelf, local, config, offline = true)
                        } else {
                            val error = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                            GroupBrowseUiState.Error(uiErrorOf(error))
                        }
                    },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupBrowseUiState.Loading)

    /** Spins the refresh button. Dedicated latch (not [GroupBrowseUiState.Loading]) so a fast/offline
     *  refresh  -  whose Loading would be conflated away  -  still shows a visible turn. */
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    fun refresh() {
        refreshTrigger.value++
        viewModelScope.launch { _refreshing.holdSpinning() }
    }
}
