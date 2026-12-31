package com.inkleaf.app.data

import android.content.Context
import com.inkleaf.domain.model.SourceKind
import com.inkleaf.domain.repository.ServerConfig
import com.inkleaf.domain.source.BrowsableSource
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.plugin.host.PluginHost
import com.inkleaf.source.local.LocalSourceFactory
import com.inkleaf.source.opds.OpdsSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Registers the active source from the [ServerConfig] in the [SourceManager] — Komga, OPDS or
 * plugin APK, depending on [ServerConfig.kind]. The concrete source types (KomgaSourceProvider,
 * OpdsSourceFactory, PluginHost) live ONLY here in the wiring layer; ViewModels only see
 * `BrowsableSource` (via ActiveSource). Seam A preserved.
 */
@Singleton
class SourceRegistration @Inject constructor(
    private val sources: SourceManager,
    private val komgaProvider: KomgaSourceProvider,
    private val pluginHost: PluginHost,
    @param:ApplicationContext private val context: Context,
) {
    private val lock = Any()
    private var activeIds: Set<Long> = emptySet()

    private fun build(config: ServerConfig): BrowsableSource? = when (config.kind) {
        SourceKind.LOCAL -> LocalSourceFactory.create(context, config.name, config.baseUrl)
        SourceKind.OPDS -> OpdsSourceFactory.create(
            name = config.name,
            catalogUrl = config.baseUrl,
            username = config.username,
            password = config.password,
        )
        SourceKind.PLUGIN -> {
            // Reserved wiring keys: __pkg/__entry/__sig control the classloader path and
            // are NOT passed on to the plugin — only the real config entries.
            val pkg = config.extras["__pkg"] ?: return null
            val entry = config.extras["__entry"] ?: return null
            val sig = config.extras["__sig"] ?: return null // without pin do not load (TOFU)
            val pluginConfig = config.extras.filterKeys { !it.startsWith("__") }
            pluginHost.sourceFor(pkg, entry, sig, pluginConfig)
        }
        else -> komgaProvider.from(config)
    }

    /**
     * Registers **exactly** the sources from [configs] in the [SourceManager] — any number,
     * mixed source kinds (n Komga, OPDS, later plugin servers). Returns the active `sourceId`s.
     *
     * **Idempotent + atomic + without churn:** Already registered (same `sourceId`) stay
     * untouched — newly added ones get registered, ones no longer listed get unregistered.
     * This prevents the race where a parallel Coil fetcher would see `sources.get(id) == null`.
     * `synchronized` so concurrent calls don't interleave.
     */
    fun sync(configs: List<ServerConfig>): Set<Long> = synchronized(lock) {
        val built = configs.mapNotNull { build(it) }
        val desiredIds = built.map { it.id }.toSet()
        built.forEach { if (sources.get(it.id) == null) sources.register(it) } // only new ones → no churn
        (activeIds - desiredIds).forEach { sources.unregister(it) }            // unregister removed ones
        activeIds = desiredIds
        desiredIds
    }

    /** Pure mapping config → sourceId (without registration) — for cleanup when removing a server. */
    fun sourceIdOf(config: ServerConfig): Long? = build(config)?.id

    /** Transitional API: exactly one source (null = none). Delegates to [sync]. */
    fun activate(config: ServerConfig?): Long? =
        sync(listOfNotNull(config)).firstOrNull()

    fun activeSourceIds(): Set<Long> = synchronized(lock) { activeIds }

    fun activeSourceId(): Long? = activeSourceIds().firstOrNull()
}
