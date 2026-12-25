package com.usman.atmwatcher.domain

import android.content.Context
import com.usman.atmwatcher.data.db.AlertLogDao
import com.usman.atmwatcher.data.db.AlertLogEntity
import com.usman.atmwatcher.data.db.AtmSnapshotDao
import com.usman.atmwatcher.data.db.AtmSnapshotEntity
import com.usman.atmwatcher.data.settings.SettingsRepository
import com.usman.atmwatcher.data.settings.WatcherSettings
import com.usman.atmwatcher.model.AlertEvent
import com.usman.atmwatcher.model.AlertSeverity
import com.usman.atmwatcher.model.AtmSnapshot
import com.usman.atmwatcher.model.DashboardMetrics
import com.usman.atmwatcher.model.OverlayState
import com.usman.atmwatcher.model.ParsedScreen
import com.usman.atmwatcher.notification.AlertNotifier
import com.usman.atmwatcher.notification.TelegramNotifier
import com.usman.atmwatcher.service.AtmAccessibilityService
import com.usman.atmwatcher.service.WatcherForegroundService
import com.usman.atmwatcher.worker.WatcherBackupWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WatcherRuntimeStatus(
    val lastScanTimestamp: Long = 0L,
    val lastScanSummary: String = "Waiting for first scan",
    val lastSource: String = "—"
)

class MonitoringCoordinator(
    private val snapshotDao: AtmSnapshotDao,
    private val alertLogDao: AlertLogDao,
    private val settingsRepository: SettingsRepository,
    private val alertNotifier: AlertNotifier
) {
    private val mutex = Mutex()

    @Volatile
    private var lastViewedAtmId: String? = null

    @Volatile
    private var consecutiveUnreadableCount: Int = 0

    private val _runtimeStatus = MutableStateFlow(WatcherRuntimeStatus())
    val runtimeStatus: StateFlow<WatcherRuntimeStatus> = _runtimeStatus.asStateFlow()

    private val _dashboardMetrics = MutableStateFlow<DashboardMetrics?>(null)
    val dashboardMetrics: StateFlow<DashboardMetrics?> = _dashboardMetrics.asStateFlow()

    private val _lastRawLines = MutableStateFlow<List<String>>(emptyList())
    val lastRawLines: StateFlow<List<String>> = _lastRawLines.asStateFlow()

    private val _overlayState = MutableStateFlow(OverlayState.GREEN)
    val overlayState: StateFlow<OverlayState> = _overlayState.asStateFlow()

    private val _isSessionNeedsAttention = MutableStateFlow(false)
    val isSessionNeedsAttention: StateFlow<Boolean> = _isSessionNeedsAttention.asStateFlow()

    private val _sessionAttentionReason = MutableStateFlow<String?>(null)
    val sessionAttentionReason: StateFlow<String?> = _sessionAttentionReason.asStateFlow()

    private val _lastConfirmedTimestamp = MutableStateFlow(0L)
    val lastConfirmedTimestamp: StateFlow<Long> = _lastConfirmedTimestamp.asStateFlow()

    suspend fun loadPersistedState() {
        val settings = settingsRepository.getSettings()
        val savedDash = snapshotDao.getByAtmId(AtmSnapshotEntity.DASHBOARD_ROW_ID)
        if (savedDash != null) {
            val confirmedTs = if (savedDash.lastConfirmedTimestamp > 0L) savedDash.lastConfirmedTimestamp else savedDash.timestamp
            if (confirmedTs > _lastConfirmedTimestamp.value) {
                _lastConfirmedTimestamp.value = confirmedTs
            }
            savedDash.configLoad?.let { json ->
                runCatching {
                    val obj = org.json.JSONObject(json)
                    val pct = if (obj.has("pct") && !obj.isNull("pct")) obj.getDouble("pct") else null
                    _dashboardMetrics.value = DashboardMetrics(
                        networkPositionPercent = pct,
                        outOfCash = obj.optInt("ooc", 0),
                        outOfService = obj.optInt("oos", 0),
                        nonOperational = obj.optInt("nop", 0),
                        lowCash = obj.optInt("lc", 0),
                        timestamp = confirmedTs
                    )
                    if (_runtimeStatus.value.lastScanTimestamp == 0L) {
                        _runtimeStatus.value = WatcherRuntimeStatus(
                            lastScanTimestamp = confirmedTs,
                            lastScanSummary = "Restored last confirmed Dashboard",
                            lastSource = "Saved"
                        )
                    }
                }
            }
        }

        val sessionRow = snapshotDao.getByAtmId(AtmSnapshotEntity.SESSION_ROW_ID)
        _isSessionNeedsAttention.value =
            sessionRow?.activeConditions()?.contains(SnapshotDiffEngine.CONDITION_SESSION_NEEDS_ATTENTION) == true

        refreshOverlayState(settings)
    }

    /**
     * Manual start/stop control for the watcher:
     *  - Stopping immediately sets overlay to GRAY, stops polling, cancels WorkManager,
     *    silences all future alerts, and writes a neutral INFO audit log entry.
     *  - Resuming re-arms WorkManager, restarts polling, logs a neutral INFO entry,
     *    and immediately triggers one read cycle.
     */
    suspend fun setWatchingEnabled(context: Context, enabled: Boolean) = mutex.withLock {
        val now = System.currentTimeMillis()
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
        settingsRepository.updateIsWatchingEnabled(enabled)
        val settings = settingsRepository.getSettings()

        if (!enabled) {
            consecutiveUnreadableCount = 0
            com.usman.atmwatcher.notification.AlarmSoundPlayer.stop()
            _overlayState.value = OverlayState.GRAY
            WatcherBackupWorker.cancel(context)

            if (settings.keepForegroundWhenStopped) {
                WatcherForegroundService.pausePolling(context)
            } else {
                WatcherForegroundService.stop(context)
            }

            _runtimeStatus.value = _runtimeStatus.value.copy(
                lastScanSummary = "Watcher stopped by user at $timeStr"
            )

            // Neutral non-alert audit trail entry
            alertLogDao.insert(
                AlertLogEntity(
                    atmId = "WATCHER",
                    conditionKey = "WATCHER_STOPPED",
                    severity = AlertSeverity.INFO.name,
                    title = "Watcher stopped by user at $timeStr",
                    message = "All monitoring, polling, and alerts paused by user.",
                    timestamp = now
                )
            )
        } else {
            WatcherBackupWorker.schedule(context)
            WatcherForegroundService.start(context)

            _runtimeStatus.value = _runtimeStatus.value.copy(
                lastScanSummary = "Watcher resumed at $timeStr — running immediate check"
            )

            alertLogDao.insert(
                AlertLogEntity(
                    atmId = "WATCHER",
                    conditionKey = "WATCHER_RESUMED",
                    severity = AlertSeverity.INFO.name,
                    title = "Watcher resumed at $timeStr",
                    message = "Monitoring resumed; triggering immediate status check.",
                    timestamp = now
                )
            )

            refreshOverlayState(settings)

            // Immediately perform one read cycle rather than waiting for next polling interval
            if (AtmAccessibilityService.isConnected.value) {
                AtmAccessibilityService.triggerScanIfRunning(
                    allowAutoLaunch = settings.autoLaunchTargetApp,
                    allowAutoCollect = settings.autoRefreshAndCollect,
                    returnToWatcher = settings.returnToWatcherAfterSync
                )
            }
        }
    }

    suspend fun processParsedScreen(
        screen: ParsedScreen,
        sampledDeviceHealth: Map<String, Boolean> = emptyMap(),
        sourceLabel: String = "Accessibility",
        rawLines: List<String> = emptyList()
    ) = mutex.withLock {
        val now = System.currentTimeMillis()
        val settings = settingsRepository.getSettings()

        // Stopping means stopping — zero processing or alerts while stopped
        if (!settings.isWatchingEnabled) {
            _overlayState.value = OverlayState.GRAY
            return@withLock
        }

        if (rawLines.isNotEmpty()) {
            _lastRawLines.value = rawLines.take(40)
        }

        when (screen) {
            is ParsedScreen.LoginRequired -> {
                consecutiveUnreadableCount = 0
                _runtimeStatus.value = WatcherRuntimeStatus(
                    lastScanTimestamp = now,
                    lastScanSummary = "Login screen open (auto-refresh paused)",
                    lastSource = sourceLabel
                )
            }

            is ParsedScreen.SessionNeedsAttention -> {
                // Do NOT overwrite last known-good ATM status/cash snapshot!
                val reason = "Matched text \"${screen.matchedText}\" (keyword: \"${screen.matchedKeyword}\")"
                handleSessionAttention(needsAttention = true, triggerDetails = reason, settings = settings, now = now)
                _runtimeStatus.value = WatcherRuntimeStatus(
                    lastScanTimestamp = now,
                    lastScanSummary = "Session needs attention ($reason)",
                    lastSource = sourceLabel
                )
            }

            is ParsedScreen.Dashboard -> {
                consecutiveUnreadableCount = 0
                _lastConfirmedTimestamp.value = now
                handleSessionAttention(needsAttention = false, triggerDetails = "", settings = settings, now = now)

                val metrics = screen.metrics.copy(timestamp = now)
                _dashboardMetrics.value = metrics
                handleDashboardMetrics(metrics, settings)

                val pctLabel = metrics.networkPositionPercent?.let { " ($it%)" }.orEmpty()
                val totalIssues = metrics.outOfCash + metrics.outOfService +
                    metrics.nonOperational + metrics.lowCash
                _runtimeStatus.value = WatcherRuntimeStatus(
                    lastScanTimestamp = now,
                    lastScanSummary = "Dashboard$pctLabel — Active alerts: $totalIssues",
                    lastSource = sourceLabel
                )
            }

            is ParsedScreen.AtmList -> {
                consecutiveUnreadableCount = 0
                _lastConfirmedTimestamp.value = now
                handleSessionAttention(needsAttention = false, triggerDetails = "", settings = settings, now = now)

                if (screen.rows.size == 1) {
                    lastViewedAtmId = screen.rows.first().atmId
                }

                for (row in screen.rows) {
                    val incoming = AtmSnapshot(
                        atmId = row.atmId,
                        status = row.status,
                        deviceHealth = emptyMap(),
                        cashByDenomination = emptyMap(),
                        timestamp = now,
                        atmMake = row.atmMake,
                        branchCode = row.branch
                    )
                    processAtmSnapshot(incoming, settings)
                }

                _runtimeStatus.value = WatcherRuntimeStatus(
                    lastScanTimestamp = now,
                    lastScanSummary = "Read ATM List (${screen.rows.size} ATM(s))",
                    lastSource = sourceLabel
                )
            }

            is ParsedScreen.AtmDetails -> {
                consecutiveUnreadableCount = 0
                _lastConfirmedTimestamp.value = now
                handleSessionAttention(needsAttention = false, triggerDetails = "", settings = settings, now = now)

                val d = screen.details
                val resolvedId = d.displayId?.also { lastViewedAtmId = it } ?: lastViewedAtmId
                if (resolvedId == null) {
                    _runtimeStatus.value = WatcherRuntimeStatus(
                        lastScanTimestamp = now,
                        lastScanSummary = "ATM Details scrolled (scroll up once to identify ATM ID)",
                        lastSource = sourceLabel
                    )
                    refreshOverlayState(settings)
                    return@withLock
                }

                val combinedHealth = d.deviceHealthExplicit + sampledDeviceHealth
                val cassetteMap = d.cassettes.associateBy { it.cassetteNumber }
                val incoming = AtmSnapshot(
                    atmId = resolvedId,
                    status = d.status.orEmpty(),
                    deviceHealth = combinedHealth,
                    cashByDenomination = d.cashByDenomination,
                    timestamp = now,
                    branchCode = d.branchCode,
                    branchName = d.branchName,
                    atmMake = d.atmMake,
                    ipAddress = d.ipAddress,
                    configLoad = d.configLoad,
                    totalCashAvailable = d.totalCashAvailable,
                    cassettes = cassetteMap
                )
                processAtmSnapshot(incoming, settings)

                val detailNote = when {
                    d.totalCashAvailable != null -> SnapshotDiffEngine.formatPkr(d.totalCashAvailable)
                    d.cassettes.isNotEmpty() -> "${d.cassettes.size} cassette(s) read"
                    else -> d.status ?: "updated"
                }
                _runtimeStatus.value = WatcherRuntimeStatus(
                    lastScanTimestamp = now,
                    lastScanSummary = "Read ATM $resolvedId ($detailNote)",
                    lastSource = sourceLabel
                )
            }

            is ParsedScreen.Unknown -> {
                // Target app is in foreground and NOT Login screen, yet layout is unreadable
                consecutiveUnreadableCount++
                val grace = settings.unreadableGraceCount.coerceAtLeast(1)
                if (consecutiveUnreadableCount >= grace) {
                    val reason = "Grace period exceeded: $consecutiveUnreadableCount consecutive unreadable screens while target app was in foreground"
                    handleSessionAttention(needsAttention = true, triggerDetails = reason, settings = settings, now = now)
                    _runtimeStatus.value = WatcherRuntimeStatus(
                        lastScanTimestamp = now,
                        lastScanSummary = "Session needs attention ($consecutiveUnreadableCount unreadable reads)",
                        lastSource = sourceLabel
                    )
                } else {
                    _runtimeStatus.value = WatcherRuntimeStatus(
                        lastScanTimestamp = now,
                        lastScanSummary = "Unreadable screen ($consecutiveUnreadableCount/$grace before warning)",
                        lastSource = sourceLabel
                    )
                }
            }
        }

        refreshOverlayState(settings)
    }

    suspend fun fireTestAlert(critical: Boolean = false) {
        val settings = settingsRepository.getSettings()
        val event = if (critical) {
            AlertEvent(
                atmId = "DASHBOARD",
                conditionKey = "TEST_CRIT_${System.currentTimeMillis()}",
                severity = AlertSeverity.CRITICAL,
                title = "DASHBOARD: 1 ATM(s) OutOfService",
                message = "Test Critical Alarm (${settings.alarmSoundTitle}). Tap 'Dismiss Alarm' or 'Silence Alarms' to stop.",
                timestamp = System.currentTimeMillis()
            )
        } else {
            AlertEvent(
                atmId = "DASHBOARD",
                conditionKey = "TEST_WARN_${System.currentTimeMillis()}",
                severity = AlertSeverity.WARNING,
                title = "DASHBOARD: 1 ATM(s) LowCash",
                message = "Test Warning: UBL Dashboard reports 1 ATM in LowCash state.",
                timestamp = System.currentTimeMillis()
            )
        }
        emitAlerts(listOf(event), settings)
    }

    private suspend fun handleSessionAttention(
        needsAttention: Boolean,
        triggerDetails: String,
        settings: WatcherSettings,
        now: Long
    ) {
        val prevSession = snapshotDao.getByAtmId(AtmSnapshotEntity.SESSION_ROW_ID)
        val (updatedConditions, alerts) = SnapshotDiffEngine.diffSessionAttention(
            previousActiveConditions = prevSession?.activeConditions().orEmpty(),
            needsAttention = needsAttention,
            triggerDetails = triggerDetails,
            timestamp = now
        )

        _isSessionNeedsAttention.value =
            updatedConditions.contains(SnapshotDiffEngine.CONDITION_SESSION_NEEDS_ATTENTION)
        _sessionAttentionReason.value = if (_isSessionNeedsAttention.value) {
            triggerDetails.ifBlank { _sessionAttentionReason.value }
        } else {
            null
        }

        val sessionSnapshot = AtmSnapshot(
            atmId = AtmSnapshotEntity.SESSION_ROW_ID,
            status = if (needsAttention) "SESSION_NEEDS_ATTENTION" else "OK",
            deviceHealth = emptyMap(),
            cashByDenomination = emptyMap(),
            timestamp = now
        )
        snapshotDao.upsert(
            AtmSnapshotEntity.fromSnapshot(
                snapshot = sessionSnapshot,
                activeConditions = updatedConditions,
                lastConfirmedTimestamp = _lastConfirmedTimestamp.value
            )
        )

        emitAlerts(alerts, settings)
    }

    private suspend fun processAtmSnapshot(
        incoming: AtmSnapshot,
        settings: WatcherSettings
    ) {
        val prevEntity = snapshotDao.getByAtmId(incoming.atmId)
        val diff = SnapshotDiffEngine.diffAtm(
            previous = prevEntity?.toSnapshot(),
            previousActiveConditions = prevEntity?.activeConditions().orEmpty(),
            incoming = incoming
        )

        snapshotDao.upsert(
            AtmSnapshotEntity.fromSnapshot(
                snapshot = diff.mergedSnapshot,
                activeConditions = diff.updatedActiveConditions,
                lastConfirmedTimestamp = incoming.timestamp
            )
        )

        emitAlerts(diff.alertsToEmit, settings)
    }

    private suspend fun handleDashboardMetrics(
        metrics: DashboardMetrics,
        settings: WatcherSettings
    ) {
        val prevDash = snapshotDao.getByAtmId(AtmSnapshotEntity.DASHBOARD_ROW_ID)
        val (updatedConditions, alerts) = SnapshotDiffEngine.diffDashboard(
            previousActiveConditions = prevDash?.activeConditions().orEmpty(),
            metrics = metrics
        )

        val dashJson = org.json.JSONObject().apply {
            if (metrics.networkPositionPercent != null) put("pct", metrics.networkPositionPercent)
            put("ooc", metrics.outOfCash)
            put("oos", metrics.outOfService)
            put("nop", metrics.nonOperational)
            put("lc", metrics.lowCash)
        }.toString()

        val dashSnapshot = AtmSnapshot(
            atmId = AtmSnapshotEntity.DASHBOARD_ROW_ID,
            status = "Position ${metrics.networkPositionPercent ?: 0.0}%",
            deviceHealth = emptyMap(),
            cashByDenomination = emptyMap(),
            timestamp = metrics.timestamp,
            configLoad = dashJson
        )
        snapshotDao.upsert(
            AtmSnapshotEntity.fromSnapshot(
                snapshot = dashSnapshot,
                activeConditions = updatedConditions,
                lastConfirmedTimestamp = metrics.timestamp
            )
        )

        emitAlerts(alerts, settings)
    }

    private suspend fun refreshOverlayState(settings: WatcherSettings) {
        if (!settings.isWatchingEnabled) {
            _overlayState.value = OverlayState.GRAY
            return
        }

        val dashConditions = snapshotDao.getByAtmId(AtmSnapshotEntity.DASHBOARD_ROW_ID)
            ?.activeConditions().orEmpty()
        val atmEntities = snapshotDao.observeAllAtms().first()
        val atmConditions = atmEntities.flatMap { it.activeConditions() }.toSet()

        val hasCritical = dashConditions.contains(SnapshotDiffEngine.CONDITION_DASH_OUT_OF_CASH) ||
            dashConditions.contains(SnapshotDiffEngine.CONDITION_DASH_OUT_OF_SERVICE) ||
            dashConditions.contains(SnapshotDiffEngine.CONDITION_DASH_NON_OPERATIONAL) ||
            dashConditions.contains(SnapshotDiffEngine.CONDITION_DASH_NETWORK_DROP) ||
            atmConditions.contains(SnapshotDiffEngine.CONDITION_STATUS)

        val hasWarning = _isSessionNeedsAttention.value ||
            dashConditions.contains(SnapshotDiffEngine.CONDITION_DASH_LOW_CASH)

        _overlayState.value = when {
            hasCritical -> OverlayState.RED
            hasWarning -> OverlayState.AMBER
            else -> OverlayState.GREEN
        }
    }

    private suspend fun emitAlerts(alerts: List<AlertEvent>, settings: WatcherSettings) {
        for (event in alerts) {
            alertLogDao.insert(
                AlertLogEntity(
                    atmId = event.atmId,
                    conditionKey = event.conditionKey,
                    severity = event.severity.name,
                    title = event.title,
                    message = event.message,
                    timestamp = event.timestamp
                )
            )
            if (event.severity != AlertSeverity.INFO) {
                alertNotifier.postAlert(event, customAlarmUri = settings.alarmSoundUri)
                TelegramNotifier.sendIfEnabled(settings, event)
            }
        }
    }
}
