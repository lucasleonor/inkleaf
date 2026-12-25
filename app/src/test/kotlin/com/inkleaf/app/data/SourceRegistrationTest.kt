package com.inkleaf.app.data

import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceId
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.plugin.host.PluginHost
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SourceRegistrationTest {

    // The Komga source derives its id from the normalized base URL (with slash)
    // — the same contract as KomgaSourceFactory and GroupsViewModel.computeSourceId.
    private val expectedId = SourceId.of("Home", SourceKind.KOMGA, "http://h/")

    // Relaxed mock: PluginHost needs a real Context (Android) — not instantiable in unit tests
    // without instrumentation. mockk(relaxed=true) returns null/empty
    // and is not called by any of the following tests (all tests cover KOMGA/OPDS).
    private val noopPluginHost: PluginHost = mockk(relaxed = true)

    @Test
    fun `config registers komga source with deterministic id`() {
        val sources = SourceManager()
        val registration = SourceRegistration(sources, KomgaSourceProvider(), noopPluginHost, mockk(relaxed = true))
        val config = ServerConfig(name = "Home", baseUrl = "http://h", apiKey = "k")

        val id = registration.activate(config)

        assertEquals(expectedId, id)
        assertTrue(sources.get(id!!) is BrowsableSource)
        assertEquals(id, registration.activeSourceId())
    }

    @Test
    fun `opds config registers an opds source with deterministic id`() {
        val sources = SourceManager()
        val registration = SourceRegistration(sources, KomgaSourceProvider(), noopPluginHost, mockk(relaxed = true))
        val config = ServerConfig(name = "Feed", baseUrl = "http://o/opds", kind = SourceKind.OPDS)

        val id = registration.activate(config)

        assertEquals(SourceId.of("Feed", SourceKind.OPDS, "http://o/opds"), id)
        assertTrue(sources.get(id!!) is BrowsableSource)
    }

    @Test
    fun `repeated activate with same config does NOT re-register (no churn)`() {
        // Guard against the race: ActiveSource.get()/all() calls sync/activate on every call. As long as the config
        // is unchanged, the source must NOT be unregistered and re-registered — otherwise there is
        // a window in which the Coil fetcher sees sources.get(id) == null.
        val sources = SourceManager()
        val registration = SourceRegistration(sources, KomgaSourceProvider(), noopPluginHost, mockk(relaxed = true))
        val config = ServerConfig(name = "Home", baseUrl = "http://h", apiKey = "k")

        val id1 = registration.activate(config)!!
        val firstInstance = sources.get(id1)
        val id2 = registration.activate(config)!!

        assertEquals(id1, id2)
        assertSame(firstInstance, sources.get(id2)) // same instance → not re-registered
    }

    @Test
    fun `sync registers multiple sources at once and removes ones no longer listed`() {
        val sources = SourceManager()
        val registration = SourceRegistration(sources, KomgaSourceProvider(), noopPluginHost, mockk(relaxed = true))
        val a = ServerConfig(name = "A", baseUrl = "http://a", apiKey = "k")
        val b = ServerConfig(name = "B", baseUrl = "http://b", apiKey = "k")

        val ids = registration.sync(listOf(a, b))
        assertEquals(2, ids.size)
        assertEquals(2, sources.sources.value.size) // both registered (n Komga at once)

        registration.sync(listOf(a)) // b removed
        assertEquals(1, sources.sources.value.size)

        registration.sync(emptyList())
        assertEquals(0, sources.sources.value.size)
    }

    @Test
    fun `null config deactivates the previously active source`() {
        val sources = SourceManager()
        val registration = SourceRegistration(sources, KomgaSourceProvider(), noopPluginHost, mockk(relaxed = true))
        val id = registration.activate(ServerConfig("Home", "http://h", apiKey = "k"))!!

        registration.activate(null)

        assertNull(sources.get(id))
        assertNull(registration.activeSourceId())
    }
}
