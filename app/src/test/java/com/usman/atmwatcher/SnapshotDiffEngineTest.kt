package com.usman.atmwatcher

import com.usman.atmwatcher.domain.SnapshotDiffEngine
import com.usman.atmwatcher.model.AlertSeverity
import com.usman.atmwatcher.model.AtmSnapshot
import com.usman.atmwatcher.model.DashboardMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotDiffEngineTest {

    @Test
    fun alertsOnStatusDrop_DoesNotRepeat_AndRecovers() {
        val healthy = AtmSnapshot(
            atmId = "2418",
            status = "In Service",
            deviceHealth = emptyMap(),
            cashByDenomination = mapOf(5000 to 10_705_000L),
            timestamp = 1_000L
        )

        val down = healthy.copy(status = "Out of Service", timestamp = 2_000L)
        val diff1 = SnapshotDiffEngine.diffAtm(healthy, emptySet(), down)
        assertEquals(1, diff1.alertsToEmit.size)
        assertEquals(AlertSeverity.CRITICAL, diff1.alertsToEmit[0].severity)
        assertTrue(diff1.updatedActiveConditions.contains(SnapshotDiffEngine.CONDITION_STATUS))

        // Same down state again -> NO duplicate alert
        val diff2 = SnapshotDiffEngine.diffAtm(
            diff1.mergedSnapshot,
            diff1.updatedActiveConditions,
            down.copy(timestamp = 3_000L)
        )
        assertTrue(diff2.alertsToEmit.isEmpty())

        // Recovers back to In Service -> RECOVERED alert
        val diff3 = SnapshotDiffEngine.diffAtm(
            diff2.mergedSnapshot,
            diff2.updatedActiveConditions,
            healthy.copy(timestamp = 4_000L)
        )
        assertEquals(1, diff3.alertsToEmit.size)
        assertEquals(AlertSeverity.RECOVERED, diff3.alertsToEmit[0].severity)
        assertTrue(diff3.updatedActiveConditions.isEmpty())
    }

    @Test
    fun alertsOnDashboardFourCountersAndRecovers() {
        val issueMetrics = DashboardMetrics(
            networkPositionPercent = 0.0,
            outOfCash = 1,
            outOfService = 0,
            nonOperational = 0,
            lowCash = 1,
            timestamp = 1_000L
        )

        val (active1, alerts1) = SnapshotDiffEngine.diffDashboard(emptySet(), issueMetrics)
        assertEquals(2, alerts1.size)
        assertTrue(alerts1.any { it.conditionKey == SnapshotDiffEngine.CONDITION_DASH_OUT_OF_CASH && it.severity == AlertSeverity.CRITICAL })
        assertTrue(alerts1.any { it.conditionKey == SnapshotDiffEngine.CONDITION_DASH_LOW_CASH && it.severity == AlertSeverity.WARNING })

        // Repeated reading -> no duplicate alerts
        val (active2, alerts2) = SnapshotDiffEngine.diffDashboard(active1, issueMetrics.copy(timestamp = 2_000L))
        assertTrue(alerts2.isEmpty())

        // Cleared back to 0 -> 2 RECOVERED notifications
        val clearMetrics = DashboardMetrics(
            networkPositionPercent = 100.0,
            outOfCash = 0,
            outOfService = 0,
            nonOperational = 0,
            lowCash = 0,
            timestamp = 3_000L
        )
        val (active3, alerts3) = SnapshotDiffEngine.diffDashboard(active2, clearMetrics)
        assertEquals(2, alerts3.size)
        assertTrue(alerts3.all { it.severity == AlertSeverity.RECOVERED })
        assertTrue(active3.isEmpty())
    }

    @Test
    fun alertsWhenNetworkPositionDropsToZero() {
        val dropMetrics = DashboardMetrics(
            networkPositionPercent = 0.0,
            outOfCash = 0,
            outOfService = 0,
            nonOperational = 0,
            lowCash = 0,
            timestamp = 1_000L
        )
        val (active1, alerts1) = SnapshotDiffEngine.diffDashboard(emptySet(), dropMetrics)
        assertEquals(1, alerts1.size)
        assertEquals(SnapshotDiffEngine.CONDITION_DASH_NETWORK_DROP, alerts1[0].conditionKey)
        assertEquals(AlertSeverity.CRITICAL, alerts1[0].severity)

        val (active2, alerts2) = SnapshotDiffEngine.diffDashboard(
            active1,
            dropMetrics.copy(networkPositionPercent = 100.0, timestamp = 2_000L)
        )
        assertEquals(1, alerts2.size)
        assertEquals(AlertSeverity.RECOVERED, alerts2[0].severity)
        assertTrue(active2.isEmpty())
    }

    @Test
    fun sessionNeedsAttentionFiresWarningNotCritical_DoesNotRepeat_AndRecovers() {
        val (active1, alerts1) = SnapshotDiffEngine.diffSessionAttention(
            previousActiveConditions = emptySet(),
            needsAttention = true,
            triggerDetails = "Matched text \"Session expired\"",
            timestamp = 1_000L
        )
        assertEquals(1, alerts1.size)
        assertEquals(AlertSeverity.WARNING, alerts1[0].severity)
        assertEquals(SnapshotDiffEngine.CONDITION_SESSION_NEEDS_ATTENTION, alerts1[0].conditionKey)
        assertEquals("Session needs attention", alerts1[0].title)

        // Repeated unreadable read -> NO duplicate alert
        val (active2, alerts2) = SnapshotDiffEngine.diffSessionAttention(
            previousActiveConditions = active1,
            needsAttention = true,
            triggerDetails = "Grace period exceeded",
            timestamp = 2_000L
        )
        assertTrue(alerts2.isEmpty())

        // Normal Dashboard/List/Details resumes -> RECOVERED
        val (active3, alerts3) = SnapshotDiffEngine.diffSessionAttention(
            previousActiveConditions = active2,
            needsAttention = false,
            triggerDetails = "",
            timestamp = 3_000L
        )
        assertEquals(1, alerts3.size)
        assertEquals(AlertSeverity.RECOVERED, alerts3[0].severity)
        assertTrue(active3.isEmpty())
    }
}
