package com.nguyennquan.rr2autofarmer.automation

/** Năm chặng của một vòng farm, để giao diện chỉ ra app đang ở đâu. */
enum class FarmStage(val label: String) { CASTLE("Lâu đài"), SEARCH("Tìm"), JUDGE("Xét"), BATTLE("Đánh"), REWARD("Thưởng") }

/** `null` khi app đang nghỉ hoặc đang khôi phục. */
val GameState.stage: FarmStage?
    get() = when (this) {
        GameState.INITIALIZING, GameState.CHECK_PERMISSIONS, GameState.LAUNCH_GAME, GameState.WAIT_LOADING, GameState.WAIT_SERVER_CONNECTION,
        GameState.WAIT_RESOURCE_DOWNLOAD, GameState.MAIN_MENU, GameState.CHECK_RESOURCES, GameState.RETURN_TO_MENU -> FarmStage.CASTLE
        GameState.OPEN_BATTLE_MENU, GameState.SEARCH_OPPONENT, GameState.SKIP_OPPONENT -> FarmStage.SEARCH
        GameState.READ_OPPONENT_STATS, GameState.VALIDATE_OPPONENT -> FarmStage.JUDGE
        GameState.START_BATTLE, GameState.WAIT_BATTLE_LOADING, GameState.IN_BATTLE, GameState.MOVE_HERO, GameState.SUMMON_TROOPS,
        GameState.USE_SPELL, GameState.CHECK_HERO_HEALTH -> FarmStage.BATTLE
        GameState.BATTLE_FINISHED, GameState.VICTORY, GameState.DEFEAT, GameState.CLAIM_REWARD, GameState.OPEN_CHEST,
        GameState.COLLECT_ITEMS, GameState.UPDATE_STATISTICS -> FarmStage.REWARD
        GameState.IDLE, GameState.RECOVERY, GameState.PAUSED, GameState.STOPPED, GameState.ERROR -> null
    }
