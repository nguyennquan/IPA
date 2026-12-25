package com.nguyennquan.rr2autofarmer.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GameStateMachineTest {
    private var now = 0L
    private val machine = GameStateMachine { now }

    private fun walk(vararg states: GameState) = states.forEach { machine.transition(it, "test") }

    @Test fun `every requested state exists and has a policy`() {
        val required = listOf(
            "IDLE", "INITIALIZING", "CHECK_PERMISSIONS", "LAUNCH_GAME", "WAIT_LOADING", "WAIT_SERVER_CONNECTION",
            "WAIT_RESOURCE_DOWNLOAD", "MAIN_MENU", "CHECK_RESOURCES", "OPEN_BATTLE_MENU", "SEARCH_OPPONENT",
            "READ_OPPONENT_STATS", "VALIDATE_OPPONENT", "SKIP_OPPONENT", "START_BATTLE", "WAIT_BATTLE_LOADING", "IN_BATTLE",
            "MOVE_HERO", "SUMMON_TROOPS", "USE_SPELL", "CHECK_HERO_HEALTH", "BATTLE_FINISHED", "VICTORY", "DEFEAT",
            "CLAIM_REWARD", "OPEN_CHEST", "COLLECT_ITEMS", "UPDATE_STATISTICS", "RETURN_TO_MENU", "RECOVERY", "PAUSED",
            "STOPPED", "ERROR",
        )
        assertEquals(required.toSet(), GameState.entries.map { it.name }.toSet())
        for (state in GameState.entries) {
            val policy = StatePolicies.of(state)
            if (state !in GameState.RESTING) assertTrue("$state needs a timeout", policy.timeoutMs > 0)
            assertTrue("$state needs a retry limit", policy.maxRetries >= 0)
        }
    }

    @Test fun `the full farming loop is a legal path`() {
        walk(
            GameState.INITIALIZING, GameState.CHECK_PERMISSIONS, GameState.LAUNCH_GAME, GameState.WAIT_LOADING,
            GameState.WAIT_SERVER_CONNECTION, GameState.MAIN_MENU, GameState.CHECK_RESOURCES, GameState.OPEN_BATTLE_MENU,
            GameState.SEARCH_OPPONENT, GameState.READ_OPPONENT_STATS, GameState.VALIDATE_OPPONENT, GameState.SKIP_OPPONENT,
            GameState.SEARCH_OPPONENT, GameState.READ_OPPONENT_STATS, GameState.VALIDATE_OPPONENT, GameState.START_BATTLE,
            GameState.WAIT_BATTLE_LOADING, GameState.IN_BATTLE, GameState.CHECK_HERO_HEALTH, GameState.USE_SPELL,
            GameState.SUMMON_TROOPS, GameState.MOVE_HERO, GameState.IN_BATTLE, GameState.BATTLE_FINISHED, GameState.VICTORY,
            GameState.CLAIM_REWARD, GameState.OPEN_CHEST, GameState.COLLECT_ITEMS, GameState.UPDATE_STATISTICS,
            GameState.RETURN_TO_MENU, GameState.MAIN_MENU,
        )
        assertEquals(GameState.MAIN_MENU, machine.current)
    }

    @Test fun `a battle can only start from a validated opponent`() {
        for (state in GameState.entries - GameState.VALIDATE_OPPONENT) {
            assertFalse("$state must not reach START_BATTLE", GameState.START_BATTLE in Transitions.from(state))
        }
    }

    @Test fun `an illegal jump is refused and the state does not change`() {
        walk(GameState.INITIALIZING)
        assertThrows(IllegalTransitionException::class.java) { machine.transition(GameState.IN_BATTLE, "bug") }
        assertEquals(GameState.INITIALIZING, machine.current)
    }

    @Test fun `every running state can pause stop and fail`() {
        for (state in GameState.entries - GameState.RESTING) {
            val next = Transitions.from(state)
            assertTrue("$state", next.containsAll(setOf(GameState.PAUSED, GameState.STOPPED, GameState.ERROR, GameState.RECOVERY) - state))
        }
    }

    @Test fun `time in state is measured from the entry`() {
        now = 1_000; walk(GameState.INITIALIZING)
        now = 4_500
        assertEquals(3_500, machine.timeInStateMs())
    }

    @Test fun `retries are counted per state and cleared by leaving it`() {
        walk(GameState.INITIALIZING, GameState.CHECK_PERMISSIONS)
        assertEquals(1, machine.countRetry()); assertEquals(2, machine.countRetry())
        walk(GameState.LAUNCH_GAME)
        assertEquals(1, machine.countRetry())
    }

    @Test fun `history keeps the reason of the latest transitions`() {
        machine.transition(GameState.INITIALIZING, "nhấn Bắt đầu")
        val last = machine.history().last()
        assertEquals(GameState.IDLE, last.from); assertEquals(GameState.INITIALIZING, last.to); assertEquals("nhấn Bắt đầu", last.reason)
    }
}
