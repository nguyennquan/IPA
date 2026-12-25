package com.nguyennquan.rr2autofarmer.statistics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SessionStats(
    val startedAtMs: Long? = null,
    val finishedRunMs: Long = 0,
    val runningSinceMs: Long? = null,
    val searched: Int = 0,
    val skipped: Int = 0,
    val battles: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val consecutiveLosses: Int = 0,
    val loops: Int = 0,
    val loopRunMs: Long = 0,
    val chestsOpened: Int = 0,
    val initialPearls: Int? = null,
    val currentPearls: Int? = null,
    val earnedPearls: Int = 0,
    val goldSpent: Long = 0,
    val foodSpent: Long = 0,
    /** Số lần trả phí mà không đọc được giá, nên tổng vàng/thức ăn có thể thấp hơn thực tế. */
    val unknownCosts: Int = 0,
    val recognitionErrors: Int = 0,
    val blockedActions: Int = 0,
    val recoveries: Int = 0,
    val lastError: String? = null,
) {
    val winRatePercent: Double? get() = (wins + losses).takeIf { it > 0 }?.let { 100.0 * wins / it }
    val averageLoopSeconds: Double? get() = loops.takeIf { it > 0 }?.let { loopRunMs / 1_000.0 / it }

    fun runtimeMs(now: Long): Long = finishedRunMs + (runningSinceMs?.let { now - it } ?: 0)

    fun pearlsPerHour(now: Long): Double? {
        val runtime = runtimeMs(now)
        if (initialPearls == null || runtime < MIN_RATE_MS) return null
        return earnedPearls * HOUR_MS / runtime
    }

    private companion object {
        const val MIN_RATE_MS = 60_000L
        const val HOUR_MS = 3_600_000.0
    }
}

/** Số liệu của phiên hiện tại. Chỉ ghi những gì engine thực sự thấy. */
class StatisticsManager(private val now: () -> Long) {
    private val state = MutableStateFlow(SessionStats())
    val current: StateFlow<SessionStats> = state.asStateFlow()

    fun start() {
        state.value = SessionStats(startedAtMs = now(), runningSinceMs = now())
    }

    fun pause() = state.update { it.copy(finishedRunMs = it.runtimeMs(now()), runningSinceMs = null) }

    fun resume() = state.update { if (it.runningSinceMs != null) it else it.copy(runningSinceMs = now()) }

    fun opponentSeen() = state.update { it.copy(searched = it.searched + 1) }

    fun opponentSkipped(goldCost: Int?) = state.update {
        it.copy(skipped = it.skipped + 1, goldSpent = it.goldSpent + (goldCost ?: 0), unknownCosts = it.unknownCosts + if (goldCost == null) 1 else 0)
    }

    fun foodSpent(amount: Int?) = state.update {
        it.copy(foodSpent = it.foodSpent + (amount ?: 0), unknownCosts = it.unknownCosts + if (amount == null) 1 else 0)
    }

    fun battleStarted() = state.update { it.copy(battles = it.battles + 1) }

    fun battleFinished(won: Boolean) = state.update {
        if (won) it.copy(wins = it.wins + 1, consecutiveLosses = 0)
        else it.copy(losses = it.losses + 1, consecutiveLosses = it.consecutiveLosses + 1)
    }

    fun loopCompleted() = state.update { it.copy(loops = it.loops + 1, loopRunMs = it.runtimeMs(now())) }

    fun chestsOpened(count: Int) = state.update { it.copy(chestsOpened = it.chestsOpened + count) }

    fun pearls(initial: Int?, current: Int?, earned: Int) = state.update { it.copy(initialPearls = initial, currentPearls = current, earnedPearls = earned) }

    fun recognitionError() = state.update { it.copy(recognitionErrors = it.recognitionErrors + 1) }

    fun actionBlocked() = state.update { it.copy(blockedActions = it.blockedActions + 1) }

    fun recovered() = state.update { it.copy(recoveries = it.recoveries + 1) }

    fun error(message: String) = state.update { it.copy(lastError = message) }
}
