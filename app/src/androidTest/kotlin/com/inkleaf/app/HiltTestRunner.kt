package com.inkleaf.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/**
 * Replaces the app application in the instrumented test with [HiltWorkManagerTestApp_Application]
 * (generated from [WorkManagerTestApplication] via `@CustomTestApplication`) so that the
 * `@TestInstallIn` modules (e.g. in-memory DB) take effect **and** WorkManager is initialized
 * on demand (as in production [InkLeafApp]). The earlier `HiltTestApplication` did not implement
 * a `Configuration.Provider` → every reader open threw `WorkManager is not initialized properly`.
 * Referenced in `app/build.gradle.kts` as `testInstrumentationRunner`.
 */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, name: String?, context: Context?): Application =
        super.newApplication(cl, HiltWorkManagerTestApp_Application::class.java.name, context)
}
