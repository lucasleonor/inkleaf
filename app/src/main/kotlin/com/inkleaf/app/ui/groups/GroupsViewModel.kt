package com.inkleaf.app.ui.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inkleaf.app.data.ActiveSource
import com.inkleaf.app.data.coil.SourceCover
import com.inkleaf.domain.model.ContentType
import com.inkleaf.domain.model.Shelf
import com.inkleaf.domain.model.ShelfSource
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.repository.ShelfRepository
import com.inkleaf.domain.source.ContainerSource
import com.inkleaf.domain.source.SourceContainer
import com.inkleaf.domain.source.SourceFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GroupsUiState(
    val shelves: List<Shelf> = emptyList(),
    val serverConfig: ServerConfig? = null,
)

/**
 * A in Library-Modal selectable Container-Option, sources-tagged. [container] `null` = the
 * whole Source (Sources without listable Container, e.g. OPDS/local). So can a App-Library
 * Container **several** Sources bundle (Seam A: `Shelf.sources` is a List)  -  not only the
 * first. See R2 / source-agnostic-integration.
 */
data class ContainerOption(
    val sourceId: Long,
    val sourceName: String,
    val container: SourceContainer?,
)

/**
 * Pure Mapping the in Modal selected [ContainerOption]s on [ShelfSource]s: after `sourceId`
 * grouped, a "whole Source"-Option (container == null) results a empty `containerIds`-List
 * (= whole Source). Order stable after first Mention je Source.
 */
internal fun buildShelfSources(selected: List<ContainerOption>): List<ShelfSource> =
    selected.groupBy { it.sourceId }.map { (sourceId, opts) ->
        ShelfSource(sourceId = sourceId, containerIds = opts.mapNotNull { it.container?.id })
    }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GroupsViewModel @Inject constructor(
    private val shelfRepository: ShelfRepository,
    private val serverRepository: ServerRepository,
    private val active: ActiveSource,
    private val settings: SettingsRepository,
) : ViewModel() {

    /** Display the Libraries-Tabs (List/Tile/big Tile), persisted. Default LIST. */
    val viewMode: StateFlow<String> =
        settings.librariesViewMode.stateIn(viewModelScope, SharingStarted.Eagerly, "LIST")

    fun setViewMode(mode: String) = viewModelScope.launch { settings.setLibrariesViewMode(mode) }

    val state: StateFlow<GroupsUiState> = combine(
        shelfRepository.shelves,
        serverRepository.config,
    ) { shelves, config -> shelves to config }
        .flatMapLatest { (shelves, config) ->
            flow { emit(GroupsUiState(shelves = shelves, serverConfig = config)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupsUiState())

    private val _options = MutableStateFlow<List<ContainerOption>>(emptyList())
    val options: StateFlow<List<ContainerOption>> = _options

    /** First until to 4 Cover je Library (shelfId → Cover) for the Collage-Grid. */
    private val _covers = MutableStateFlow<Map<Long, List<SourceCover>>>(emptyMap())
    val covers: StateFlow<Map<Long, List<SourceCover>>> = _covers

    /**
     * Loads for each Library the first four Title and cache whose Cover-URLs.
     * Becomes at Change the Library from Screen triggered.
     */
    fun loadCovers() {
        viewModelScope.launch {
            state.value.shelves.forEach { shelf ->
                // Multi-source: each Source (Seam A) the Shelf over their `sourceId` resolve
                // and their first Cover contribute  -  until to 4 over all Sources the Shelf.
                val covers = shelf.sources.flatMap { ss ->
                    val source = active.get(ss.sourceId) ?: return@flatMap emptyList()
                    runCatching {
                        source.browse(0, SourceFilter(containerIds = ss.containerIds))
                            .items
                            .map { SourceCover(it.sourceId, it.remoteId, isSeries = true) }
                    }.getOrDefault(emptyList())
                }.take(4)
                _covers.value = _covers.value + (shelf.id to covers)
            }
        }
    }

    /**
     * Collects the Container **aller** active Sources (Seam A) for the Modal  -  each tagged with
     * their `sourceId`. A Source without listable Container ([ContainerSource] not implemented)
     * controls a "whole Source"-Option at (container == null). So can a Library Container
     * several Sources bundle, instead only to the first to depend.
     */
    fun loadContainers() {
        viewModelScope.launch {
            _options.value = active.all().flatMap { source ->
                val containers = if (source is ContainerSource) {
                    runCatching { source.listContainers() }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (containers.isEmpty()) {
                    listOf(ContainerOption(source.id, source.name, container = null))
                } else {
                    containers.map { ContainerOption(source.id, source.name, it) }
                }
            }
        }
    }

    /**
     * Creates (id == 0) or updates a App-Library out the selected [ContainerOption]s.
     * The Source follows the Selection (per Source a [ShelfSource])  -  not the first Source.
     */
    fun saveGroup(id: Long, name: String, selected: List<ContainerOption>, defaultContentType: ContentType?) {
        val sources = buildShelfSources(selected)
        if (sources.isEmpty()) return
        viewModelScope.launch {
            val shelf = Shelf(
                id = id,
                name = name.trim(),
                sources = sources,
                defaultContentType = defaultContentType,
            )
            if (id == 0L) shelfRepository.add(shelf) else shelfRepository.update(shelf)
        }
    }

    fun deleteGroup(id: Long) {
        viewModelScope.launch { shelfRepository.delete(id) }
    }
}
