package com.usman.atmwatcher.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AtmSnapshotDao {

    @Query("SELECT * FROM atm_snapshots WHERE atmId = :atmId LIMIT 1")
    suspend fun getByAtmId(atmId: String): AtmSnapshotEntity?

    @Query("SELECT * FROM atm_snapshots WHERE atmId NOT IN ('__SESSION__', '__DASHBOARD__') ORDER BY timestamp DESC")
    fun observeAllAtms(): Flow<List<AtmSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AtmSnapshotEntity)

    @Query("DELETE FROM atm_snapshots")
    suspend fun clearAll()
}
