package com.usman.atmwatcher.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.usman.atmwatcher.AtmWatcherApp
import com.usman.atmwatcher.service.AtmAccessibilityService
import com.usman.atmwatcher.service.WatcherForegroundService
import java.util.concurrent.TimeUnit

/**
 * Backup periodic WorkManager watchdog.
 * Ensures the foreground watcher service is alive and triggers a scan if the
 * event-driven/timer path missed a check.
 */
class WatcherBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AtmWatcherApp ?: return Result.success()
        val settings = app.settingsRepository.getSettings()
        if (!settings.isWatchingEnabled) {
            return Result.success()
        }

        if (AtmAccessibilityService.isConnected.value) {
            WatcherForegroundService.start(applicationContext)

            val lastScan = app.monitoringCoordinator.runtimeStatus.value.lastScanTimestamp
            val staleThresholdMs = settings.pollingIntervalSeconds.coerceAtLeast(30) * 2_000L
            if (System.currentTimeMillis() - lastScan > staleThresholdMs) {
                AtmAccessibilityService.triggerScanIfRunning(
                    allowAutoLaunch = settings.autoLaunchTargetApp,
                    allowAutoCollect = settings.autoRefreshAndCollect
                )
            }
        }

        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "atm_watcher_backup_watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<WatcherBackupWorker>(
                15, TimeUnit.MINUTES
            ).build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
