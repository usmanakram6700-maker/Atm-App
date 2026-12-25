package com.usman.atmwatcher.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.usman.atmwatcher.AtmWatcherApp
import com.usman.atmwatcher.data.db.AlertLogEntity
import com.usman.atmwatcher.data.db.AtmSnapshotEntity
import com.usman.atmwatcher.data.settings.WatcherSettings
import com.usman.atmwatcher.domain.WatcherRuntimeStatus
import com.usman.atmwatcher.model.DashboardMetrics
import com.usman.atmwatcher.service.AtmAccessibilityService
import com.usman.atmwatcher.service.WatcherForegroundService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AtmWatcherApp
    private val settingsRepo = app.settingsRepository
    private val db = app.database

    val settings: StateFlow<WatcherSettings> = settingsRepo.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = WatcherSettings()
        )

    val recentAlerts: StateFlow<List<AlertLogEntity>> = db.alertLogDao()
        .observeRecentAlerts()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val monitoredAtms: StateFlow<List<AtmSnapshotEntity>> = db.atmSnapshotDao()
        .observeAllAtms()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val isServiceConnected: StateFlow<Boolean> = AtmAccessibilityService.isConnected

    val runtimeStatus: StateFlow<WatcherRuntimeStatus> = app.monitoringCoordinator.runtimeStatus

    val dashboardMetrics: StateFlow<DashboardMetrics?> = app.monitoringCoordinator.dashboardMetrics

    val lastRawLines: StateFlow<List<String>> = app.monitoringCoordinator.lastRawLines

    val isSessionNeedsAttention: StateFlow<Boolean> = app.monitoringCoordinator.isSessionNeedsAttention

    val sessionAttentionReason: StateFlow<String?> = app.monitoringCoordinator.sessionAttentionReason

    val lastConfirmedTimestamp: StateFlow<Long> = app.monitoringCoordinator.lastConfirmedTimestamp

    fun setWatchingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.monitoringCoordinator.setWatchingEnabled(app, enabled)
        }
    }

    fun updateKeepForegroundWhenStopped(keep: Boolean) {
        viewModelScope.launch { settingsRepo.updateKeepForegroundWhenStopped(keep) }
    }

    fun updateSessionAttentionConfig(keywordsCsv: String, graceCount: Int) {
        viewModelScope.launch { settingsRepo.updateSessionAttentionConfig(keywordsCsv, graceCount) }
    }

    fun updateOverlaySettings(
        show: Boolean,
        style: String,
        corner: String,
        opacity: Float,
        dotSizeDp: Int
    ) {
        viewModelScope.launch {
            settingsRepo.updateOverlaySettings(show, style, corner, opacity, dotSizeDp)
            com.usman.atmwatcher.service.StatusOverlayService.sync(app, show)
        }
    }

    fun updateTargetPackageName(pkg: String) {
        viewModelScope.launch { settingsRepo.updateTargetPackageName(pkg) }
    }

    fun updatePollingIntervalSeconds(seconds: Int) {
        viewModelScope.launch { settingsRepo.updatePollingIntervalSeconds(seconds) }
    }

    fun updateAutoRefreshAndCollect(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateAutoRefreshAndCollect(enabled) }
    }

    fun updateReturnToWatcherAfterSync(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateReturnToWatcherAfterSync(enabled) }
    }

    fun updateWakeScreenOnCheck(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateWakeScreenOnCheck(enabled) }
    }

    fun updateOcrFallbackEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateOcrFallbackEnabled(enabled) }
    }

    fun updateAutoLaunchTargetApp(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.updateAutoLaunchTargetApp(enabled) }
    }

    fun updateAlarmSound(uri: String, title: String) {
        viewModelScope.launch {
            settingsRepo.updateAlarmSound(uri, title)
            app.alertNotifier.ensureChannels(uri)
        }
    }

    fun updateTelegramSettings(enabled: Boolean, token: String, chatId: String) {
        viewModelScope.launch { settingsRepo.updateTelegramSettings(enabled, token, chatId) }
    }

    fun markOnboardingCompleted() {
        viewModelScope.launch { settingsRepo.setOnboardingCompleted(true) }
    }

    fun triggerManualScan() {
        if (AtmAccessibilityService.isConnected.value) {
            WatcherForegroundService.start(app)
            AtmAccessibilityService.triggerScanIfRunning(
                allowAutoLaunch = true,
                allowAutoCollect = true,
                returnToWatcher = true
            )
        }
    }

    fun fireTestAlert(critical: Boolean) {
        viewModelScope.launch {
            app.monitoringCoordinator.fireTestAlert(critical = critical)
        }
    }

    fun dismissActiveNotifications() {
        app.alertNotifier.cancelAllAlertNotifications()
    }

    fun clearAlertLog() {
        viewModelScope.launch {
            db.alertLogDao().clearAll()
        }
    }
}
