package com.nguyennquan.rr2autofarmer.core

import android.util.Log
import com.nguyennquan.rr2autofarmer.automation.AutomationLog
import com.nguyennquan.rr2autofarmer.automation.GameState
import com.nguyennquan.rr2autofarmer.automation.LogEntry
import com.nguyennquan.rr2autofarmer.automation.LogLevel
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.database.LogDao
import com.nguyennquan.rr2autofarmer.database.LogRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Nhật ký chỉ nằm trong máy. Ghi theo lô ở nền nên không làm chậm vòng lặp. */
class LogManager(private val dao: LogDao, scope: CoroutineScope, private val now: () -> Long) : AutomationLog {
    private val pending = Channel<LogRecord>(Channel.UNLIMITED)

    init {
        scope.launch {
            var written = 0
            for (first in pending) {
                val batch = arrayListOf(first)
                while (batch.size < BATCH) batch += pending.tryReceive().getOrNull() ?: break
                dao.add(batch)
                written += batch.size
                if (written >= TRIM_EVERY) {
                    dao.trim(KEEP)
                    written = 0
                }
            }
        }
    }

    override fun write(entry: LogEntry) {
        Log.println(priorities.getValue(entry.level), TAG, "[${entry.state}] ${entry.message}")
        pending.trySend(LogRecord(timeMs = entry.timeMs, level = entry.level.name, state = entry.state.label, message = entry.message))
    }

    fun info(message: String) = write(LogEntry(now(), LogLevel.INFO, GameState.IDLE, message))

    fun warn(message: String) = write(LogEntry(now(), LogLevel.WARNING, GameState.IDLE, message))

    fun latest(limit: Int): Flow<List<LogRecord>> = dao.latest(limit)

    suspend fun clear() = dao.clear()

    /** Toàn bộ nhật ký ở dạng văn bản, để người dùng tự lưu ra file. */
    suspend fun export(): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
        return dao.all().joinToString("\n") { "${time.format(Date(it.timeMs))} ${it.level} [${it.state}] ${it.message}" }
    }

    private companion object {
        const val TAG = "RR2AutoFarmer"
        const val BATCH = 50
        const val TRIM_EVERY = 500
        const val KEEP = 10_000
        val priorities = mapOf(LogLevel.DEBUG to Log.DEBUG, LogLevel.INFO to Log.INFO, LogLevel.WARNING to Log.WARN, LogLevel.ERROR to Log.ERROR)
    }
}
