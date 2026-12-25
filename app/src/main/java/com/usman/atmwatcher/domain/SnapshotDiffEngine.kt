package com.usman.atmwatcher.domain

import com.usman.atmwatcher.model.AlertEvent
import com.usman.atmwatcher.model.AlertSeverity
import com.usman.atmwatcher.model.AtmSnapshot
import com.usman.atmwatcher.model.CassetteReading
import com.usman.atmwatcher.model.DashboardMetrics
import java.text.NumberFormat
import java.util.Locale

/**
 * Pure Kotlin state-transition diff engine.
 *
 * Alert rules (v1.2.0):
 *  - Fires ONLY on:
 *      1. UBL Dashboard 4 live counters: OutOfCash, OutOfService, NonOperational (CRITICAL) & LowCash (WARNING)
 *      2. UBL Dashboard ATM Network Position dropping below 100.0% (e.g. 0.0%) (CRITICAL)
 *      3. ATM Status changing from "In Service" / "Available" to anything else (CRITICAL)
 *  - Sends RECOVERED notifications when any alerted condition clears.
 *  - Never re-alerts an already-open condition.
 */
object SnapshotDiffEngine {

    const val CONDITION_STATUS = "STATUS"
    const val CONDITION_SESSION_NEEDS_ATTENTION = "SESSION_NEEDS_ATTENTION"
    const val CONDITION_DASH_OUT_OF_CASH = "DASH_OUT_OF_CASH"
    const val CONDITION_DASH_OUT_OF_SERVICE = "DASH_OUT_OF_SERVICE"
    const val CONDITION_DASH_NON_OPERATIONAL = "DASH_NON_OPERATIONAL"
    const val CONDITION_DASH_LOW_CASH = "DASH_LOW_CASH"
    const val CONDITION_DASH_NETWORK_DROP = "DASH_NETWORK_DROP"

    private val HEALTHY_STATUSES = setOf(
        "in service",
        "available",
        "online",
        "active"
    )

    data class DiffResult(
        val mergedSnapshot: AtmSnapshot,
        val updatedActiveConditions: Set<String>,
        val alertsToEmit: List<AlertEvent>
    )

    fun isHealthyStatus(status: String): Boolean {
        val normalized = status.trim().lowercase()
        if (normalized.isEmpty() || normalized == "unknown") return true
        return HEALTHY_STATUSES.contains(normalized)
    }

    fun formatPkr(amount: Long): String {
        val formatted = NumberFormat.getNumberInstance(Locale.US).format(amount)
        return "Rs $formatted"
    }

    /**
     * Merges [incoming] with [previous] (including per-cassette merging across scroll views)
     * and evaluates ATM Status transitions.
     */
    fun diffAtm(
        previous: AtmSnapshot?,
        previousActiveConditions: Set<String>,
        incoming: AtmSnapshot
    ): DiffResult {
        val mergedCassettes = linkedMapOf<Int, CassetteReading>().apply {
            previous?.cassettes?.let { putAll(it) }
            putAll(incoming.cassettes)
        }

        val mergedCashByDenom: Map<Int, Long> = when {
            mergedCassettes.isNotEmpty() -> {
                val summed = linkedMapOf<Int, Long>()
                for (c in mergedCassettes.values) {
                    if (c.denomination > 0) {
                        summed[c.denomination] = (summed[c.denomination] ?: 0L) + c.cashAvailable
                    }
                }
                summed
            }
            incoming.cashByDenomination.isNotEmpty() -> incoming.cashByDenomination
            else -> previous?.cashByDenomination.orEmpty()
        }

        val effectiveTotalCash = incoming.totalCashAvailable
            ?: previous?.totalCashAvailable
            ?: mergedCashByDenom.values.takeIf { it.isNotEmpty() }?.sum()

        val merged = AtmSnapshot(
            atmId = incoming.atmId,
            status = incoming.status.ifBlank { previous?.status ?: "Unknown" },
            deviceHealth = if (incoming.deviceHealth.isNotEmpty()) {
                (previous?.deviceHealth.orEmpty()) + incoming.deviceHealth
            } else {
                previous?.deviceHealth.orEmpty()
            },
            cashByDenomination = mergedCashByDenom,
            timestamp = incoming.timestamp,
            branchCode = incoming.branchCode ?: previous?.branchCode,
            branchName = incoming.branchName ?: previous?.branchName,
            atmMake = incoming.atmMake ?: previous?.atmMake,
            ipAddress = incoming.ipAddress ?: previous?.ipAddress,
            configLoad = incoming.configLoad ?: previous?.configLoad,
            totalCashAvailable = effectiveTotalCash,
            cassettes = mergedCassettes
        )

        val active = previousActiveConditions.toMutableSet()
        val alerts = mutableListOf<AlertEvent>()
        val now = incoming.timestamp

        // ATM Status transition check
        if (incoming.status.isNotBlank() && !incoming.status.equals("Unknown", ignoreCase = true)) {
            val statusHealthy = isHealthyStatus(merged.status)
            if (!statusHealthy) {
                if (!active.contains(CONDITION_STATUS)) {
                    active.add(CONDITION_STATUS)
                    val prevStatusNote = previous?.status?.let { " (was: $it)" }.orEmpty()
                    alerts.add(
                        AlertEvent(
                            atmId = merged.atmId,
                            conditionKey = CONDITION_STATUS,
                            severity = AlertSeverity.CRITICAL,
                            title = "ATM ${merged.atmId}: ${merged.status}",
                            message = "ATM status changed to ${merged.status}$prevStatusNote.",
                            timestamp = now
                        )
                    )
                }
            } else if (active.remove(CONDITION_STATUS)) {
                alerts.add(
                    AlertEvent(
                        atmId = merged.atmId,
                        conditionKey = CONDITION_STATUS,
                        severity = AlertSeverity.RECOVERED,
                        title = "ATM ${merged.atmId}: Recovered (${merged.status})",
                        message = "ATM is back to ${merged.status}.",
                        timestamp = now
                    )
                )
            }
        }

        return DiffResult(
            mergedSnapshot = merged,
            updatedActiveConditions = active,
            alertsToEmit = alerts
        )
    }

    /**
     * Evaluates UBL Dashboard live counters (OutOfCash, OutOfService, NonOperational, LowCash)
     * and Network Position percentage drops (e.g., 100.0% -> 0.0%).
     */
    fun diffDashboard(
        previousActiveConditions: Set<String>,
        metrics: DashboardMetrics
    ): Pair<Set<String>, List<AlertEvent>> {
        val active = previousActiveConditions.toMutableSet()
        val alerts = mutableListOf<AlertEvent>()
        val now = metrics.timestamp

        val hasCriticalCounter = metrics.outOfCash > 0 ||
            metrics.outOfService > 0 ||
            metrics.nonOperational > 0

        fun checkCounter(
            key: String,
            count: Int,
            label: String,
            severity: AlertSeverity
        ) {
            if (count > 0) {
                if (!active.contains(key)) {
                    active.add(key)
                    alerts.add(
                        AlertEvent(
                            atmId = "DASHBOARD",
                            conditionKey = key,
                            severity = severity,
                            title = "DASHBOARD: $count ATM(s) $label",
                            message = "UBL Dashboard reports $count ATM(s) in $label state.",
                            timestamp = now
                        )
                    )
                }
            } else if (active.remove(key)) {
                alerts.add(
                    AlertEvent(
                        atmId = "DASHBOARD",
                        conditionKey = key,
                        severity = AlertSeverity.RECOVERED,
                        title = "DASHBOARD: $label Cleared",
                        message = "$label count is back to 0.",
                        timestamp = now
                    )
                )
            }
        }

        checkCounter(CONDITION_DASH_OUT_OF_CASH, metrics.outOfCash, "OutOfCash", AlertSeverity.CRITICAL)
        checkCounter(CONDITION_DASH_OUT_OF_SERVICE, metrics.outOfService, "OutOfService", AlertSeverity.CRITICAL)
        checkCounter(CONDITION_DASH_NON_OPERATIONAL, metrics.nonOperational, "NonOperational", AlertSeverity.CRITICAL)
        checkCounter(CONDITION_DASH_LOW_CASH, metrics.lowCash, "LowCash", AlertSeverity.WARNING)

        // Backup trigger: if Network Position drops below 100% (e.g. 0.0%) even if a counter wasn't parsed
        val pct = metrics.networkPositionPercent
        if (pct != null && pct < 100.0 && !hasCriticalCounter) {
            if (!active.contains(CONDITION_DASH_NETWORK_DROP)) {
                active.add(CONDITION_DASH_NETWORK_DROP)
                alerts.add(
                    AlertEvent(
                        atmId = "DASHBOARD",
                        conditionKey = CONDITION_DASH_NETWORK_DROP,
                        severity = AlertSeverity.CRITICAL,
                        title = "DASHBOARD: Network Position $pct%",
                        message = "ATM Network Position dropped to $pct%.",
                        timestamp = now
                    )
                )
            }
        } else if ((pct == null || pct >= 100.0) && !hasCriticalCounter) {
            if (active.remove(CONDITION_DASH_NETWORK_DROP)) {
                alerts.add(
                    AlertEvent(
                        atmId = "DASHBOARD",
                        conditionKey = CONDITION_DASH_NETWORK_DROP,
                        severity = AlertSeverity.RECOVERED,
                        title = "DASHBOARD: Network Position 100.0%",
                        message = "ATM Network Position recovered to 100.0%.",
                        timestamp = now
                    )
                )
            }
        }

        return active to alerts
    }

    /**
     * Evaluates SESSION_NEEDS_ATTENTION state transitions — strictly distinct from
     * ATM "Out of Service" / "Link Down" and from "Login Required".
     * Always fires at WARNING severity (about watcher visibility, not confirmed ATM status).
     */
    fun diffSessionAttention(
        previousActiveConditions: Set<String>,
        needsAttention: Boolean,
        triggerDetails: String,
        timestamp: Long = System.currentTimeMillis()
    ): Pair<Set<String>, List<AlertEvent>> {
        val active = previousActiveConditions.toMutableSet()
        val alerts = mutableListOf<AlertEvent>()

        if (needsAttention) {
            if (!active.contains(CONDITION_SESSION_NEEDS_ATTENTION)) {
                active.add(CONDITION_SESSION_NEEDS_ATTENTION)
                alerts.add(
                    AlertEvent(
                        atmId = "WATCHER",
                        conditionKey = CONDITION_SESSION_NEEDS_ATTENTION,
                        severity = AlertSeverity.WARNING,
                        title = "Session needs attention",
                        message = "ATM Watcher could not confirm live status ($triggerDetails). Showing last confirmed ATM data until readable screens resume.",
                        timestamp = timestamp
                    )
                )
            }
        } else if (active.remove(CONDITION_SESSION_NEEDS_ATTENTION)) {
            alerts.add(
                AlertEvent(
                    atmId = "WATCHER",
                    conditionKey = CONDITION_SESSION_NEEDS_ATTENTION,
                    severity = AlertSeverity.RECOVERED,
                    title = "Session visibility recovered",
                    message = "Normal Dashboard/List/Details reads have resumed.",
                    timestamp = timestamp
                )
            )
        }

        return active to alerts
    }
}
