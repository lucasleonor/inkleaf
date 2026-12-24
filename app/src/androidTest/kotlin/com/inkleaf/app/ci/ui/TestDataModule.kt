package com.inkleaf.app.ci.ui

import android.content.Context
import androidx.room.Room
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.SEED_CALLBACK
import com.inkleaf.data.di.DataModule
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.data.download.LocalBookBytes
import com.inkleaf.data.repository.RoomCollectionRepository
import com.inkleaf.data.repository.RoomColorProfileRepository
import com.inkleaf.data.repository.RoomDownloadRepository
import com.inkleaf.data.repository.RoomNovelProgressRepository
import com.inkleaf.data.repository.RoomReadProgressRepository
import com.inkleaf.data.repository.RoomSeriesAutoTypeRepository
import com.inkleaf.data.repository.RoomSeriesOverrideRepository
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.data.repository.RoomShelfRepository
import com.inkleaf.data.security.CredentialStore
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.ColorProfileRepository
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.NovelProgressRepository
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.repository.SeriesAutoTypeRepository
import com.inkleaf.domain.repository.SeriesOverrideRepository
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.repository.ShelfRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.testing.TestInstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Test-Doppel für [DataModule]: identische Bindings, aber die [AppDatabase] ist **in-memory**
 * (frisch pro Hilt-Test-Komponente → pro Test isoliert, kein Zugriff auf die echte
 * `komga-reader.db`). Der KeystoreCredentialStore nutzt einen eindeutigen Alias je Testlauf,
 * damit keine echten App-Credentials berührt werden.
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DataModule::class])
object TestDataModule {

    @Provides @Singleton
    fun database(@ApplicationContext ctx: Context): AppDatabase =
        Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .addCallback(SEED_CALLBACK)
            .build()

    @Provides @Singleton
    fun settingsRepository(db: AppDatabase): SettingsRepository = RoomSettingsRepository(db.settingsDao())

    @Provides @Singleton
    fun keystoreCredentialStore(): KeystoreCredentialStore = KeystoreCredentialStore("ci-ui-test")

    @Provides @Singleton
    fun credentialStore(store: KeystoreCredentialStore): CredentialStore = store

    @Provides @Singleton
    fun serverRepository(db: AppDatabase, credentials: KeystoreCredentialStore): ServerRepository =
        RoomServerRepository(db.serverDao(), credentials)

    @Provides @Singleton
    fun downloadRepository(db: AppDatabase): DownloadRepository = RoomDownloadRepository(db.downloadDao())

    @Provides @Singleton
    fun localBookBytes(manager: DownloadManager): LocalBookBytes = manager

    @Provides @Singleton
    fun shelfRepository(db: AppDatabase): ShelfRepository = RoomShelfRepository(db.shelfDao())

    @Provides @Singleton
    fun seriesOverrideRepository(db: AppDatabase): SeriesOverrideRepository =
        RoomSeriesOverrideRepository(db.seriesOverrideDao())

    @Provides @Singleton
    fun seriesAutoTypeRepository(db: AppDatabase): SeriesAutoTypeRepository =
        RoomSeriesAutoTypeRepository(db.seriesAutoTypeDao())

    @Provides @Singleton
    fun readProgressRepository(db: AppDatabase): ReadProgressRepository =
        RoomReadProgressRepository(db.readProgressDao())

    @Provides @Singleton
    fun novelProgressRepository(db: AppDatabase): NovelProgressRepository =
        RoomNovelProgressRepository(db.novelProgressDao())

    @Provides @Singleton
    fun colorProfileRepository(
        db: AppDatabase,
        settings: SettingsRepository,
    ): ColorProfileRepository =
        RoomColorProfileRepository(
            dao = db.colorProfileDao(),
            activePointer = settings.activeColorProfileId,
            setActivePointer = { settings.setActiveColorProfileId(it) },
        )

    @Provides @Singleton
    fun collectionRepository(db: AppDatabase): CollectionRepository = RoomCollectionRepository(db.collectionDao())

    // Plugin-Repo-Browser-Bindings (spiegeln DataModule) — sonst fehlen sie im Test-Graph, weil
    // dieses Modul DataModule komplett ersetzt (@TestInstallIn replaces). PluginCatalog/PluginsViewModel
    // der ci.ui-Tests brauchen RepoStore + PluginRepoClient.
    @Provides @Singleton
    fun pluginRepoDao(db: AppDatabase): com.inkleaf.data.db.PluginRepoDao = db.pluginRepoDao()

    @Provides @Singleton
    fun repoStore(
        dao: com.inkleaf.data.db.PluginRepoDao,
        settings: SettingsRepository,
    ): com.inkleaf.data.plugin.repo.RepoStore =
        com.inkleaf.data.plugin.repo.RepoStore(dao, settings)

    @Provides @Singleton
    fun pluginRepoClient(): com.inkleaf.data.plugin.repo.PluginRepoClient =
        com.inkleaf.data.plugin.repo.PluginRepoClient(okhttp3.OkHttpClient())

    // Bindings neuerer Features (spiegeln DataModule) — sonst fehlen sie im Test-Graph,
    // weil dieses Modul DataModule komplett ersetzt (@TestInstallIn replaces).
    @Provides @Singleton
    fun novelBookmarkRepository(db: AppDatabase): com.inkleaf.domain.repository.NovelBookmarkRepository =
        com.inkleaf.data.repository.RoomNovelBookmarkRepository(db.novelBookmarkDao())

    @Provides @Singleton
    fun readingStatsRepository(db: AppDatabase): com.inkleaf.domain.repository.ReadingStatsRepository =
        com.inkleaf.data.repository.RoomReadingStatsRepository(
            sessions = db.readingSessionDao(),
            readProgress = db.readProgressDao(),
            novelProgress = db.novelProgressDao(),
        )

    @Provides @Singleton
    fun githubReleaseClient(): com.inkleaf.data.update.GithubReleaseClient =
        com.inkleaf.data.update.GithubReleaseClient(okhttp3.OkHttpClient())
}
