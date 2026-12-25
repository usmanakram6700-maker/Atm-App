package com.usman.atmwatcher.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoneyOff
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usman.atmwatcher.data.db.AtmSnapshotEntity
import com.usman.atmwatcher.domain.SnapshotDiffEngine
import com.usman.atmwatcher.domain.WatcherRuntimeStatus
import com.usman.atmwatcher.model.DashboardMetrics
import com.usman.atmwatcher.ui.theme.AmberWarning
import com.usman.atmwatcher.ui.theme.CrimsonCritical
import com.usman.atmwatcher.ui.theme.SurfaceBg
import com.usman.atmwatcher.ui.theme.UblBlue
import com.usman.atmwatcher.ui.theme.UblGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    isServiceRunning: Boolean,
    isWatchingEnabled: Boolean,
    isSessionNeedsAttention: Boolean,
    sessionAttentionReason: String?,
    lastConfirmedTimestamp: Long,
    pollingIntervalSeconds: Int,
    runtimeStatus: WatcherRuntimeStatus,
    dashboardMetrics: DashboardMetrics?,
    monitoredAtms: List<AtmSnapshotEntity>,
    onToggleWatching: (Boolean) -> Unit,
    onOpenAtmList: () -> Unit,
    onScanNow: () -> Unit,
    onSilenceAlarms: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val timeFormat = remember { SimpleDateFormat("dd MMM, HH:mm:ss", Locale.getDefault()) }

    val outOfCash = dashboardMetrics?.outOfCash ?: 0
    val outOfService = dashboardMetrics?.outOfService ?: 0
    val nonOperational = dashboardMetrics?.nonOperational ?: 0
    val lowCash = dashboardMetrics?.lowCash ?: 0

    // If OutOfCash, OutOfService, or NonOperational activates, donut drops to 0.0%
    val hasCriticalCounter = outOfCash > 0 || outOfService > 0 || nonOperational > 0
    val displayPercent: Double = when {
        hasCriticalCounter -> 0.0
        dashboardMetrics?.networkPositionPercent != null -> dashboardMetrics.networkPositionPercent
        else -> 100.0
    }.coerceIn(0.0, 100.0)

    val ringColor = if (displayPercent >= 100.0 && !hasCriticalCounter) UblGreen else CrimsonCritical

    val intervalLabel = if (pollingIntervalSeconds < 60) {
        "${pollingIntervalSeconds}s"
    } else {
        "${pollingIntervalSeconds / 60}m"
    }

    val fleetTotalCash = remember(monitoredAtms) {
        monitoredAtms.mapNotNull { it.toSnapshot().effectiveTotalCash() }.sum()
    }
    val atmsOnlineCount = remember(monitoredAtms) {
        monitoredAtms.count { SnapshotDiffEngine.isHealthyStatus(it.status) }
    }
    val animatedSweep by animateFloatAsState(
        targetValue = (displayPercent.toFloat() / 100f) * 360f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "donutSweep"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceBg)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Prominent Manual Start / Stop Watcher Control
        val toggleColor = if (isWatchingEnabled) UblGreen else Color(0xFF64748B)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isWatchingEnabled) UblGreen.copy(alpha = 0.12f) else Color(0xFFE2E8F0)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(toggleColor)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isWatchingEnabled) "Watcher: Running" else "Watcher: Stopped",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isWatchingEnabled) Color(0xFF14532D) else Color(0xFF334155)
                        )
                        Text(
                            text = if (isWatchingEnabled) {
                                "Monitoring active ($intervalLabel cycle)"
                            } else {
                                "All polling & alerts paused"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF475569)
                        )
                    }
                }
                Switch(
                    checked = isWatchingEnabled,
                    onCheckedChange = onToggleWatching,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = UblGreen,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0xFF94A3B8)
                    )
                )
            }
        }

        // Session-Needs-Attention Warning Banner (keeps last confirmed data clearly labeled)
        if (isWatchingEnabled && isSessionNeedsAttention) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AmberWarning.copy(alpha = 0.16f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = Color(0xFFB45309),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Session needs attention",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF92400E)
                        )
                        Text(
                            text = sessionAttentionReason
                                ?: "Target app screen could not be read. Showing last confirmed ATM data below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF78350F)
                        )
                        if (lastConfirmedTimestamp > 0L) {
                            Text(
                                text = "Last confirmed: ${timeFormat.format(Date(lastConfirmedTimestamp))}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF92400E)
                            )
                        }
                    }
                }
            }
        }

        // 1. Sleek Gradient Operations Hero Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF003B73), UblBlue, Color(0xFF0284C7))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isServiceRunning) Color(0xFF4ADE80) else Color(0xFFF87171))
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isServiceRunning) "LIVE • $intervalLabel" else "SERVICE OFF",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Text(
                        text = if (lastConfirmedTimestamp > 0L) {
                            "Last confirmed: ${timeFormat.format(Date(lastConfirmedTimestamp))}"
                        } else if (runtimeStatus.lastScanTimestamp > 0L) {
                            "Synced ${timeFormat.format(Date(runtimeStatus.lastScanTimestamp))}"
                        } else {
                            "Not synced yet"
                        },
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                // Tappable Remaining Cash Strip inside Hero
                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAtmList() }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Remaining Cash Available",
                                    color = Color.White.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = if (fleetTotalCash > 0L) {
                                        SnapshotDiffEngine.formatPkr(fleetTotalCash)
                                    } else {
                                        "Tap Sync to read"
                                    },
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Open Cash",
                            tint = Color.White
                        )
                    }
                }

                // Quick-Summary Pills inside Hero
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HeroSummaryPill(
                        label = "ATMs Online",
                        value = if (monitoredAtms.isEmpty()) "—" else "$atmsOnlineCount / ${monitoredAtms.size}",
                        modifier = Modifier.weight(1f)
                    )
                    HeroSummaryPill(
                        label = "Cycle",
                        value = intervalLabel,
                        modifier = Modifier.weight(1f)
                    )
                    HeroSummaryPill(
                        label = "Source",
                        value = runtimeStatus.lastSource,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2. Elevated ATM Network Position Donut Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "ATM Network Position",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
                Spacer(Modifier.height(14.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(148.dp)
                ) {
                    Canvas(modifier = Modifier.size(136.dp)) {
                        val strokeWidth = 20.dp.toPx()
                        drawArc(
                            color = if (displayPercent <= 0.0) CrimsonCritical.copy(alpha = 0.22f) else Color(0xFFE2E8F0),
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                        if (displayPercent > 0.0) {
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = animatedSweep,
                                useCenter = false,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = String.format(Locale.US, "%.1f%%", displayPercent),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (hasCriticalCounter) CrimsonCritical else Color(0xFF0F172A)
                        )
                        Text(
                            text = if (hasCriticalCounter) "ALERT" else "ONLINE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ringColor
                        )
                    }
                }
            }
        }

        // 3. Modern 2x2 KPI Grid for the 4 Live Dashboard Counters
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ModernKpiCard(
                label = "OutOfCash",
                count = outOfCash,
                icon = Icons.Default.MoneyOff,
                isWarningOnly = false,
                modifier = Modifier.weight(1f)
            )
            ModernKpiCard(
                label = "OutOfService",
                count = outOfService,
                icon = Icons.Default.ErrorOutline,
                isWarningOnly = false,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ModernKpiCard(
                label = "NonOperational",
                count = nonOperational,
                icon = Icons.Default.Build,
                isWarningOnly = false,
                modifier = Modifier.weight(1f)
            )
            ModernKpiCard(
                label = "LowCash",
                count = lowCash,
                icon = Icons.AutoMirrored.Filled.TrendingDown,
                isWarningOnly = true,
                modifier = Modifier.weight(1f)
            )
        }

        // 4. Primary Action Row: Full Sync Now + Silence Alarms
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onScanNow,
                enabled = isServiceRunning && isWatchingEnabled,
                colors = ButtonDefaults.buttonColors(containerColor = UblBlue),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Sync Now", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onSilenceAlarms,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.NotificationsOff, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Silence")
            }
        }

        Text(
            text = runtimeStatus.lastScanSummary,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF64748B),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        Text(
            text = "Developed & Designed by M Usman Akram • All Rights Reserved",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF94A3B8),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 4.dp, bottom = 6.dp)
        )
    }
}

@Composable
private fun HeroSummaryPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.14f),
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.78f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ModernKpiCard(
    label: String,
    count: Int,
    icon: ImageVector,
    isWarningOnly: Boolean,
    modifier: Modifier = Modifier
) {
    val accentColor = when {
        count <= 0 -> UblBlue
        isWarningOnly -> AmberWarning
        else -> CrimsonCritical
    }
    val cardBg = if (count > 0) accentColor.copy(alpha = 0.08f) else Color.White

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = count.toString(),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accentColor
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1E293B)
            )
        }
    }
}
