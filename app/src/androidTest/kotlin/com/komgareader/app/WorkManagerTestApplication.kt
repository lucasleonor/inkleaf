package com.komgareader.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.testing.CustomTestApplication
import dagger.hilt.components.SingletonComponent

/**
 * Base for the instrumented-test [Application]. Mirrors production [KomgaReaderApp]'s on-demand
 * WorkManager initialization: it implements [Configuration.Provider] and supplies the
 * [HiltWorkerFactory].
 *
 * Why this exists: the main manifest removes the default `WorkManagerInitializer`
 * (`tools:node="remove"`), because production relies on on-demand init via [KomgaReaderApp]'s
 * `Configuration.Provider`. That manifest is merged into the debug/androidTest build too, so the
 * plain `HiltTestApplication` — which does NOT implement `Configuration.Provider` — leaves the test
 * app with no WorkManager init at all. Any reader open then throws, because `ReaderViewModel`'s
 * init enqueues the screensaver cover worker via `WorkManager.getInstance(context)`:
 * `IllegalStateException: WorkManager is not initialized properly`.
 *
 * [CustomTestApplication] generates `HiltWorkManagerTestApp_Application` (a Hilt test application
 * extending this base), referenced by `HiltTestRunner`. `@CustomTestApplication` forbids `@Inject`
 * fields on the base, so the [HiltWorkerFactory] is pulled from the Hilt graph via an
 * [EntryPoint] inside the getter — which runs on first `WorkManager.getInstance` (reader open),
 * long after the Hilt component is ready.
 */
open class WorkManagerTestApplication : Application(), Configuration.Provider {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerFactoryEntryPoint {
        fun workerFactory(): HiltWorkerFactory
    }

    override val workManagerConfiguration: Configuration
        get() {
            val factory = EntryPointAccessors.fromApplication(this, WorkerFactoryEntryPoint::class.java)
                .workerFactory()
            return Configuration.Builder().setWorkerFactory(factory).build()
        }
}

@CustomTestApplication(WorkManagerTestApplication::class)
interface HiltWorkManagerTestApp
