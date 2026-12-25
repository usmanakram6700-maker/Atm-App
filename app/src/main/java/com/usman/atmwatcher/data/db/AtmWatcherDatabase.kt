package com.usman.atmwatcher.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AtmSnapshotEntity::class, AlertLogEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AtmWatcherDatabase : RoomDatabase() {

    abstract fun atmSnapshotDao(): AtmSnapshotDao
    abstract fun alertLogDao(): AlertLogDao

    companion object {
        @Volatile
        private var INSTANCE: AtmWatcherDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE atm_snapshots ADD COLUMN lastConfirmedTimestamp INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "UPDATE atm_snapshots SET lastConfirmedTimestamp = timestamp WHERE lastConfirmedTimestamp = 0"
                )
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE atm_snapshots ADD COLUMN configLoad TEXT")
                db.execSQL("ALTER TABLE atm_snapshots ADD COLUMN cassettesJson TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AtmWatcherDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AtmWatcherDatabase::class.java,
                    "atm_watcher.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
