package com.usman.atmwatcher.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.usman.atmwatcher.data.settings.WatcherSettings
import com.usman.atmwatcher.ui.theme.AmberWarning
import com.usman.atmwatcher.ui.theme.CrimsonCritical
import com.usman.atmwatcher.ui.theme.UblBlue
import com.usman.atmwatcher.ui.theme.UblGreen
import com.usman.atmwatcher.util.SystemIntents
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: WatcherSettings,
    isServiceRunning: Boolean,
    isBatteryExempt: Boolean,
    canDrawOverlays: Boolean,
    lastRawLines: List<String>,
    onUpdateTargetPackage: (String) -> Unit,
    onUpdatePollingIntervalSeconds: (Int) -> Unit,
    onUpdateAutoRefreshAndCollect: (Boolean) -> Unit,
    onUpdateReturnToWatcherAfterSync: (Boolean) -> Unit,
    onUpdateWakeScreenOnCheck: (Boolean) -> Unit,
    onUpdateOcrFallback: (Boolean) -> Unit,
    onUpdateAutoLaunch: (Boolean) -> Unit,
    onUpdateKeepForegroundWhenStopped: (Boolean) -> Unit,
    onUpdateSessionAttentionConfig: (String, Int) -> Unit,
    onUpdateOverlaySettings: (Boolean, String, String, Float, Int) -> Unit,
    onUpdateAlarmSound: (String, String) -> Unit,
    onUpdateTelegram: (Boolean, String, String) -> Unit,
    onTestAlert: (Boolean) -> Unit,
    onOpenOnboarding: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    var packageInput by remember { mutableStateOf(settings.targetPackageName) }
    var keywordsInput by remember { mutableStateOf(settings.sessionAttentionKeywords.joinToString(", ")) }
    var graceInput by remember { mutableStateOf(settings.unreadableGraceCount.toString()) }
    var telegramToken by remember { mutableStateOf(settings.telegramBotToken) }
    var telegramChatId by remember { mutableStateOf(settings.telegramChatId) }
    var showRawDebug by remember { mutableStateOf(false) }

    var previewRingtone by remember { mutableStateOf<Ringtone?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { runCatching { previewRingtone?.stop() } }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                val ringtone = RingtoneManager.getRingtone(context, uri)
                val title = ringtone?.getTitle(context) ?: "Custom Tone"
                onUpdateAlarmSound(uri.toString(), title)
            } else {
                onUpdateAlarmSound("", "Default Alarm")
            }
        }
    }

    LaunchedEffect(settings) {
        if (packageInput != settings.targetPackageName && packageInput.isEmpty()) {
            packageInput = settings.targetPackageName
        }
        if (telegramToken.isEmpty()) telegramToken = settings.telegramBotToken
        if (telegramChatId.isEmpty()) telegramChatId = settings.telegramChatId
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Accessibility Service Status
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (isServiceRunning) UblGreen else CrimsonCritical)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isServiceRunning) {
                            "Accessibility Service: RUNNING"
                        } else {
                            "Accessibility Service: DISABLED"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Reads only visible UI inside your configured UBL ATM app. Never accesses credentials or banking APIs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF475569)
                )
                Button(
                    onClick = { SystemIntents.openAccessibilitySettings(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = UblBlue)
                ) {
                    Icon(Icons.Default.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Accessibility Settings")
                }
                OutlinedButton(onClick = onOpenOnboarding) {
                    Text("Step-by-Step Setup Guide (Android 13+ / MIUI)")
                }
            }
        }

        // 2. Target App & Auto-Refresh Cycle (30 sec & 1 min separate options)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Target App & Auto-Refresh",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = packageInput,
                    onValueChange = { packageInput = it },
                    label = { Text("Target App Package Name") },
                    placeholder = { Text(WatcherSettings.DEFAULT_TARGET_PACKAGE) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FilledTonalButton(onClick = { onUpdateTargetPackage(packageInput.trim()) }) {
                    Text("Save Package Name")
                }

                HorizontalDivider()

                Text(
                    text = "Refresh Interval",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatcherSettings.POLLING_PRESETS_SECONDS.forEach { sec ->
                        val label = when (sec) {
                            30 -> "30 sec"
                            60 -> "1 min"
                            120 -> "2 min"
                            300 -> "5 min"
                            else -> "${sec}s"
                        }
                        FilterChip(
                            selected = settings.pollingIntervalSeconds == sec,
                            onClick = { onUpdatePollingIntervalSeconds(sec) },
                            label = { Text(label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto Refresh & Collect Cash (Home Button)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Automatically reads Dashboard 4 counters, opens ATM List → ATM Details (Total Cash & Cassettes 1–4), then taps the top-right Home button to reload fresh data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.autoRefreshAndCollect,
                        onCheckedChange = onUpdateAutoRefreshAndCollect
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Launch Target App on Check", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Brings the UBL app to foreground if it's in the background when a check runs.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.autoLaunchTargetApp,
                        onCheckedChange = onUpdateAutoLaunch
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Return to ATM Watcher After Sync", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Brings ATM Watcher back to the front after each automatic check so you see the fresh Dashboard & Cash.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.returnToWatcherAfterSync,
                        onCheckedChange = onUpdateReturnToWatcherAfterSync
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sleep-Between-Checks (No-PIN Lock)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Keeps screen OFF between checks, wakes briefly to collect data, then locks screen back OFF automatically (works when lock is None/Swipe).",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.wakeScreenOnCheck,
                        onCheckedChange = onUpdateWakeScreenOnCheck
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enable OCR Fallback (Android 11+)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "On-device ML Kit OCR fallback if Flutter semantics nodes are empty. 100% offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.ocrFallbackEnabled,
                        onCheckedChange = onUpdateOcrFallback
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keep running in background when stopped", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Off by default (fully stops foreground service when Watcher is stopped). Turn on to keep a minimal 'Watcher is stopped' notification.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.keepForegroundWhenStopped,
                        onCheckedChange = onUpdateKeepForegroundWhenStopped
                    )
                }
            }
        }

        // 2B. Persistent Status Overlay Settings
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Layers, contentDescription = null, tint = UblBlue)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Persistent Status Overlay",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!canDrawOverlays) {
                    Text(
                        text = "Overlay permission is required to draw the Green / Red / Amber / Gray indicator over other apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF64748B)
                    )
                    OutlinedButton(onClick = { SystemIntents.openOverlayPermissionSettings(context) }) {
                        Text("Grant Overlay Permission")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show status overlay", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Green = OK • Red = Critical • Amber = LowCash / Session • Gray = Stopped",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.showStatusOverlay && canDrawOverlays,
                        onCheckedChange = { enabled ->
                            if (enabled && !canDrawOverlays) {
                                SystemIntents.openOverlayPermissionSettings(context)
                            } else {
                                onUpdateOverlaySettings(
                                    enabled,
                                    settings.overlayStyle,
                                    settings.overlayCorner,
                                    settings.overlayOpacity,
                                    settings.overlayDotSizeDp
                                )
                            }
                        }
                    )
                }

                Text("Overlay Style", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.overlayStyle == WatcherSettings.OVERLAY_STYLE_BORDER,
                        onClick = {
                            onUpdateOverlaySettings(
                                settings.showStatusOverlay,
                                WatcherSettings.OVERLAY_STYLE_BORDER,
                                settings.overlayCorner,
                                settings.overlayOpacity,
                                settings.overlayDotSizeDp
                            )
                        },
                        label = { Text("Border") }
                    )
                    FilterChip(
                        selected = settings.overlayStyle == WatcherSettings.OVERLAY_STYLE_DOT,
                        onClick = {
                            onUpdateOverlaySettings(
                                settings.showStatusOverlay,
                                WatcherSettings.OVERLAY_STYLE_DOT,
                                settings.overlayCorner,
                                settings.overlayOpacity,
                                settings.overlayDotSizeDp
                            )
                        },
                        label = { Text("Dot (Draggable)") }
                    )
                }

                if (settings.overlayStyle == WatcherSettings.OVERLAY_STYLE_DOT) {
                    Text("Dot Corner", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            WatcherSettings.OVERLAY_CORNER_TOP_LEFT to "Top L",
                            WatcherSettings.OVERLAY_CORNER_TOP_RIGHT to "Top R",
                            WatcherSettings.OVERLAY_CORNER_BOTTOM_LEFT to "Bot L",
                            WatcherSettings.OVERLAY_CORNER_BOTTOM_RIGHT to "Bot R"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = settings.overlayCorner == key,
                                onClick = {
                                    onUpdateOverlaySettings(
                                        settings.showStatusOverlay,
                                        settings.overlayStyle,
                                        key,
                                        settings.overlayOpacity,
                                        settings.overlayDotSizeDp
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text(
                        text = "Dot Size: ${settings.overlayDotSizeDp} dp",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.overlayDotSizeDp.toFloat(),
                        onValueChange = { v ->
                            onUpdateOverlaySettings(
                                settings.showStatusOverlay,
                                settings.overlayStyle,
                                settings.overlayCorner,
                                settings.overlayOpacity,
                                v.toInt()
                            )
                        },
                        valueRange = 12f..36f
                    )
                }

                Text(
                    text = "Overlay Opacity: ${(settings.overlayOpacity * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = settings.overlayOpacity,
                    onValueChange = { v ->
                        onUpdateOverlaySettings(
                            settings.showStatusOverlay,
                            settings.overlayStyle,
                            settings.overlayCorner,
                            v,
                            settings.overlayDotSizeDp
                        )
                    },
                    valueRange = 0.2f..1.0f
                )
            }
        }

        // 2C. Session-Expired / Unreadable Screen Detection
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Session / Unreadable Screen Detection",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Raises a WARNING ('Session needs attention') without overwriting last confirmed ATM data if session/timeout wording appears or screens remain unreadable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B)
                )
                OutlinedTextField(
                    value = keywordsInput,
                    onValueChange = { keywordsInput = it },
                    label = { Text("Session / Timeout Keywords (comma-separated)") },
                    supportingText = { Text("Default: session, expired, timeout, please login again, try again") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = graceInput,
                    onValueChange = { graceInput = it.filter(Char::isDigit) },
                    label = { Text("Unreadable Screen Grace Count") },
                    supportingText = { Text("Consecutive unreadable reads before warning (default: 3)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FilledTonalButton(
                    onClick = {
                        val grace = graceInput.toIntOrNull()?.coerceIn(1, 20) ?: 3
                        graceInput = grace.toString()
                        onUpdateSessionAttentionConfig(keywordsInput, grace)
                    }
                ) {
                    Text("Save Session Detection Rules")
                }
            }
        }

        // 3. Custom Alarm Tone Picker
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = UblBlue)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Custom Alarm Tone",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Selected tone: ${settings.alarmSoundTitle}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Played repeatedly on Critical alerts (OutOfCash, OutOfService, NonOperational, Network Position drop, ATM down).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF64748B)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = {
                            val existingUri = settings.alarmSoundUri.takeIf { it.isNotBlank() }?.let {
                                runCatching { Uri.parse(it) }.getOrNull()
                            } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

                            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose Critical Alarm Tone")
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existingUri)
                            }
                            ringtonePickerLauncher.launch(intent)
                        }
                    ) {
                        Text("Choose Tone")
                    }

                    OutlinedButton(
                        onClick = {
                            if (isPreviewPlaying) {
                                runCatching { previewRingtone?.stop() }
                                isPreviewPlaying = false
                            } else {
                                val uri = settings.alarmSoundUri.takeIf { it.isNotBlank() }?.let {
                                    runCatching { Uri.parse(it) }.getOrNull()
                                } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                                val rt = uri?.let { RingtoneManager.getRingtone(context, it) }
                                if (rt != null) {
                                    previewRingtone = rt
                                    isPreviewPlaying = true
                                    runCatching { rt.play() }
                                    scope.launch {
                                        delay(3_000L)
                                        runCatching { rt.stop() }
                                        isPreviewPlaying = false
                                    }
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPreviewPlaying) "Stop" else "Preview")
                    }
                }
            }
        }

        // 4. Battery Optimization Exemption (MIUI / Xiaomi)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (isBatteryExempt) UblGreen else AmberWarning
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isBatteryExempt) {
                            "Battery Optimization: Exempt"
                        } else {
                            "Battery Optimization: Restricted"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(onClick = { SystemIntents.requestIgnoreBatteryOptimizations(context) }) {
                    Text("Request Ignore Battery Optimizations")
                }
            }
        }

        // 5. Optional Telegram Alert Forwarding
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Optional Telegram Alerts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Off by default. Pushes alerts to your own Telegram bot.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                    Switch(
                        checked = settings.telegramEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateTelegram(enabled, telegramToken, telegramChatId)
                        }
                    )
                }

                Card(colors = CardDefaults.cardColors(containerColor = AmberWarning.copy(alpha = 0.14f))) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = AmberWarning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Privacy notice: Enabling Telegram sends alert text to https://api.telegram.org. Leave OFF for 100% offline local-only monitoring.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (settings.telegramEnabled) {
                    OutlinedTextField(
                        value = telegramToken,
                        onValueChange = { telegramToken = it },
                        label = { Text("Telegram Bot Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = telegramChatId,
                        onValueChange = { telegramChatId = it },
                        label = { Text("Telegram Chat ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FilledTonalButton(
                        onClick = { onUpdateTelegram(true, telegramToken.trim(), telegramChatId.trim()) }
                    ) {
                        Text("Save Telegram Settings")
                    }
                }
            }
        }

        // 6. Diagnostics & Testing
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Diagnostics & Testing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Button(
                    onClick = { onTestAlert(true) },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonCritical),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Test Critical Alarm (Custom Tone)")
                }
                FilledTonalButton(
                    onClick = { onTestAlert(false) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Test Dashboard LowCash Alert")
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show Last Captured Screen Text", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = showRawDebug, onCheckedChange = { showRawDebug = it })
                }

                if (showRawDebug) {
                    Text(
                        text = if (lastRawLines.isEmpty()) {
                            "(No screen text captured yet — open the UBL app to capture)"
                        } else {
                            lastRawLines.joinToString("\n")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF475569)
                    )
                }
            }
        }

        // 7. About / Developer Credits Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "ATM Watcher v1.3.2",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = UblBlue
                )
                Text(
                    text = "App Developed & Designed by M Usman Akram",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1E293B)
                )
                Text(
                    text = "© 2026 All Rights Reserved",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF64748B)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
