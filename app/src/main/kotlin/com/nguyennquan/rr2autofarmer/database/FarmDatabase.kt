package com.nguyennquan.rr2autofarmer.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Kết quả của một phiên farm. */
@Entity(tableName = "sessions")
data class SessionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtMs: Long,
    val runtimeMs: Long,
    val dryRun: Boolean,
    val searched: Int,
    val skipped: Int,
    val battles: Int,
    val wins: Int,
    val losses: Int,
    val loops: Int,
    val chests: Int,
    val initialPearls: Int?,
    val currentPearls: Int?,
    val earnedPearls: Int,
    val goldSpent: Long,
    val foodSpent: Long,
    val recognitionErrors: Int,
    val blockedActions: Int,
    val recoveries: Int,
    val ending: String,
)

@Entity(tableName = "logs", indices = [Index("timeMs")])
data class LogRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timeMs: Long,
    val level: String,
    val state: String,
    val message: String,
)

@Dao
interface SessionDao {
    @Upsert
    suspend fun save(record: SessionRecord): Long

    @Query("SELECT * FROM sessions ORDER BY startedAtMs DESC LIMIT :limit")
    fun latest(limit: Int): Flow<List<SessionRecord>>

    @Query("DELETE FROM sessions")
    suspend fun clear()
}

@Dao
interface LogDao {
    @Insert
    suspend fun add(records: List<LogRecord>)

    @Query("SELECT * FROM logs ORDER BY id DESC LIMIT :limit")
    fun latest(limit: Int): Flow<List<LogRecord>>

    @Query("SELECT * FROM logs ORDER BY id")
    suspend fun all(): List<LogRecord>

    /** Chỉ giữ [keep] dòng mới nhất để file không lớn mãi. */
    @Query("DELETE FROM logs WHERE id <= (SELECT MAX(id) FROM logs) - :keep")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM logs")
    suspend fun clear()
}

@Database(entities = [SessionRecord::class, LogRecord::class], version = 1, exportSchema = false)
abstract class FarmDatabase : RoomDatabase() {
    abstract fun sessions(): SessionDao
    abstract fun logs(): LogDao

    companion object {
        fun open(context: Context, name: String = "farm.db"): FarmDatabase = Room.databaseBuilder(context, FarmDatabase::class.java, name).build()
    }
}
