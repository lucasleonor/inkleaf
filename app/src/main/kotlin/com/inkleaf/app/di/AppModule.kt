package com.inkleaf.app.di

import android.content.Context
import android.os.Build
import coil.ImageLoader
import com.inkleaf.plugin.host.PluginHost
import com.inkleaf.app.data.LocalCoverRenderer
import com.inkleaf.data.render.RenderedPageStore
import com.inkleaf.app.data.coil.RenderedPageFetcher
import com.inkleaf.app.data.coil.SourceCoverFetcher
import com.inkleaf.app.data.coil.SourcePageFetcher
import com.inkleaf.app.di.ApplicationScope
import com.inkleaf.data.cover.SourceCoverCache
import com.inkleaf.app.eink.HardwareButtonBus
import com.inkleaf.app.eink.NoOpEinkController
import com.inkleaf.domain.eink.EinkController
import com.inkleaf.domain.render.DocumentFactory
import com.inkleaf.domain.render.ReflowableDocumentFactory
import com.inkleaf.domain.usecase.NovelProgressMapper
import com.inkleaf.eink.onyx.OnyxEinkController
import com.inkleaf.domain.source.SourceManager
import com.inkleaf.render.crengine.CrengineDocumentFactory
import com.inkleaf.render.mupdf.MupdfDocumentFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * The a process-wide Sources-Registry (Seam A). As Singleton provided, so
     * [com.inkleaf.app.data.SourceRegistration] and the [SourcePageFetcher] same
     * Instance share  -  the Fetcher sees exact the Sources, the registered became.
     */
    @Provides
    @Singleton
    fun sourceManager(): SourceManager = SourceManager()

    /**
     * App-further Coil-[ImageLoader] with registered [SourcePageFetcher.Factory]: Bilder
     * are over the Sources-Seam ([SourceManager] → [com.inkleaf.domain.source.BrowsableSource.openPage])
     * loaded, instead source-specific URLs + Auth-Header through the UI to reach.
     */
    @Provides
    @Singleton
    fun imageLoader(
        @ApplicationContext ctx: Context,
        sources: SourceManager,
        localCover: LocalCoverRenderer,
        coverCache: SourceCoverCache,
        renderedPages: RenderedPageStore,
    ): ImageLoader =
        ImageLoader.Builder(ctx)
            .components {
                add(SourcePageFetcher.Factory(sources))
                add(RenderedPageFetcher.Factory(renderedPages))
                add(SourceCoverFetcher.Factory(sources, localCover, coverCache))
            }
            .build()

    @Provides
    @Singleton
    fun novelProgressMapper(): NovelProgressMapper = NovelProgressMapper()

    /**
     * Render-Factory (Seam B) behind the [DocumentFactory]-Interface (DIP): MuPDF renders
     * cbz/cbr/pdf for local Downloads. The Reader knows only the Interface  -  a other
     * Engine sounds itself here a, without the Reader to touch.
     */
    @Provides
    @Singleton
    fun documentFactory(): DocumentFactory = MupdfDocumentFactory()

    /**
     * Reflow-Engine-Factory (Seam B) behind the [ReflowableDocumentFactory]-Interface.
     * The Reader knows only the Interface, never the concrete crengine-Implementation  - 
     * the Seam remains closed. Singleton, so the process-wide Font-Manager-
     * Bootstrap exact ONCE over the App-Lifetime runs.
     */
    @Provides
    @Singleton
    fun reflowableDocumentFactory(@ApplicationContext ctx: Context): ReflowableDocumentFactory =
        CrengineDocumentFactory(ctx)

    /**
     * App-wide living [CoroutineScope] for Work, the the Life a individual
     * Component (e.g. a ViewModels) outlast must  -  about the Persist the
     * Reading at Close the Readers (offline-first, may not lost
     * go). [SupervisorJob], so a Error in a Job the other not aborts.
     */
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Plugin-Lader (Seam A, Phase 4): discovered and loads Sources-Plugin-APKs via PackageManager.
     * Security-Gate: TOFU-Signature-Pin in [SourceRegistration]  -  Plugins are only executed,
     * if the current APK-Signature with the at Add pinned Cert-SHA-256 matches.
     */
    @Provides
    @Singleton
    fun providePluginHost(@ApplicationContext context: Context): PluginHost = PluginHost(context)

    @Provides
    @Singleton
    fun einkController(
        bus: HardwareButtonBus,
        @ApplicationContext ctx: Context,
    ): EinkController {
        return if (Build.MANUFACTURER.equals("ONYX", ignoreCase = true)) {
            OnyxEinkController(
                buttonEvents_ = bus.events,
                appPackageName = ctx.packageName,
                appContext = ctx,
            )
        } else {
            NoOpEinkController(bus)
        }
    }
}
