package com.finderapi.app

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.finderapi.app.data.AppSettings
import com.finderapi.app.work.SyncWorker
import com.finderapi.app.work.ensureNotificationChannel
import java.util.concurrent.TimeUnit

class FinderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        ensureNotificationChannel(this)
        scheduleSync()
    }

    private fun scheduleSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "watched-sync",
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}
