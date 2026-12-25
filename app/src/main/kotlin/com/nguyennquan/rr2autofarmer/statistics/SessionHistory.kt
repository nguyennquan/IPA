package com.nguyennquan.rr2autofarmer.statistics

import com.nguyennquan.rr2autofarmer.automation.AutomationEngine
import com.nguyennquan.rr2autofarmer.automation.label
import com.nguyennquan.rr2autofarmer.database.SessionDao
import com.nguyennquan.rr2autofarmer.database.SessionRecord
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Lưu số liệu từng phiên. Ghi dần trong lúc chạy để không mất hết nếu app bị hệ thống tắt giữa chừng. */
class SessionHistory(private val dao: SessionDao, private val now: () -> Long) {

    fun latest(limit: Int): Flow<List<SessionRecord>> = dao.latest(limit)

    suspend fun clear() = dao.clear()

    /** Theo dõi [engine] cho tới khi bị hủy, rồi ghi lần cuối kèm lý do kết thúc. */
    suspend fun follow(engine: AutomationEngine) {
        var id = 0L
        suspend fun save(ending: String) {
            val record = record(engine, ending).copy(id = id)
            val inserted = dao.save(record)
            if (id == 0L) id = inserted
        }
        try {
            engine.statistics.current.collect { stats ->
                if (stats.startedAtMs != null) save("Đang chạy")
                delay(SAVE_EVERY_MS)
            }
        } finally {
            withContext(NonCancellable) {
                if (engine.statistics.current.value.startedAtMs != null) save(engine.snapshot.value.cause?.label ?: "Đã dừng")
            }
        }
    }

    private fun record(engine: AutomationEngine, ending: String): SessionRecord {
        val s = engine.statistics.current.value
        return SessionRecord(
            startedAtMs = s.startedAtMs ?: now(), runtimeMs = s.runtimeMs(now()), dryRun = engine.snapshot.value.dryRun,
            searched = s.searched, skipped = s.skipped, battles = s.battles, wins = s.wins, losses = s.losses, loops = s.loops, chests = s.chestsOpened,
            initialPearls = s.initialPearls, currentPearls = s.currentPearls, earnedPearls = s.earnedPearls,
            goldSpent = s.goldSpent, foodSpent = s.foodSpent,
            recognitionErrors = s.recognitionErrors, blockedActions = s.blockedActions, recoveries = s.recoveries, ending = ending,
        )
    }

    private companion object {
        const val SAVE_EVERY_MS = 5_000L
    }
}
