package com.usman.atmwatcher.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlertLogDao {

    @Query("SELECT * FROM alert_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeRecentAlerts(): Flow<List<AlertLogEntity>>

    @Insert
    suspend fun insert(alert: AlertLogEntity): Long

    @Query("DELETE FROM alert_logs")
    suspend fun clearAll()
}
