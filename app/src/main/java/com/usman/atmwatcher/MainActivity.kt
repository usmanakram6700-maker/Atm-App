package com.usman.atmwatcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.usman.atmwatcher.notification.AlertNotifier
import com.usman.atmwatcher.service.WatcherForegroundService
import com.usman.atmwatcher.ui.MainViewModel
import com.usman.atmwatcher.ui.screens.AlertLogScreen
import com.usman.atmwatcher.ui.screens.CashOverviewScreen
import com.usman.atmwatcher.ui.screens.DashboardScreen
import com.usman.atmwatcher.ui.screens.OnboardingScreen
import com.usman.atmwatcher.ui.screens.SettingsScreen
import com.usman.atmwatcher.ui.theme.AtmWatcherTheme
import com.usman.atmwatcher.ui.theme.UblBlue
import com.usman.atmwatcher.util.SystemIntents

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val openAlertsSignal = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (intent?.getBooleanExtra(AlertNotifier.EXTRA_OPEN_ALERTS_TAB, false) == true) {
            com.usman.atmwatcher.notification.AlarmSoundPlayer.stop()
            openAlertsSignal.intValue++
        }

        if (SystemIntents.isAccessibilityServiceEnabled(this)) {
            WatcherForegroundService.start(this)
        }

        setContent {
            AtmWatcherTheme {
                AtmWatcherRoot(
                    viewModel = viewModel,
                    openAlertsTrigger = openAlertsSignal.intValue
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(AlertNotifier.EXTRA_OPEN_ALERTS_TAB, false)) {
            com.usman.atmwatcher.notification.AlarmSoundPlayer.stop()
            openAlertsSignal.intValue++
        }
    }
}

private enum class AppTab(val label: String) {
    DASHBOARD("Dashboard"),
    CASH("Cash"),
    ALERTS("Alerts"),
    SETTINGS("Settings"),
    SETUP("Setup")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtmWatcherRoot(
    viewModel: MainViewModel,
    openAlertsTrigger: Int
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val alerts by viewModel.recentAlerts.collectAsStateWithLifecycle()
    val monitoredAtms by viewModel.monitoredAtms.collectAsStateWithLifecycle()
    val serviceConnectedFlow by viewModel.isServiceConnected.collectAsStateWithLifecycle()
    val runtimeStatus by viewModel.runtimeStatus.collectAsStateWithLifecycle()
    val dashboardMetrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val lastRawLines by viewModel.lastRawLines.collectAsStateWithLifecycle()
    val isSessionNeedsAttention by viewModel.isSessionNeedsAttention.collectAsStateWithLifecycle()
    val sessionAttentionReason by viewModel.sessionAttentionReason.collectAsStateWithLifecycle()
    val lastConfirmedTimestamp by viewModel.lastConfirmedTimestamp.collectAsStateWithLifecycle()

    var isServiceEnabled by remember {
        mutableStateOf(SystemIntents.isAccessibilityServiceEnabled(context))
    }
    var isBatteryExempt by remember {
        mutableStateOf(SystemIntents.isIgnoringBatteryOptimizations(context))
    }
    var canDrawOverlays by remember {
        mutableStateOf(SystemIntents.canDrawOverlays(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isServiceEnabled = SystemIntents.isAccessibilityServiceEnabled(context)
                isBatteryExempt = SystemIntents.isIgnoringBatteryOptimizations(context)
                canDrawOverlays = SystemIntents.canDrawOverlays(context)
                if (isServiceEnabled && settings.isWatchingEnabled) {
                    WatcherForegroundService.start(context)
                }
                if (settings.showStatusOverlay && canDrawOverlays) {
                    com.usman.atmwatcher.service.StatusOverlayService.sync(context, true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val effectiveServiceRunning = serviceConnectedFlow || isServiceEnabled

    var selectedTab by remember(openAlertsTrigger) {
        mutableStateOf(
            when {
                openAlertsTrigger > 0 -> AppTab.ALERTS
                !effectiveServiceRunning && !settings.onboardingCompleted -> AppTab.SETUP
                else -> AppTab.DASHBOARD
            }
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    androidx.compose.foundation.layout.Column(
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = when (selectedTab) {
                                AppTab.DASHBOARD -> "ATM Watcher"
                                AppTab.CASH -> "ATM Details & Cash"
                                AppTab.ALERTS -> "Alerts"
                                AppTab.SETTINGS -> "Settings"
                                AppTab.SETUP -> "Setup Guide"
                            },
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "UBL ATM Monitor",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = UblBlue,
                    titleContentColor = Color.White
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = selectedTab == AppTab.DASHBOARD,
                    onClick = { selectedTab = AppTab.DASHBOARD },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Dashboard") },
                    label = { Text(AppTab.DASHBOARD.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.CASH,
                    onClick = { selectedTab = AppTab.CASH },
                    icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = "Cash") },
                    label = { Text(AppTab.CASH.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.ALERTS,
                    onClick = { selectedTab = AppTab.ALERTS },
                    icon = { Icon(Icons.Default.Notifications, contentDescription = "Alerts") },
                    label = { Text(AppTab.ALERTS.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AppTab.SETTINGS || selectedTab == AppTab.SETUP,
                    onClick = { selectedTab = AppTab.SETTINGS },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text(AppTab.SETTINGS.label) }
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            AppTab.DASHBOARD -> DashboardScreen(
                isServiceRunning = effectiveServiceRunning,
                isWatchingEnabled = settings.isWatchingEnabled,
                isSessionNeedsAttention = isSessionNeedsAttention,
                sessionAttentionReason = sessionAttentionReason,
                lastConfirmedTimestamp = lastConfirmedTimestamp,
                pollingIntervalSeconds = settings.pollingIntervalSeconds,
                runtimeStatus = runtimeStatus,
                dashboardMetrics = dashboardMetrics,
                monitoredAtms = monitoredAtms,
                onToggleWatching = viewModel::setWatchingEnabled,
                onOpenAtmList = { selectedTab = AppTab.CASH },
                onScanNow = viewModel::triggerManualScan,
                onSilenceAlarms = viewModel::dismissActiveNotifications,
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.CASH -> CashOverviewScreen(
                monitoredAtms = monitoredAtms,
                isSessionNeedsAttention = isSessionNeedsAttention,
                lastConfirmedTimestamp = lastConfirmedTimestamp,
                isServiceRunning = effectiveServiceRunning,
                isWatchingEnabled = settings.isWatchingEnabled,
                onSyncCashNow = viewModel::triggerManualScan,
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.ALERTS -> AlertLogScreen(
                alerts = alerts,
                onDismissNotifications = viewModel::dismissActiveNotifications,
                onClearHistory = viewModel::clearAlertLog,
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.SETTINGS -> SettingsScreen(
                settings = settings,
                isServiceRunning = effectiveServiceRunning,
                isBatteryExempt = isBatteryExempt,
                canDrawOverlays = canDrawOverlays,
                lastRawLines = lastRawLines,
                onUpdateTargetPackage = viewModel::updateTargetPackageName,
                onUpdatePollingIntervalSeconds = viewModel::updatePollingIntervalSeconds,
                onUpdateAutoRefreshAndCollect = viewModel::updateAutoRefreshAndCollect,
                onUpdateReturnToWatcherAfterSync = viewModel::updateReturnToWatcherAfterSync,
                onUpdateWakeScreenOnCheck = viewModel::updateWakeScreenOnCheck,
                onUpdateOcrFallback = viewModel::updateOcrFallbackEnabled,
                onUpdateAutoLaunch = viewModel::updateAutoLaunchTargetApp,
                onUpdateKeepForegroundWhenStopped = viewModel::updateKeepForegroundWhenStopped,
                onUpdateSessionAttentionConfig = viewModel::updateSessionAttentionConfig,
                onUpdateOverlaySettings = viewModel::updateOverlaySettings,
                onUpdateAlarmSound = viewModel::updateAlarmSound,
                onUpdateTelegram = viewModel::updateTelegramSettings,
                onTestAlert = viewModel::fireTestAlert,
                onOpenOnboarding = { selectedTab = AppTab.SETUP },
                modifier = Modifier.padding(innerPadding)
            )

            AppTab.SETUP -> OnboardingScreen(
                isServiceRunning = effectiveServiceRunning,
                isBatteryExempt = isBatteryExempt,
                canDrawOverlays = canDrawOverlays,
                onDone = {
                    viewModel.markOnboardingCompleted()
                    selectedTab = AppTab.DASHBOARD
                },
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}
