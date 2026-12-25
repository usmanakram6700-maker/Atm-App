package com.usman.atmwatcher.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.content.ContextCompat
import com.usman.atmwatcher.AtmWatcherApp
import com.usman.atmwatcher.notification.AlertNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Bound foreground service with a persistent low-priority notification ("ATM Watcher running"
 * or "Watcher is stopped") and quick Start/Stop action button.
 */
class WatcherForegroundService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): WatcherForegroundService = this@WatcherForegroundService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pollingJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        startInForeground(isWatching = true)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_PAUSE_POLLING) {
            pollingJob?.cancel()
            pollingJob = null
            startInForeground(isWatching = false)
            return START_STICKY
        }

        serviceScope.launch {
            val app = application as AtmWatcherApp
            val settings = app.settingsRepository.getSettings()
            if (!settings.isWatchingEnabled) {
                pollingJob?.cancel()
                pollingJob = null
                if (settings.keepForegroundWhenStopped) {
                    startInForeground(isWatching = false)
                } else {
                    stopSelf()
                }
            } else {
                startInForeground(isWatching = true)
                if (pollingJob?.isActive != true) {
                    startPollingLoop()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        pollingJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(isWatching: Boolean) {
        val app = application as AtmWatcherApp
        val notification = app.alertNotifier.buildForegroundNotification(isWatching = isWatching)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                AlertNotifier.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(AlertNotifier.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun startPollingLoop() {
        pollingJob?.cancel()
        pollingJob = serviceScope.launch {
            val app = application as AtmWatcherApp
            while (isActive) {
                val settings = app.settingsRepository.getSettings()
                if (!settings.isWatchingEnabled) {
                    if (settings.keepForegroundWhenStopped) {
                        app.alertNotifier.updateForegroundNotification(isWatching = false)
                    } else {
                        stopSelf()
                    }
                    break
                }

                val intervalMs = settings.pollingIntervalSeconds.coerceAtLeast(15) * 1_000L

                if (AtmAccessibilityService.isConnected.value && settings.targetPackageName.isNotBlank()) {
                    AtmAccessibilityService.triggerScanIfRunning(
                        allowAutoLaunch = settings.autoLaunchTargetApp,
                        allowAutoCollect = settings.autoRefreshAndCollect,
                        returnToWatcher = settings.returnToWatcherAfterSync
                    )
                }

                delay(intervalMs)
            }
        }
    }

    companion object {
        private const val TAG = "WatcherForegroundSvc"
        private const val ACTION_PAUSE_POLLING = "com.usman.atmwatcher.ACTION_PAUSE_POLLING"

        fun start(context: Context) {
            try {
                val intent = Intent(context, WatcherForegroundService::class.java)
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start foreground service: ${e.message}")
            }
        }

        fun pausePolling(context: Context) {
            try {
                val intent = Intent(context, WatcherForegroundService::class.java).apply {
                    action = ACTION_PAUSE_POLLING
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to pause foreground service: ${e.message}")
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WatcherForegroundService::class.java))
        }
    }
}
