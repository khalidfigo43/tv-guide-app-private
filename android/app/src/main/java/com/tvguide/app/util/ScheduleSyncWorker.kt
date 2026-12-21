package com.tvguide.app.util

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tvguide.app.data.repository.TvGuideRepository
import java.util.concurrent.TimeUnit

/** Refreshes schedules in the background so data stays current without opening the app. */
class ScheduleSyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        TvGuideRepository.getInstance(applicationContext).syncLatestSchedulesOnline(force = false)
        Result.success()
    } catch (e: Exception) {
        android.util.Log.w("ScheduleSyncWorker", "Background sync failed: ${e.message}")
        Result.retry()
    }

    companion object {
        private const val UNIQUE_NAME = "daily_schedule_sync"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<ScheduleSyncWorker>(12, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
