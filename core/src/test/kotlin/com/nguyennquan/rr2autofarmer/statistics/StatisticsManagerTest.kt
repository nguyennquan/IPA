package com.nguyennquan.rr2autofarmer.statistics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatisticsManagerTest {
    private var now = 0L
    private val stats = StatisticsManager { now }

    @Test fun `battles wins and losses are consistent`() {
        stats.start()
        repeat(4) { stats.battleStarted() }
        repeat(3) { stats.battleFinished(won = true) }
        stats.battleFinished(won = false)
        val s = stats.current.value
        assertEquals(4, s.battles); assertEquals(3, s.wins); assertEquals(1, s.losses); assertEquals(1, s.consecutiveLosses)
        assertEquals(75.0, s.winRatePercent!!, 0.001)
    }

    @Test fun `a win clears the losing streak`() {
        stats.start()
        repeat(3) { stats.battleFinished(won = false) }
        assertEquals(3, stats.current.value.consecutiveLosses)
        stats.battleFinished(won = true)
        assertEquals(0, stats.current.value.consecutiveLosses)
    }

    @Test fun `rates are unknown without data instead of zero`() {
        stats.start()
        assertNull(stats.current.value.winRatePercent); assertNull(stats.current.value.pearlsPerHour(now)); assertNull(stats.current.value.averageLoopSeconds)
    }

    @Test fun `pearls per hour uses the running time without pauses`() {
        stats.start(); stats.pearls(initial = 100, current = 100, earned = 0)
        now = 1_800_000; stats.pause()
        now = 9_000_000; stats.resume()
        now = 10_800_000; stats.pearls(initial = 100, current = 150, earned = 50)
        assertEquals(3_600_000, stats.current.value.runtimeMs(now))
        assertEquals(50.0, stats.current.value.pearlsPerHour(now)!!, 0.001)
    }

    @Test fun `average loop time counts finished loops`() {
        stats.start()
        now = 10_000; stats.loopCompleted()
        now = 40_000; stats.loopCompleted()
        assertEquals(20.0, stats.current.value.averageLoopSeconds!!, 0.001)
    }

    @Test fun `searches skips and costs add up`() {
        stats.start()
        stats.opponentSeen(); stats.opponentSkipped(goldCost = 75); stats.opponentSeen(); stats.opponentSkipped(goldCost = null)
        stats.foodSpent(120)
        val s = stats.current.value
        assertEquals(2, s.searched); assertEquals(2, s.skipped); assertEquals(75L, s.goldSpent); assertEquals(1, s.unknownCosts); assertEquals(120L, s.foodSpent)
    }
}
