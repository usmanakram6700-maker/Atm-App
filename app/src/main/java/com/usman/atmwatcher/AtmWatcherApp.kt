package com.usman.atmwatcher

import android.app.Application
import com.usman.atmwatcher.data.db.AtmWatcherDatabase
import com.usman.atmwatcher.data.settings.SettingsRepository
import com.usman.atmwatcher.domain.MonitoringCoordinator
import com.usman.atmwatcher.notification.AlertNotifier
import com.usman.atmwatcher.worker.WatcherBackupWorker
import kotlinx.coroutines.launch

class AtmWatcherApp : Application() {

    lateinit var database: AtmWatcherDatabase
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var alertNotifier: AlertNotifier
        private set

    lateinit var monitoringCoordinator: MonitoringCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        database = AtmWatcherDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        alertNotifier = AlertNotifier(this).apply { ensureChannels() }
        monitoringCoordinator = MonitoringCoordinator(
            snapshotDao = database.atmSnapshotDao(),
            alertLogDao = database.alertLogDao(),
            settingsRepository = settingsRepository,
            alertNotifier = alertNotifier
        )

        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            monitoringCoordinator.loadPersistedState()
            val settings = settingsRepository.getSettings()
            if (settings.isWatchingEnabled) {
                WatcherBackupWorker.schedule(this@AtmWatcherApp)
            } else {
                WatcherBackupWorker.cancel(this@AtmWatcherApp)
            }
            com.usman.atmwatcher.service.StatusOverlayService.sync(
                this@AtmWatcherApp,
                settings.showStatusOverlay
            )
        }
    }
}
