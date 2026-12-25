package com.nguyennquan.rr2autofarmer.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FarmStageTest {
    @Test fun `every working state belongs to one stage of the loop`() {
        assertEquals(FarmStage.CASTLE, GameState.CHECK_RESOURCES.stage)
        assertEquals(FarmStage.SEARCH, GameState.SEARCH_OPPONENT.stage)
        assertEquals(FarmStage.JUDGE, GameState.READ_OPPONENT_STATS.stage)
        GameState.BATTLE.forEach { assertEquals(FarmStage.BATTLE, it.stage) }
        assertEquals(FarmStage.REWARD, GameState.OPEN_CHEST.stage)
    }

    @Test fun `resting and recovery states have no stage`() =
        (GameState.RESTING + GameState.RECOVERY).forEach { assertNull(it.name, it.stage) }
}
