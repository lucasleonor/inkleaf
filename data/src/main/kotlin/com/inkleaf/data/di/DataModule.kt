package com.inkleaf.data.di

import android.content.Context
import androidx.room.Room
import com.inkleaf.data.db.AppDatabase
import com.inkleaf.data.db.MIGRATION_1_2
import com.inkleaf.data.db.MIGRATION_2_3
import com.inkleaf.data.db.MIGRATION_3_4
import com.inkleaf.data.db.MIGRATION_4_5
import com.inkleaf.data.db.MIGRATION_5_6
import com.inkleaf.data.db.MIGRATION_6_7
import com.inkleaf.data.db.MIGRATION_7_8
import com.inkleaf.data.db.MIGRATION_8_9
import com.inkleaf.data.db.MIGRATION_9_10
import com.inkleaf.data.db.MIGRATION_10_11
import com.inkleaf.data.db.MIGRATION_11_12
import com.inkleaf.data.db.MIGRATION_12_13
import com.inkleaf.data.db.MIGRATION_13_14
import com.inkleaf.data.db.MIGRATION_14_15
import com.inkleaf.data.db.MIGRATION_15_16
import com.inkleaf.data.db.MIGRATION_16_17
import com.inkleaf.data.db.MIGRATION_17_18
import com.inkleaf.data.db.MIGRATION_18_19
import com.inkleaf.data.db.MIGRATION_19_20
import com.inkleaf.data.db.MIGRATION_20_21
import com.inkleaf.data.db.MIGRATION_21_22
import com.inkleaf.data.db.MIGRATION_22_23
import com.inkleaf.data.db.MIGRATION_23_24
import com.inkleaf.data.db.SEED_CALLBACK
import com.inkleaf.data.download.DownloadManager
import com.inkleaf.data.download.LocalBookBytes
import com.inkleaf.data.db.LegacyDbFileMigration
import com.inkleaf.data.repository.RoomCollectionRepository
import com.inkleaf.data.repository.RoomColorProfileRepository
import com.inkleaf.data.repository.RoomDownloadRepository
import com.inkleaf.data.repository.RoomNovelBookmarkRepository
import com.inkleaf.data.repository.RoomNovelProgressRepository
import com.inkleaf.data.repository.RoomReadProgressRepository
import com.inkleaf.data.repository.RoomReadingStatsRepository
import com.inkleaf.data.repository.RoomLibraryRepository
import com.inkleaf.data.repository.RoomSeriesAutoTypeRepository
import com.inkleaf.data.repository.RoomSeriesOverrideRepository
import com.inkleaf.data.repository.RoomServerRepository
import com.inkleaf.data.repository.RoomSettingsRepository
import com.inkleaf.data.repository.RoomShelfRepository
import com.inkleaf.data.security.CredentialStore
import com.inkleaf.data.security.KeystoreCredentialStore
import com.inkleaf.domain.repository.DownloadRepository
import com.inkleaf.domain.repository.LibraryRepository
import com.inkleaf.domain.repository.NovelBookmarkRepository
import com.inkleaf.domain.repository.NovelProgressRepository
import com.inkleaf.domain.repository.ReadProgressRepository
import com.inkleaf.domain.repository.ReadingStatsRepository
import com.inkleaf.domain.repository.SeriesAutoTypeRepository
import com.inkleaf.domain.repository.SeriesOverrideRepository
import com.inkleaf.domain.repository.ServerRepository
import com.inkleaf.domain.repository.SettingsRepository
import com.inkleaf.domain.repository.CollectionRepository
import com.inkleaf.domain.repository.ColorProfileRepository
import com.inkleaf.domain.repository.ShelfRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides @Singleton
    fun database(@ApplicationContext ctx: Context): AppDatabase {
        LegacyDbFileMigration.migrate(ctx.getDatabasePath("inkleaf.db").parentFile!!)
        return Room.databaseBuilder(ctx, AppDatabase::class.java, "inkleaf.db")
            .addMigrations(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15,
                MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
                MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23,
                MIGRATION_23_24,
            )
            .addCallback(SEED_CALLBACK)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides @Singleton
    fun settingsRepository(db: AppDatabase): SettingsRepository = RoomSettingsRepository(db.settingsDao())

    @Provides @Singleton
    fun keystoreCredentialStore(): KeystoreCredentialStore = KeystoreCredentialStore()

    /** CredentialStore binding for places that only need the interface. */
    @Provides @Singleton
    fun credentialStore(store: KeystoreCredentialStore): CredentialStore = store

    @Provides @Singleton
    fun serverRepository(db: AppDatabase, credentials: KeystoreCredentialStore): ServerRepository =
        RoomServerRepository(db.serverDao(), credentials)

    @Provides @Singleton
    fun downloadRepository(db: AppDatabase): DownloadRepository =
        RoomDownloadRepository(db.downloadDao())

    /** Narrow read interface for places that only need local book bytes (DIP). */
    @Provides @Singleton
    fun localBookBytes(manager: DownloadManager): LocalBookBytes = manager

    @Provides @Singleton
    fun shelfRepository(db: AppDatabase): ShelfRepository =
        RoomShelfRepository(db.shelfDao())

    @Provides @Singleton
    fun seriesOverrideRepository(db: AppDatabase): SeriesOverrideRepository =
        RoomSeriesOverrideRepository(db.seriesOverrideDao())

    @Provides @Singleton
    fun libraryRepository(db: AppDatabase): LibraryRepository =
        RoomLibraryRepository(db.libraryDao())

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
    fun readingStatsRepository(db: AppDatabase): ReadingStatsRepository =
        RoomReadingStatsRepository(
            sessions = db.readingSessionDao(),
            readProgress = db.readProgressDao(),
            novelProgress = db.novelProgressDao(),
        )

    @Provides @Singleton
    fun novelBookmarkRepository(db: AppDatabase): NovelBookmarkRepository =
        RoomNovelBookmarkRepository(db.novelBookmarkDao())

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
    fun collectionRepository(db: AppDatabase): CollectionRepository =
        RoomCollectionRepository(db.collectionDao())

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
        com.inkleaf.data.plugin.repo.PluginRepoClient(
            // Set timeouts so a slow/hanging repo does not block the download indefinitely.
            okhttp3.OkHttpClient.Builder()
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(120, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
        )

    @Provides @Singleton
    fun githubReleaseClient(): com.inkleaf.data.update.GithubReleaseClient =
        com.inkleaf.data.update.GithubReleaseClient(
            okhttp3.OkHttpClient.Builder()
                .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                // The APK download can be large → more generous call timeout.
                .callTimeout(180, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
        )
}
