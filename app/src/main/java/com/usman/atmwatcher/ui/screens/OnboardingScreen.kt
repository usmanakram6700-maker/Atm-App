package com.usman.atmwatcher.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.usman.atmwatcher.ui.theme.EmeraldGreen
import com.usman.atmwatcher.util.SystemIntents

@Composable
fun OnboardingScreen(
    isServiceRunning: Boolean,
    isBatteryExempt: Boolean,
    canDrawOverlays: Boolean = false,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    var hasNotificationPerm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        )
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPerm = granted
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Setup ATM Watcher",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Android protects Accessibility permissions for your safety. Follow these 4 steps once to enable reliable local ATM monitoring.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Step 1: Notifications (Android 13+)
        SetupStepCard(
            stepNumber = 1,
            title = "Allow Notifications",
            description = "Required on Android 13+ so ATM Watcher can sound critical alarms and show the persistent background status badge.",
            icon = Icons.Default.Notifications,
            isComplete = hasNotificationPerm,
            actionLabel = if (hasNotificationPerm) "Granted" else "Grant Notification Permission",
            onAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        )

        // Step 2: Android 13+ Restricted Settings (for sideloaded APKs)
        SetupStepCard(
            stepNumber = 2,
            title = "Allow Restricted Settings (Android 13+)",
            description = "If you installed ATM Watcher outside Google Play, Android greys out Accessibility until you allow restricted settings:\n" +
                "1. Tap 'Open App Info' below.\n" +
                "2. Tap the 3-dot menu (⋮) in the top-right corner.\n" +
                "3. Tap 'Allow restricted settings' and confirm with your PIN/fingerprint.",
            icon = Icons.Default.Security,
            isComplete = isServiceRunning,
            actionLabel = "Open App Info",
            onAction = { SystemIntents.openAppDetailsSettings(context) }
        )

        // Step 3: Enable Accessibility Service
        SetupStepCard(
            stepNumber = 3,
            title = "Enable ATM Watcher Accessibility Service",
            description = "1. Tap 'Open Accessibility Settings' below.\n" +
                "2. Open 'Downloaded apps' (or 'Installed services').\n" +
                "3. Select 'ATM Watcher Monitor' and toggle it ON.",
            icon = Icons.Default.AccessibilityNew,
            isComplete = isServiceRunning,
            actionLabel = if (isServiceRunning) "Service Enabled" else "Open Accessibility Settings",
            onAction = { SystemIntents.openAccessibilitySettings(context) }
        )

        // Step 4: Battery Optimization & Xiaomi / MIUI
        SetupStepCard(
            stepNumber = 4,
            title = "Battery Exemption (Important for Xiaomi / MIUI)",
            description = "1. Tap 'Ignore Battery Optimizations' below and choose Allow.\n" +
                "2. On Xiaomi / MIUI / HyperOS, also open App Info → Autostart (ON), Battery saver → 'No restrictions', and lock ATM Watcher in the Recents screen.",
            icon = Icons.Default.BatteryChargingFull,
            isComplete = isBatteryExempt,
            actionLabel = if (isBatteryExempt) "Battery Exempt" else "Ignore Battery Optimizations",
            onAction = { SystemIntents.requestIgnoreBatteryOptimizations(context) }
        )

        // Step 5: MIUI Background Pop-Up Window Permission (required for Auto-Sync)
        SetupStepCard(
            stepNumber = 5,
            title = "Allow Background Pop-Up (Redmi / MIUI Auto-Sync)",
            description = "MIUI blocks background auto-sync from opening the UBL app unless you enable this once:\n" +
                "1. Tap 'Open App Info' below.\n" +
                "2. Tap 'Other permissions' (or 'Permissions').\n" +
                "3. Enable 'Display pop-up windows while running in the background' → Always allow.",
            icon = Icons.Default.Security,
            isComplete = false,
            actionLabel = "Open App Info",
            onAction = { SystemIntents.openAppDetailsSettings(context) }
        )

        // Step 6: Optional Status Overlay Permission (SYSTEM_ALERT_WINDOW)
        SetupStepCard(
            stepNumber = 6,
            title = "Status Overlay Permission (Optional)",
            description = "Allows ATM Watcher to display a thin colored screen border or draggable corner dot (Green = OK, Red = Critical, Amber = Warning / Session needs attention, Gray = Stopped) so you can see status at a glance from any screen.",
            icon = Icons.Default.AccessibilityNew,
            isComplete = canDrawOverlays,
            actionLabel = if (canDrawOverlays) "Overlay Permitted" else "Grant Display Over Other Apps",
            onAction = { SystemIntents.openOverlayPermissionSettings(context) }
        )

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onDone,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Continue to ATM Watcher")
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SetupStepCard(
    stepNumber: Int,
    title: String,
    description: String,
    icon: ImageVector,
    isComplete: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isComplete) {
                EmeraldGreen.copy(alpha = 0.10f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isComplete) EmeraldGreen else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Step $stepNumber: $title",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (isComplete) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Complete",
                        tint = EmeraldGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall
            )

            if (isComplete) {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            } else {
                FilledTonalButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}
