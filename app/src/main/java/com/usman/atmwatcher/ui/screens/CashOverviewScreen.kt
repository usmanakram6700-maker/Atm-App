package com.usman.atmwatcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usman.atmwatcher.data.db.AtmSnapshotEntity
import com.usman.atmwatcher.domain.SnapshotDiffEngine
import com.usman.atmwatcher.model.AtmSnapshot
import com.usman.atmwatcher.model.CassetteReading
import com.usman.atmwatcher.ui.theme.CassetteBlue
import com.usman.atmwatcher.ui.theme.CassetteGold
import com.usman.atmwatcher.ui.theme.CrimsonCritical
import com.usman.atmwatcher.ui.theme.SurfaceBg
import com.usman.atmwatcher.ui.theme.UblBlue
import com.usman.atmwatcher.ui.theme.UblGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CashOverviewScreen(
    monitoredAtms: List<AtmSnapshotEntity>,
    isSessionNeedsAttention: Boolean = false,
    lastConfirmedTimestamp: Long = 0L,
    isServiceRunning: Boolean = false,
    isWatchingEnabled: Boolean = true,
    onSyncCashNow: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }
    val snapshots = remember(monitoredAtms) { monitoredAtms.map { it.toSnapshot() } }
    val fleetTotalCash = snapshots.mapNotNull { it.effectiveTotalCash() }.sum()

    // Aggregate notes & PKR across all monitored ATMs by denomination (5000, 1000, 500)
    val fleetByDenom = remember(snapshots) {
        val map = linkedMapOf<Int, Long>()
        for (snap in snapshots) {
            for ((denom, cash) in snap.cashByDenomination) {
                if (denom > 0) {
                    map[denom] = (map[denom] ?: 0L) + cash
                }
            }
        }
        map
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Navy-to-UBL-blue Gradient Total Cash Hero Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF002B54), Color(0xFF005B96), UblBlue)
                        )
                    )
                    .padding(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "TOTAL CASH AVAILABLE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                            Text(
                                text = SnapshotDiffEngine.formatPkr(fleetTotalCash),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }

                        FilledTonalButton(
                            onClick = onSyncCashNow,
                            enabled = isServiceRunning && isWatchingEnabled,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.White.copy(alpha = 0.2f),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync Cash", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        text = if (isSessionNeedsAttention && lastConfirmedTimestamp > 0L) {
                            "Session needs attention • Last confirmed: ${dateFormat.format(Date(lastConfirmedTimestamp))}"
                        } else {
                            "Monitored ATMs: ${snapshots.size}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isSessionNeedsAttention) Color(0xFFFDE68A) else Color(0xFFBAE6FD)
                    )

                    // Denomination summary strip (Rs 5000 | Rs 1000 | Rs 500)
                    if (fleetByDenom.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            fleetByDenom.entries
                                .sortedByDescending { it.key }
                                .forEach { (denom, cash) ->
                                    val notes = cash / denom
                                    Surface(
                                        modifier = Modifier.weight(1f),
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "Rs $denom",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White.copy(alpha = 0.8f)
                                            )
                                            Text(
                                                text = "$notes notes",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                        }
                    }
                }
            }
        }

        if (snapshots.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No ATM cash data captured yet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Tap Sync Cash above (or Sync Now on the Dashboard) to open the UBL app and capture live remaining cash and Cassettes 1–4.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }
        } else {
            items(snapshots, key = { "cash_${it.atmId}" }) { snap ->
                ModernAtmCashCard(snap = snap, dateFormat = dateFormat)
            }
        }
    }
}

@Composable
private fun ModernAtmCashCard(
    snap: AtmSnapshot,
    dateFormat: SimpleDateFormat
) {
    val isHealthy = SnapshotDiffEngine.isHealthyStatus(snap.status)
    val statusColor = if (isHealthy) UblGreen else CrimsonCritical

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ATM Specs Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ATM ${snap.atmId}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF0F172A)
                        )
                        snap.branchName?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF64748B)
                            )
                        }
                    }
                    Surface(
                        color = statusColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = snap.status.ifBlank { "Unknown" },
                            color = statusColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailSpecPill("Make", snap.atmMake ?: "—", Modifier.weight(1f))
                    DetailSpecPill("Branch Code", snap.branchCode ?: "—", Modifier.weight(1f))
                }
                if (snap.ipAddress != null || snap.configLoad != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DetailSpecPill("IP Address", snap.ipAddress ?: "—", Modifier.weight(1f))
                        DetailSpecPill("Config Load", snap.configLoad ?: "—", Modifier.weight(1f))
                    }
                }

                Surface(
                    color = UblGreen.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, UblGreen.copy(alpha = 0.4f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Cash Available",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1E293B)
                        )
                        val total = snap.effectiveTotalCash()
                        Text(
                            text = total?.let { SnapshotDiffEngine.formatPkr(it) } ?: "—",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF15803D)
                        )
                    }
                }
            }
        }

        // Cassette 1-4 Cards
        if (snap.cassettes.isNotEmpty()) {
            snap.cassettes.values
                .sortedBy { it.cassetteNumber }
                .forEach { cassette ->
                    ModernCassetteCard(cassette = cassette)
                }
        } else if (snap.cashByDenomination.isNotEmpty()) {
            snap.cashByDenomination.entries
                .sortedByDescending { it.key }
                .forEachIndexed { idx, (denom, cash) ->
                    ModernCassetteCard(
                        cassette = CassetteReading(
                            cassetteNumber = idx + 1,
                            denomination = denom,
                            cashAvailable = cash
                        )
                    )
                }
        }

        Text(
            text = "Last confirmed: ${dateFormat.format(Date(snap.timestamp))}",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF64748B)
        )
    }
}

@Composable
private fun DetailSpecPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0xFFF8FAFC),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF64748B)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F172A)
            )
        }
    }
}

@Composable
private fun ModernCassetteCard(cassette: CassetteReading) {
    val barColor = when (cassette.denomination) {
        5000 -> CassetteGold
        1000 -> CassetteBlue
        else -> UblGreen
    }
    val notes = if (cassette.denomination > 0) cassette.cashAvailable / cassette.denomination else 0L
    val fillFraction = (notes.toFloat() / 2500f).coerceIn(if (notes > 0) 0.06f else 0f, 1f)
    val fillPct = ((notes.toFloat() / 2500f) * 100f).toInt().coerceIn(0, 100)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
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
                Text(
                    text = "CASSETTE ${cassette.cassetteNumber}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFF0F3D5E)
                )
                Surface(
                    color = barColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "Rs ${cassette.denomination} • $notes notes",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0F172A),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { fillFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = barColor,
                trackColor = Color(0xFFE2E8F0)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$fillPct% capacity",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF64748B)
                )
                Text(
                    text = SnapshotDiffEngine.formatPkr(cassette.cashAvailable),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F172A)
                )
            }
        }
    }
}
