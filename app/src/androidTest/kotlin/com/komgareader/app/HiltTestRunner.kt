package com.komgareader.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner

/**
 * Ersetzt die App-Application im Instrumented-Test durch [HiltWorkManagerTestApp_Application]
 * (generiert aus [WorkManagerTestApplication] via `@CustomTestApplication`), damit die
 * `@TestInstallIn`-Module (z.B. in-memory-DB) greifen **und** WorkManager on-demand initialisiert
 * ist (wie in Produktion [KomgaReaderApp]). Der frühere `HiltTestApplication` implementierte kein
 * `Configuration.Provider` → jeder Reader-Open warf `WorkManager is not initialized properly`.
 * Referenziert in `app/build.gradle.kts` als `testInstrumentationRunner`.
 */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader?, name: String?, context: Context?): Application =
        super.newApplication(cl, HiltWorkManagerTestApp_Application::class.java.name, context)
}
