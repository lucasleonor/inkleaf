package com.inkleaf.domain.source

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Reactive registry of all active sources (id → source). Library, reader and
 * sync access them exclusively through here and thus remain source-agnostic.
 * [getOrStub] guarantees that a missing backend does not break the library.
 *
 * [sources] is exposed directly from the backing StateFlow without its own
 * CoroutineScope — no leak, no coroutine machinery in the domain module.
 * Consumers (UI layer) map the map to a list with their own scope when needed.
 */
class SourceManager {

    private val registry = MutableStateFlow<Map<Long, MediaSource>>(emptyMap())

    /** Observable map of all registered sources (id → source). */
    val sources: StateFlow<Map<Long, MediaSource>> = registry.asStateFlow()

    fun register(source: MediaSource) {
        registry.update { it + (source.id to source) }
    }

    fun unregister(id: Long) {
        registry.update { it - id }
    }

    fun get(id: Long): MediaSource? = registry.value[id]

    fun getOrStub(id: Long, name: String): MediaSource =
        registry.value[id] ?: StubSource(id, name)
}
