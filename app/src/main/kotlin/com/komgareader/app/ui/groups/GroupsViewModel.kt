package com.komgareader.app.ui.groups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.komgareader.app.data.ActiveSource
import com.komgareader.app.data.coil.SourceCover
import com.komgareader.domain.model.ContentType
import com.komgareader.domain.model.Shelf
import com.komgareader.domain.model.ShelfSource
import com.komgareader.domain.repository.ServerConfig
import com.komgareader.domain.repository.ServerRepository
import com.komgareader.domain.repository.SettingsRepository
import com.komgareader.domain.repository.ShelfRepository
import com.komgareader.domain.source.ContainerSource
import com.komgareader.domain.source.SourceContainer
import com.komgareader.domain.source.SourceFilter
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
 * Eine im Bibliotheks-Modal wählbare Container-Option, quellen-getaggt. [container] `null` = die
 * ganze Quelle (Quellen ohne auflistbare Container, z. B. OPDS/lokal). So kann eine App-Bibliothek
 * Container **mehrerer** Quellen bündeln (Naht A: `Shelf.sources` ist eine Liste) — nicht nur der
 * ersten. Siehe R2 / source-agnostic-integration.
 */
data class ContainerOption(
    val sourceId: Long,
    val sourceName: String,
    val container: SourceContainer?,
)

/**
 * Reine Abbildung der im Modal gewählten [ContainerOption]s auf [ShelfSource]s: nach `sourceId`
 * gruppiert, eine „ganze Quelle"-Option (container == null) ergibt eine leere `containerIds`-Liste
 * (= ganze Quelle). Reihenfolge stabil nach erster Nennung je Quelle.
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

    /** Anzeigemodus des Bibliotheken-Tabs (Liste/Kachel/große Kachel), persistiert. Default LIST. */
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

    /** Erste bis zu 4 Cover je Bibliothek (shelfId → Cover) für das Collage-Grid. */
    private val _covers = MutableStateFlow<Map<Long, List<SourceCover>>>(emptyMap())
    val covers: StateFlow<Map<Long, List<SourceCover>>> = _covers

    /**
     * Lädt für jede Bibliothek die ersten vier Titel und cacht deren Cover-URLs.
     * Wird bei Änderung der Bibliotheksliste vom Screen angestoßen.
     */
    fun loadCovers() {
        viewModelScope.launch {
            state.value.shelves.forEach { shelf ->
                // Multi-source: jede Quelle (Naht A) des Regals über ihre `sourceId` auflösen
                // und ihre ersten Cover beisteuern — bis zu 4 über alle Quellen des Regals.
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
     * Sammelt die Container **aller** aktiven Quellen (Naht A) für das Modal — jede getaggt mit
     * ihrer `sourceId`. Eine Quelle ohne auflistbare Container ([ContainerSource] nicht implementiert)
     * steuert eine „ganze Quelle"-Option bei (container == null). So kann eine Bibliothek Container
     * mehrerer Quellen bündeln, statt nur an der ersten zu hängen.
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
     * Erstellt (id == 0) oder aktualisiert eine App-Bibliothek aus den gewählten [ContainerOption]s.
     * Die Quellenzuordnung folgt der Auswahl (pro Quelle eine [ShelfSource]) — nicht der ersten Quelle.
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
