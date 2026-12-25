package com.inkleaf.app

import android.app.Application
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class InkLeafApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        val manufacturer = Build.MANUFACTURER
        val isOnyx = manufacturer.equals("ONYX", ignoreCase = true)
        Log.i("InkLeafApp", "Device-Manufacturer=$manufacturer | Onyx-E-Ink-Mode=${if (isOnyx) "ACTIVE" else "INACTIVE (No-Op)"}")
    }
}
