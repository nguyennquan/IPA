package com.nguyennquan.rr2autofarmer.automation

enum class GameState {
    IDLE, INITIALIZING, CHECK_PERMISSIONS, LAUNCH_GAME, WAIT_LOADING, WAIT_SERVER_CONNECTION, WAIT_RESOURCE_DOWNLOAD,
    MAIN_MENU, CHECK_RESOURCES, OPEN_BATTLE_MENU, SEARCH_OPPONENT, READ_OPPONENT_STATS, VALIDATE_OPPONENT, SKIP_OPPONENT,
    START_BATTLE, WAIT_BATTLE_LOADING, IN_BATTLE, MOVE_HERO, SUMMON_TROOPS, USE_SPELL, CHECK_HERO_HEALTH,
    BATTLE_FINISHED, VICTORY, DEFEAT, CLAIM_REWARD, OPEN_CHEST, COLLECT_ITEMS, UPDATE_STATISTICS, RETURN_TO_MENU,
    RECOVERY, PAUSED, STOPPED, ERROR;

    companion object {
        /** Các trạng thái engine không tự làm gì, chỉ người dùng mới đưa ra khỏi đó. */
        val RESTING = setOf(IDLE, PAUSED, STOPPED, ERROR)

        /** Các bước con của một nhịp chiến đấu; thời gian trận tính chung, không tính riêng từng bước. */
        val BATTLE = setOf(IN_BATTLE, CHECK_HERO_HEALTH, USE_SPELL, SUMMON_TROOPS, MOVE_HERO)
    }
}

/** Giới hạn của một trạng thái: quá [timeoutMs] hoặc quá [maxRetries] thì sang RECOVERY. */
data class StatePolicy(val timeoutMs: Long, val maxRetries: Int)

object StatePolicies {
    private const val SECOND = 1_000L
    private const val MINUTE = 60 * SECOND

    private val policies: Map<GameState, StatePolicy> = GameState.entries.associateWith { state ->
        when (state) {
            GameState.IDLE, GameState.PAUSED, GameState.STOPPED, GameState.ERROR -> StatePolicy(0, 0)
            GameState.INITIALIZING, GameState.CHECK_PERMISSIONS -> StatePolicy(15 * SECOND, 3)
            GameState.LAUNCH_GAME -> StatePolicy(MINUTE, 3)
            GameState.WAIT_LOADING -> StatePolicy(4 * MINUTE, 3)
            GameState.WAIT_SERVER_CONNECTION -> StatePolicy(3 * MINUTE, 3)
            GameState.WAIT_RESOURCE_DOWNLOAD -> StatePolicy(45 * MINUTE, 3)
            GameState.MAIN_MENU, GameState.CHECK_RESOURCES -> StatePolicy(40 * SECOND, 5)
            GameState.OPEN_BATTLE_MENU -> StatePolicy(40 * SECOND, 4)
            GameState.SEARCH_OPPONENT -> StatePolicy(MINUTE, 4)
            GameState.READ_OPPONENT_STATS -> StatePolicy(30 * SECOND, 5)
            GameState.VALIDATE_OPPONENT -> StatePolicy(10 * SECOND, 3)
            GameState.SKIP_OPPONENT -> StatePolicy(30 * SECOND, 4)
            GameState.START_BATTLE -> StatePolicy(40 * SECOND, 3)
            GameState.WAIT_BATTLE_LOADING -> StatePolicy(3 * MINUTE, 3)
            GameState.IN_BATTLE, GameState.MOVE_HERO, GameState.SUMMON_TROOPS, GameState.USE_SPELL,
            GameState.CHECK_HERO_HEALTH -> StatePolicy(30 * SECOND, 5)
            GameState.BATTLE_FINISHED -> StatePolicy(MINUTE, 5)
            GameState.VICTORY, GameState.DEFEAT, GameState.UPDATE_STATISTICS -> StatePolicy(15 * SECOND, 3)
            GameState.CLAIM_REWARD, GameState.COLLECT_ITEMS -> StatePolicy(90 * SECOND, 12)
            GameState.OPEN_CHEST -> StatePolicy(3 * MINUTE, 15)
            GameState.RETURN_TO_MENU -> StatePolicy(90 * SECOND, 8)
            GameState.RECOVERY -> StatePolicy(5 * MINUTE, 10)
        }
    }

    fun of(state: GameState): StatePolicy = policies.getValue(state)
}

object Transitions {
    private val interruptions = setOf(GameState.PAUSED, GameState.STOPPED, GameState.ERROR, GameState.RECOVERY)

    /**
     * Những trạng thái có thể nhận ra chỉ bằng cách nhìn màn hình. Dùng khi vừa mở app, vừa tiếp tục hoặc vừa khôi phục.
     * START_BATTLE cố ý không có ở đây: chỉ VALIDATE_OPPONENT mới được cho đánh.
     */
    private val visible = setOf(
        GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.WAIT_RESOURCE_DOWNLOAD, GameState.MAIN_MENU,
        GameState.SEARCH_OPPONENT, GameState.READ_OPPONENT_STATS, GameState.IN_BATTLE,
        GameState.BATTLE_FINISHED, GameState.CLAIM_REWARD, GameState.OPEN_CHEST, GameState.COLLECT_ITEMS,
    )

    private val table: Map<GameState, Set<GameState>> = GameState.entries.associateWith { state ->
        val next: Set<GameState> = when (state) {
            GameState.IDLE -> setOf(GameState.INITIALIZING, GameState.STOPPED)
            GameState.INITIALIZING -> setOf(GameState.CHECK_PERMISSIONS)
            GameState.CHECK_PERMISSIONS -> setOf(GameState.LAUNCH_GAME)
            GameState.LAUNCH_GAME -> setOf(GameState.WAIT_LOADING)
            GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.WAIT_RESOURCE_DOWNLOAD -> visible
            GameState.MAIN_MENU -> setOf(GameState.CHECK_RESOURCES, GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION, GameState.SEARCH_OPPONENT)
            GameState.CHECK_RESOURCES -> setOf(GameState.OPEN_BATTLE_MENU, GameState.MAIN_MENU)
            GameState.OPEN_BATTLE_MENU -> setOf(GameState.SEARCH_OPPONENT, GameState.MAIN_MENU)
            GameState.SEARCH_OPPONENT -> setOf(GameState.READ_OPPONENT_STATS, GameState.RETURN_TO_MENU, GameState.MAIN_MENU)
            GameState.READ_OPPONENT_STATS -> setOf(GameState.VALIDATE_OPPONENT, GameState.SEARCH_OPPONENT, GameState.RETURN_TO_MENU, GameState.MAIN_MENU)
            GameState.VALIDATE_OPPONENT -> setOf(GameState.START_BATTLE, GameState.SKIP_OPPONENT, GameState.READ_OPPONENT_STATS)
            GameState.SKIP_OPPONENT -> setOf(GameState.SEARCH_OPPONENT, GameState.RETURN_TO_MENU)
            GameState.START_BATTLE -> setOf(GameState.WAIT_BATTLE_LOADING, GameState.IN_BATTLE, GameState.SKIP_OPPONENT, GameState.RETURN_TO_MENU)
            GameState.WAIT_BATTLE_LOADING -> setOf(GameState.IN_BATTLE, GameState.BATTLE_FINISHED, GameState.READ_OPPONENT_STATS)
            GameState.IN_BATTLE -> setOf(GameState.CHECK_HERO_HEALTH, GameState.USE_SPELL, GameState.SUMMON_TROOPS, GameState.MOVE_HERO, GameState.BATTLE_FINISHED)
            GameState.CHECK_HERO_HEALTH -> setOf(GameState.USE_SPELL, GameState.SUMMON_TROOPS, GameState.MOVE_HERO, GameState.IN_BATTLE, GameState.BATTLE_FINISHED)
            GameState.USE_SPELL -> setOf(GameState.SUMMON_TROOPS, GameState.MOVE_HERO, GameState.IN_BATTLE)
            GameState.SUMMON_TROOPS -> setOf(GameState.MOVE_HERO, GameState.IN_BATTLE)
            GameState.MOVE_HERO -> setOf(GameState.IN_BATTLE, GameState.BATTLE_FINISHED)
            GameState.BATTLE_FINISHED -> setOf(GameState.VICTORY, GameState.DEFEAT, GameState.CLAIM_REWARD)
            GameState.VICTORY, GameState.DEFEAT -> setOf(GameState.CLAIM_REWARD, GameState.UPDATE_STATISTICS)
            GameState.CLAIM_REWARD -> setOf(GameState.OPEN_CHEST, GameState.COLLECT_ITEMS, GameState.UPDATE_STATISTICS, GameState.BATTLE_FINISHED)
            GameState.OPEN_CHEST -> setOf(GameState.COLLECT_ITEMS, GameState.CLAIM_REWARD, GameState.UPDATE_STATISTICS)
            GameState.COLLECT_ITEMS -> setOf(GameState.OPEN_CHEST, GameState.CLAIM_REWARD, GameState.UPDATE_STATISTICS)
            GameState.UPDATE_STATISTICS -> setOf(GameState.RETURN_TO_MENU, GameState.MAIN_MENU)
            GameState.RETURN_TO_MENU -> setOf(GameState.MAIN_MENU, GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION)
            GameState.RECOVERY -> visible + setOf(GameState.LAUNCH_GAME, GameState.SKIP_OPPONENT, GameState.RETURN_TO_MENU)
            GameState.PAUSED -> setOf(GameState.INITIALIZING, GameState.STOPPED, GameState.ERROR)
            GameState.STOPPED, GameState.ERROR -> setOf(GameState.INITIALIZING, GameState.IDLE)
        }
        (if (state in GameState.RESTING) next else next + interruptions) - state
    }

    fun from(state: GameState): Set<GameState> = table.getValue(state)
}
