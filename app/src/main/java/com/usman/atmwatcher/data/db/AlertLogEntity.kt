package com.usman.atmwatcher.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.usman.atmwatcher.model.AlertSeverity

@Entity(tableName = "alert_logs")
data class AlertLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val atmId: String,
    val conditionKey: String,
    val severity: String,
    val title: String,
    val message: String,
    val timestamp: Long
) {
    fun severityEnum(): AlertSeverity =
        runCatching { AlertSeverity.valueOf(severity) }.getOrDefault(AlertSeverity.WARNING)
}
