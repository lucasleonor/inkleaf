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
 * Registered the active Source out the [ServerConfig] in [SourceManager]  -  Komga, OPDS or
 * Plugin-APK, je after [ServerConfig.kind]. The concrete Sources-Types (KomgaSourceProvider,
 * OpdsSourceFactory, PluginHost) leben ONLY here in the Wiring-Layer; ViewModels see only
 * `BrowsableSource` (over ActiveSource). Seam A guaranteed.
 */
@Singleton
class SourceRegistration @Inject constructor(
    private val sources: SourceManager,
    private val komgaProvider: KomgaSourceProvider,
    private val pluginHost: PluginHost,
    @ApplicationContext private val context: Context,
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
            // Reserved Wiring-Keys: __pkg/__entry/__sig control the Classloader-Path and
            // are NOT to Plugin forwarded  -  only the real Configuration-Entries.
            val pkg = config.extras["__pkg"] ?: return null
            val entry = config.extras["__entry"] ?: return null
            val sig = config.extras["__sig"] ?: return null // without Pin not load (TOFU)
            val pluginConfig = config.extras.filterKeys { !it.startsWith("__") }
            pluginHost.sourceFor(pkg, entry, sig, pluginConfig)
        }
        else -> komgaProvider.from(config)
    }

    /**
     * Registered **exact** the Sources out [configs] in [SourceManager]  -  arbitrary many,
     * mixed Source (n Komga, OPDS, later Plugin-Server). There the active `sourceId`s
     * back.
     *
     * **Idempotent + atomic + without Churn:** Already registered (same `sourceId`) stay
     * untouched  -  new added are registered, not more listed signed.
     * The prevents the Race, in the a paralleler Coil-Fetcher `sources.get(id) == null` would.
     * `synchronized`, so concurrent Calls itself not intertwine.
     */
    fun sync(configs: List<ServerConfig>): Set<Long> = synchronized(lock) {
        val built = configs.mapNotNull { build(it) }
        val desiredIds = built.map { it.id }.toSet()
        built.forEach { if (sources.get(it.id) == null) sources.register(it) } // only New → no Churn
        (activeIds - desiredIds).forEach { sources.unregister(it) }            // Removed sign
        activeIds = desiredIds
        desiredIds
    }

    /** Pure Mapping Config → sourceId (without Registration)  -  for Cleanup at Server-Remove. */
    fun sourceIdOf(config: ServerConfig): Long? = build(config)?.id

    /** Transitional-API: exact a Source (null = no). Delegated to [sync]. */
    fun activate(config: ServerConfig?): Long? =
        sync(listOfNotNull(config)).firstOrNull()

    fun activeSourceIds(): Set<Long> = synchronized(lock) { activeIds }

    fun activeSourceId(): Long? = activeSourceIds().firstOrNull()
}
